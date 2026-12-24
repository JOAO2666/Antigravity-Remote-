package com.androidworkspace.service

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.text.format.DateUtils
import com.androidworkspace.model.ChatMessage
import com.androidworkspace.model.ConversationItem
import com.androidworkspace.model.ToolCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.FileVisitResult
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

internal data class ConversationSummaryMeta(
    val title: String = "",
    val agentName: String = "",
    val parentConversationId: String = "",
    val nestingDepth: Int = 0
)

/**
 * Discovers historical conversations on disk, extracts metadata,
 * generates Markdown export transcripts, and manages session deletion.
 */
class ConversationManager internal constructor(private val homeDir: File, private val app: Context? = null) {
    constructor(context: Context) : this(File(context.filesDir, "home"), context.applicationContext)

    private val cliDir = File(homeDir, ".gemini/antigravity-cli")
    private val brainDir = File(cliDir, "brain")
    private val summariesDbFile = File(cliDir, "conversation_summaries.db")

    /**
     * Scans the brain directory and returns top-level user conversations ordered by most recent,
     * excluding subagent, swarm worker, and system-initiated internal conversations.
     */
    suspend fun getConversations(): List<ConversationItem> = withContext(Dispatchers.IO) {
        if (brainDir.canonicalFile != File(homeDir.canonicalFile, ".gemini/antigravity-cli/brain")) {
            return@withContext emptyList()
        }
        app?.let { context ->
            OpenCodeHistoryImport.runOnce(context) { turns, updated ->
                synchronized(transcriptLock) {
                    val dir = resolveConversationDir(turns.first().session.id)
                    if (dir != null && resolveFullTranscriptFile(dir) == null) {
                        ExternalTurn.writeTurns(dir, turns)
                        if (updated > 0L) resolveFullTranscriptFile(dir)?.setLastModified(updated)
                    }
                }
            }
        }
        val summaries = readSummaryMetadata(summariesDbFile)
        loadConversationsFromDir(
            brainDir = brainDir,
            summaries = summaries,
            relativeTimeFormatter = { lastMod ->
                DateUtils.getRelativeTimeSpanString(
                    lastMod,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS
                )?.toString() ?: ""
            }
        )
    }

    /** Serialize commits and deletions across the transport, stream manager and workspace UI. */
    internal suspend fun saveExternalTurn(turn: ExternalTurn) = withContext(Dispatchers.IO) {
        synchronized(transcriptLock) {
            require(ExternalSession.accepts(turn.session.engine, turn.session.id))
            val dir = requireNotNull(resolveConversationDir(turn.session.id))
            ExternalTurn.writeTurns(dir, listOf(turn))
            _changes.tryEmit(HistoryChange(turn.session.id, deleted = false))
        }
        Unit
    }

    internal suspend fun externalSession(id: String): ExternalSession? = withContext(Dispatchers.IO) {
        val dir = resolveConversationDir(id) ?: return@withContext null
        val transcript = resolveFullTranscriptFile(dir) ?: return@withContext null
        ExternalSession.read(id, transcript)
    }

    private fun readSummaryMetadata(dbFile: File): Map<String, ConversationSummaryMeta> {
        if (!dbFile.exists() || !dbFile.isFile) return emptyMap()
        val result = mutableMapOf<String, ConversationSummaryMeta>()
        try {
            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            ) { /* The CLI owns this database. Never allow Android to delete it on corruption. */ }
            db.use { database ->
                database.rawQuery(
                    "SELECT conversation_id, title, agent_name, parent_conversation_id, nesting_depth FROM conversation_summaries",
                    null
                ).use { cursor ->
                    val idIdx = cursor.getColumnIndex("conversation_id")
                    val titleIdx = cursor.getColumnIndex("title")
                    val agentIdx = cursor.getColumnIndex("agent_name")
                    val parentIdx = cursor.getColumnIndex("parent_conversation_id")
                    val depthIdx = cursor.getColumnIndex("nesting_depth")
                    while (cursor.moveToNext()) {
                        val convId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        if (convId.isBlank()) continue
                        result[convId] = ConversationSummaryMeta(
                            title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "",
                            agentName = if (agentIdx >= 0) cursor.getString(agentIdx).orEmpty() else "",
                            parentConversationId = if (parentIdx >= 0) cursor.getString(parentIdx).orEmpty() else "",
                            nestingDepth = if (depthIdx >= 0) cursor.getInt(depthIdx) else 0
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            // DB may be locked by active CLI process or unavailable in JVM tests; fall back to filesystem checks.
        }
        return result
    }

    /**
     * Validates [conversationId] against traversal / path separator injection and
     * verifies canonical containment strictly inside [brainDir].
     */
    private fun resolveConversationDir(conversationId: String): File? {
        if (conversationId.isBlank() ||
            conversationId == "." ||
            conversationId == ".." ||
            conversationId.contains('/') ||
            conversationId.contains('\\') ||
            conversationId.contains('\u0000')
        ) {
            return null
        }
        val trimmed = conversationId.trim()
        if (trimmed == "." || trimmed == "..") {
            return null
        }
        return try {
            val canonicalBrain = brainDir.canonicalFile
            if (canonicalBrain != File(homeDir.canonicalFile, ".gemini/antigravity-cli/brain")) return null
            val dir = File(brainDir, conversationId)
            if (Files.isSymbolicLink(dir.toPath())) {
                return null
            }
            val canonicalDir = dir.canonicalFile
            val brainPath = canonicalBrain.toPath()
            val dirPath = canonicalDir.toPath()
            if (!dirPath.startsWith(brainPath) || canonicalDir == canonicalBrain || canonicalDir.parentFile != canonicalBrain) {
                return null
            }
            canonicalDir
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts a conversation transcript into formatted Markdown text for export or sharing.
     */
    suspend fun exportTranscriptMarkdown(conversationId: String): String = withContext(Dispatchers.IO) {
        val dir = resolveConversationDir(conversationId)
            ?: return@withContext "# Conversation\n\nNo transcript found."
        val transcriptFile = resolveFullTranscriptFile(dir)
            ?: return@withContext "# Conversation $conversationId\n\nNo transcript found."

        val sb = StringBuilder()
        sb.append("# AGY\n")
        sb.append("**ID:** `$conversationId`  \n")
        sb.append("**Exported:** ${java.util.Date()}\n\n---\n\n")

        try {
            transcriptFile.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    try {
                        val obj = JSONObject(line)
                        val type = obj.optString("type")
                        val content = obj.optString("content")

                        when (type) {
                            "USER_INPUT" -> {
                                sb.append("### 👤 User\n\n")
                                sb.append(userPrompt(obj))
                                sb.append("\n\n---\n\n")
                            }
                            "PLANNER_RESPONSE" -> {
                                sb.append("### 🤖 AGY\n\n")
                                sb.append(content.trim())
                                sb.append("\n\n---\n\n")
                            }
                        }
                    } catch (_: Exception) {
                        continue
                    }
                }
            }
        } catch (e: Exception) {
            sb.append("\n\n*Error reading full transcript: ${e.message}*")
        }

        sb.toString()
    }

    /**
     * Loads historical messages from disk for a specific conversation.
     */
    suspend fun loadConversationMessages(conversationId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        val dir = resolveConversationDir(conversationId) ?: return@withContext emptyList()
        val transcriptFile = resolveFullTranscriptFile(dir) ?: return@withContext emptyList()
        parseTranscriptMessages(transcriptFile)
    }

    /**
     * Returns (byteLength, lastModifiedMs) for the conversation's transcript file, or null if absent.
     */
    suspend fun getTranscriptFingerprint(conversationId: String): Pair<Long, Long>? = withContext(Dispatchers.IO) {
        val dir = resolveConversationDir(conversationId) ?: return@withContext null
        val transcriptFile = resolveFullTranscriptFile(dir) ?: return@withContext null
        transcriptFile.length() to transcriptFile.lastModified()
    }

    /**
     * Finds the most recently updated conversation directory whose transcript was modified at or after [sinceMs].
     */
    suspend fun findLatestConversationIdSince(sinceMs: Long): String? = withContext(Dispatchers.IO) {
        if (!brainDir.exists() || !brainDir.isDirectory) return@withContext null
        val dirs = brainDir.listFiles()?.filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }
            ?: return@withContext null
        var bestId: String? = null
        var bestModified = sinceMs - 1L
        for (dir in dirs) {
            val transcript = resolveFullTranscriptFile(dir) ?: continue
            // Live Voice uses this lookup to find the Antigravity CLI process it just started.
            if (ExternalSession.read(dir.name, transcript) != null) continue
            val modified = transcript.lastModified()
            if (modified > bestModified) {
                bestModified = modified
                bestId = dir.name
            }
        }
        bestId
    }

    /**
     * Recursively deletes a conversation and its artifacts from disk.
     */
    suspend fun deleteConversation(conversationId: String): Boolean = withContext(Dispatchers.IO) {
        val dir = resolveConversationDir(conversationId) ?: return@withContext false
        synchronized(transcriptLock) {
            if (!dir.isDirectory) return@synchronized false
            runCatching {
                // Kotlin File.deleteRecursively follows directory symlinks inside the tree.
                Files.walkFileTree(dir.toPath(), object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        Files.delete(file)
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(dir: Path, exc: java.io.IOException?): FileVisitResult {
                        if (exc != null) throw exc
                        Files.delete(dir)
                        return FileVisitResult.CONTINUE
                    }
                })
            }.isSuccess.also { if (it) _changes.tryEmit(HistoryChange(conversationId, deleted = true)) }
        }
    }

    /**
     * Computes total storage size occupied by conversation transcripts and scratch data.
     */
    suspend fun getStorageUsageBytes(): Long = withContext(Dispatchers.IO) {
        if (!brainDir.exists()) return@withContext 0L
        brainDir.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }.sumOf { it.length() }
    }

    companion object {
        private val transcriptLock = Any()
        internal data class HistoryChange(val id: String, val deleted: Boolean)
        private val _changes = MutableSharedFlow<HistoryChange>(
            extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        internal val changes = _changes.asSharedFlow()

        private fun acceptContainedTranscriptCandidate(conversationDir: File, candidate: File): File? {
            if (!candidate.exists() || !candidate.isFile || Files.isSymbolicLink(candidate.toPath())) {
                return null
            }
            return try {
                val canonicalDir = conversationDir.canonicalFile.toPath()
                val canonicalCandidate = candidate.canonicalFile
                if (!canonicalCandidate.toPath().startsWith(canonicalDir)) {
                    return null
                }
                canonicalCandidate
            } catch (_: Exception) {
                null
            }
        }

        internal fun resolveFullTranscriptFile(conversationDir: File): File? {
            val candidates = listOf(
                File(conversationDir, ".system_generated/logs/transcript_full.jsonl"),
                File(conversationDir, "transcript_full.jsonl"),
                File(conversationDir, ".system_generated/logs/transcript.jsonl"),
                File(conversationDir, "transcript.jsonl")
            )
            for (candidate in candidates) {
                val accepted = acceptContainedTranscriptCandidate(conversationDir, candidate)
                if (accepted != null && accepted.length() > 0L) {
                    return accepted
                }
            }
            return resolveTranscriptFile(conversationDir)
        }

        private fun resolveTranscriptFile(conversationDir: File): File? {
            val candidates = listOf(
                File(conversationDir, ".system_generated/logs/transcript.jsonl"),
                File(conversationDir, "transcript.jsonl"),
                File(conversationDir, ".system_generated/logs/transcript_full.jsonl"),
                File(conversationDir, "transcript_full.jsonl")
            )
            for (candidate in candidates) {
                val accepted = acceptContainedTranscriptCandidate(conversationDir, candidate)
                if (accepted != null) {
                    return accepted
                }
            }
            return null
        }

        // Mirrored prompts are already display text. Literal tags in a user's code must survive a round trip.
        private fun userPrompt(record: JSONObject): String {
            val raw = record.optString("content")
            return if (record.optString("source") == "agy-local") raw else cleanUserPrompt(raw)
        }

        internal fun parseTranscriptMessages(transcriptFile: File): List<ChatMessage> {
            if (!transcriptFile.exists() || transcriptFile.length() == 0L) {
                return emptyList()
            }

            val messages = mutableListOf<ChatMessage>()
            val usedIds = HashSet<String>()

            fun allocateUniqueId(baseId: String): String {
                if (usedIds.add(baseId)) return baseId
                var suffix = 2
                while (true) {
                    val candidate = "$baseId-$suffix"
                    if (usedIds.add(candidate)) return candidate
                    suffix++
                }
            }

            try {
                transcriptFile.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank()) continue
                        try {
                            val obj = JSONObject(line)
                            val type = obj.optString("type")
                            val content = obj.optString("content")
                            val stepIndex = obj.optInt("step_index", messages.size)

                            when (type) {
                                "USER_INPUT" -> {
                                    val cleanPrompt = userPrompt(obj)
                                    if (cleanPrompt.isNotBlank()) {
                                        messages.add(
                                            ChatMessage.User(
                                                id = allocateUniqueId("user-$stepIndex"),
                                                content = cleanPrompt
                                            )
                                        )
                                    }
                                }
                                "PLANNER_RESPONSE" -> {
                                    val toolCalls = obj.optJSONArray("tool_calls")
                                    if (toolCalls != null && toolCalls.length() > 0) {
                                        for (t in 0 until toolCalls.length()) {
                                            val toolObj = toolCalls.optJSONObject(t) ?: continue
                                            val toolName = toolObj.optString("name", "tool")
                                            val args = toolObj.optJSONObject("args")?.toString(2)
                                                ?: (toolObj.opt("args") as? String).orEmpty()
                                            val toolId = allocateUniqueId("tool-$stepIndex-$t")
                                            messages.add(
                                                ChatMessage.Tool(
                                                    id = toolId,
                                                    toolCall = ToolCall(
                                                        id = toolObj.optString("id").ifBlank { toolId },
                                                        stepIndex = stepIndex,
                                                        toolName = toolName,
                                                        parametersJson = args,
                                                        output = toolObj.optString("output"),
                                                        isExecuting = false,
                                                        durationSeconds = toolObj.optDouble("duration_seconds", 0.0)
                                                            .takeIf { it.isFinite() && it > 0 } ?: 0.0,
                                                        isError = toolObj.optBoolean("is_error", false)
                                                    )
                                                )
                                            )
                                        }
                                    }
                                    if (content.isNotBlank() || (toolCalls != null && toolCalls.length() > 0 &&
                                            obj.optString("source") == "agy-local")) {
                                        val trimmedContent = content.trim()
                                        val lastMsg = messages.lastOrNull()
                                        val parsedDuration = obj.optDouble("duration_seconds", 0.0)
                                            .takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
                                        val parsedUsage = obj.optJSONObject("usage")?.let { u ->
                                            val input = u.optInt("input_tokens", 0).coerceAtLeast(0)
                                            val output = u.optInt("output_tokens", 0).coerceAtLeast(0)
                                            val thinking = u.optInt("thinking_tokens", 0).coerceAtLeast(0)
                                            val total = u.optInt("total_tokens", 0).coerceAtLeast(0)
                                            if (input > 0 || output > 0 || thinking > 0 || total > 0) {
                                                com.androidworkspace.model.TokenUsage(input, output, thinking, total)
                                            } else null
                                        }

                                        if (lastMsg is ChatMessage.Agent) {
                                            val lastContent = lastMsg.content.trim()
                                            if (trimmedContent == lastContent || lastContent.contains(trimmedContent)) {
                                                if (parsedDuration > 0.0 || parsedUsage != null) {
                                                    val lastIdx = messages.size - 1
                                                    messages[lastIdx] = lastMsg.copy(
                                                        durationSeconds = if (parsedDuration > 0.0) parsedDuration else lastMsg.durationSeconds,
                                                        usage = parsedUsage ?: lastMsg.usage
                                                    )
                                                }
                                                // Already captured by previous agent message or superset
                                                continue
                                            } else if (trimmedContent.contains(lastContent)) {
                                                // New step is a superset / final consolidated response
                                                // Update the previous agent message rather than spawning a duplicate
                                                val lastIdx = messages.size - 1
                                                messages[lastIdx] = ChatMessage.Agent(
                                                    id = lastMsg.id,
                                                    content = trimmedContent,
                                                    isStreaming = false,
                                                    durationSeconds = if (parsedDuration > 0.0) parsedDuration else lastMsg.durationSeconds,
                                                    usage = parsedUsage ?: lastMsg.usage
                                                )
                                                continue
                                            }
                                        }

                                        messages.add(
                                            ChatMessage.Agent(
                                                id = allocateUniqueId("agent-$stepIndex"),
                                                content = trimmedContent,
                                                isStreaming = false,
                                                durationSeconds = parsedDuration,
                                                modelTier = obj.optString("model").ifBlank { null },
                                                usage = parsedUsage
                                            )
                                        )
                                    }
                                }
                            }
                        } catch (_: Exception) {
                            continue
                        }
                    }
                }
            } catch (_: Exception) {}

            return messages
        }
        private val USER_REQUEST_REGEX = Regex("(?s)<USER_REQUEST>(.*?)</USER_REQUEST>", RegexOption.IGNORE_CASE)
        private val ADDITIONAL_METADATA_REGEX = Regex("(?s)<ADDITIONAL_METADATA>.*?(?:</ADDITIONAL_METADATA>|ADDITIONAL_METADATA>|$)", RegexOption.IGNORE_CASE)
        private val USER_SETTINGS_CHANGE_REGEX = Regex("(?s)<USER_SETTINGS_CHANGE>.*?(?:</USER_SETTINGS_CHANGE>|USER_SETTINGS_CHANGE>|$)", RegexOption.IGNORE_CASE)
        private val VOICE_INSTRUCTIONS_REGEX = Regex("(?s)<voice_instructions>.*?(?:</voice_instructions>|$)", RegexOption.IGNORE_CASE)
        private val TALKER_CONTEXT_REGEX = Regex("(?s)<talker_agent_context>(.*?)(?:</talker_agent_context>|$)", RegexOption.IGNORE_CASE)
        private val TALKER_USER_LINE_REGEX = Regex("""^\[[^\]]+\]\s+user:\s*"?(.*?)"?\s*$""")
        private val TAG_STRIP_REGEX = Regex("(?s)</?(?:USER_REQUEST|ADDITIONAL_METADATA|USER_SETTINGS_CHANGE|voice_instructions|talker_agent_context)>|USER_REQUEST>|ADDITIONAL_METADATA>|USER_SETTINGS_CHANGE>", RegexOption.IGNORE_CASE)

        /**
         * Cleans Antigravity system metadata tags (<USER_REQUEST>, <ADDITIONAL_METADATA>,
         * <USER_SETTINGS_CHANGE>, <voice_instructions>, <talker_agent_context>) from recorded
         * user input so only the actual human prompt is displayed.
         */
        fun cleanUserPrompt(raw: String): String {
            if (raw.isBlank()) return ""
            var cleaned = USER_REQUEST_REGEX.find(raw)
                ?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: raw
            cleaned = com.androidworkspace.chat.withoutImageReferences(cleaned)
            cleaned = VOICE_INSTRUCTIONS_REGEX.replace(cleaned, "")
            cleaned = ADDITIONAL_METADATA_REGEX.replace(cleaned, "")
            cleaned = USER_SETTINGS_CHANGE_REGEX.replace(cleaned, "")
            val talkerMatch = TALKER_CONTEXT_REGEX.find(cleaned)
            if (talkerMatch != null) {
                val contextBody = talkerMatch.groupValues[1]
                val latestUserLine = contextBody.lines()
                    .mapNotNull { line ->
                        TALKER_USER_LINE_REGEX.matchEntire(line.trim())?.groupValues?.getOrNull(1)?.trim()
                    }
                    .lastOrNull { it.isNotEmpty() }
                val outsideText = TAG_STRIP_REGEX.replace(
                    TALKER_CONTEXT_REGEX.replace(cleaned, ""),
                    ""
                ).trim()
                return listOfNotNull(
                    latestUserLine?.takeIf { it.isNotEmpty() },
                    outsideText.takeIf { it.isNotEmpty() }
                ).joinToString("\n").trim()
            }
            cleaned = TAG_STRIP_REGEX.replace(cleaned, "")
            val stripped = com.androidworkspace.chat.PromptInstructionFormatter.stripCustomInstructions(cleaned.trim())
            if (cleaned.contains(com.androidworkspace.chat.PromptInstructionFormatter.CUSTOM_INSTRUCTIONS_MARKER, ignoreCase = true)) {
                return stripped.trim()
            }
            val trimmed = stripped.trim()
            return if (trimmed.isNotEmpty()) trimmed else raw.trim()
        }

        internal fun collectSwarmWorkerIds(dirs: Array<File>): Set<String> {
            val workerIds = mutableSetOf<String>()
            for (dir in dirs) {
                val membersFile = File(dir, ".system_generated/swarm/members.json")
                if (!membersFile.exists() || !membersFile.isFile) continue
                try {
                    val root = JSONObject(membersFile.readText())
                    val membersObj = root.optJSONObject("members") ?: continue
                    val keys = membersObj.keys()
                    while (keys.hasNext()) {
                        val memberKey = keys.next()
                        val entry = membersObj.optJSONObject(memberKey) ?: continue
                        val role = entry.optString("role", "")
                        val workerConvId = entry.optString("conversation_id", "").trim()
                        if (workerConvId.isNotEmpty() &&
                            !memberKey.equals("coordinator", ignoreCase = true) &&
                            !role.equals("coordinator", ignoreCase = true)
                        ) {
                            workerIds.add(workerConvId)
                        }
                    }
                } catch (_: Throwable) {
                    // Ignore partial or malformed swarm/members.json during active writes
                }
            }
            return workerIds
        }

        internal fun loadConversationsFromDir(
            brainDir: File,
            summaries: Map<String, ConversationSummaryMeta> = emptyMap(),
            relativeTimeFormatter: (Long) -> String = { "" }
        ): List<ConversationItem> {
            if (!brainDir.exists() || !brainDir.isDirectory) {
                return emptyList()
            }

            val dirs = brainDir.listFiles { f -> f.isDirectory && !Files.isSymbolicLink(f.toPath()) } ?: emptyArray()
            val swarmWorkerIds = collectSwarmWorkerIds(dirs)
            val items = mutableListOf<ConversationItem>()

            for (dir in dirs) {
                val convId = dir.name
                if (convId in swarmWorkerIds) continue

                val meta = summaries[convId]
                if (meta != null && (
                        meta.agentName.isNotBlank() ||
                            meta.parentConversationId.isNotBlank() ||
                            meta.nestingDepth > 0
                        )
                ) {
                    continue
                }

                val transcriptFile = resolveTranscriptFile(dir) ?: continue
                if (transcriptFile.length() == 0L) {
                    continue
                }

                var firstPrompt = ""
                var workspace: String? = null
                var turnCount = 0
                var isSystemInitiatedSubagent = false
                var sawFirstEntry = false

                try {
                    transcriptFile.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            if (line.isBlank()) continue
                            try {
                                val obj = JSONObject(line)
                                val type = obj.optString("type")
                                if (!sawFirstEntry) {
                                    sawFirstEntry = true
                                    workspace = ExternalSession.from(convId, obj)?.workspace?.takeIf { it.isNotBlank() }
                                    if (type == "SYSTEM_MESSAGE") {
                                        isSystemInitiatedSubagent = true
                                        break
                                    }
                                }
                                if (type == "USER_INPUT" && firstPrompt.isEmpty()) {
                                    firstPrompt = userPrompt(obj)
                                }
                                if (type == "USER_INPUT" || type == "PLANNER_RESPONSE") {
                                    turnCount++
                                }
                            } catch (_: Exception) {
                                continue
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Skip or use fallback
                }

                if (isSystemInitiatedSubagent) continue

                val dbTitle = cleanUserPrompt(meta?.title?.trim().orEmpty())
                val rawTitle = when {
                    dbTitle.isNotEmpty() -> dbTitle
                    firstPrompt.isNotBlank() -> firstPrompt
                    else -> "Conversation ${convId.take(8)}"
                }
                val title = if (rawTitle.length > 60) rawTitle.take(57) + "..." else rawTitle

                val lastMod = transcriptFile.lastModified().let { if (it > 0) it else dir.lastModified() }
                val relTime = relativeTimeFormatter(lastMod)

                items.add(
                    ConversationItem(
                        id = convId,
                        title = title,
                        lastModified = lastMod,
                        relativeTime = relTime,
                        turnCount = turnCount,
                        firstUserPrompt = firstPrompt,
                        transcriptPath = transcriptFile.absolutePath,
                        workspacePath = workspace
                    )
                )
            }

            return items.sortedByDescending { it.lastModified }
        }
    }
}
