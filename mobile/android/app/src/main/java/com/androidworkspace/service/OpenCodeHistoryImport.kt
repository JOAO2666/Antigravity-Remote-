package com.androidworkspace.service

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.androidworkspace.chat.OpenCodeStreamAdapter
import com.androidworkspace.chat.OpenCodeStreamEvent
import com.androidworkspace.chat.PromptInstructionFormatter
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolCall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * Recover pre-1.3.7 sessions once, from OpenCode's own Alpine HOME. Only the local
 * workspace paths registered in AGY are eligible. Never update, delete, or "repair"
 * the engine's database. The regular write path doesn't depend on its schema.
 */
internal object OpenCodeHistoryImport {
    private const val DB_PATH = "alpine/root/.local/share/opencode/opencode.db"
    private const val DONE = "opencode_v2_imported"
    private val lock = Mutex()
    private var failedRoot: File? = null

    suspend fun runOnce(context: Context, publish: (List<ExternalTurn>, Long) -> Unit) {
        val prefs = context.getSharedPreferences("agy_history", Context.MODE_PRIVATE)
        if (prefs.getBoolean(DONE, false)) return
        lock.withLock {
            if (prefs.getBoolean(DONE, false)) return
            val root = context.filesDir.canonicalFile
            if (failedRoot == root) return
            val source = File(root, DB_PATH)
            try {
                if (source.isFile && source.canonicalFile == source) {
                    val folders = WorkspaceManager(context).listWorkspaces().filter { it.exists }
                    val home = folders.firstOrNull { it.isDefault }?.let { File(it.path).canonicalFile }
                    val paths = buildMap {
                        for (folder in folders) {
                            val canonical = File(folder.path).canonicalFile
                            put(folder.path, folder.path)
                            put(canonical.path, folder.path)
                            // PRoot also mounts HOME as /root/workspace. Match only exact
                            // aliases for registered projects, not arbitrary descendant paths.
                            if (home != null && canonical.toPath().startsWith(home.toPath())) {
                                val relative = home.toPath().relativize(canonical.toPath()).toString()
                                put(File("/root/workspace", relative).path, folder.path)
                            }
                        }
                    }
                    // Android's default corruption handler can delete the database, even on a read.
                    val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                    SQLiteDatabase.openDatabase(source.path, null, flags) { /* Owned by OpenCode */ }.use { db ->
                        readSessions(db, paths, publish)
                    }
                }
                // A later delete in AGY must not bring the same session back on the next refresh.
                prefs.edit().putBoolean(DONE, true).commit()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failedRoot = root
                // Missing/locked/unrecognized SQLite versions never block the JSONL history.
                // A transient failure can be retried on the next application start.
            }
        }
    }

    private suspend fun readSessions(
        db: SQLiteDatabase,
        paths: Map<String, String>,
        publish: (List<ExternalTurn>, Long) -> Unit,
    ) {
        val query = """SELECT id, directory, time_updated FROM session_v2
            WHERE parent_id IS NULL AND time_archived IS NULL ORDER BY time_updated DESC"""
        db.rawQuery(query, null).use { rows ->
            while (rows.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val id = rows.getString(0) ?: continue
                if (!ExternalSession.accepts(EngineType.OPENCODE, id)) continue
                val path = paths[rows.getString(1)] ?: continue
                val turns = readTurns(db, ExternalSession(EngineType.OPENCODE, id, path))
                if (turns.isNotEmpty()) publish(turns, rows.getLong(2))
            }
        }
    }

    private fun readTurns(db: SQLiteDatabase, session: ExternalSession): List<ExternalTurn> {
        val turns = mutableListOf<ExternalTurn>()
        var prompt = ""
        val text = mutableListOf<String>()
        val tools = mutableListOf<ToolCall>()
        var model = ""
        var seconds = 0.0
        var usage = TokenUsage()

        fun finishTurn() {
            if (prompt.isNotBlank() && (text.isNotEmpty() || tools.isNotEmpty())) {
                turns += ExternalTurn(session, prompt, text.joinToString("\n\n"), model,
                    usage.takeIf { it.totalTokens > 0 }, seconds, tools.toList())
            }
            text.clear()
            tools.clear()
            seconds = 0.0
            usage = TokenUsage()
            model = ""
        }

        val messages = "SELECT id, type, data FROM session_message WHERE session_id = ? ORDER BY seq"
        db.rawQuery(messages, arrayOf(session.id)).use { rows ->
            while (rows.moveToNext()) {
                val data = runCatching { JSONObject(rows.getString(2)) }.getOrNull() ?: continue
                when (rows.getString(1)) {
                    "user" -> {
                        finishTurn()
                        prompt = PromptInstructionFormatter.stripCustomInstructions(data.optString("text"))
                    }
                    "assistant" -> {
                        if (prompt.isEmpty()) continue
                        val time = data.optJSONObject("time")
                        if (time != null) {
                            val start = time.optLong("created")
                            val end = time.optLong("completed")
                            if (end >= start && start > 0) seconds += (end - start) / 1000.0
                        }
                        data.optJSONObject("model")?.let { m ->
                            model = listOf(m.optString("providerID"), m.optString("id"))
                                .filter { it.isNotBlank() }.joinToString("/")
                        }
                        val step = parseEvent("step_finish", data) as? OpenCodeStreamEvent.StepFinish
                        step?.usage?.let { u ->
                            usage = TokenUsage(usage.inputTokens + u.inputTokens, usage.outputTokens + u.outputTokens,
                                usage.thinkingTokens + u.thinkingTokens, usage.totalTokens + u.totalTokens)
                        }
                        readParts(db, session.id, rows.getString(0), text, tools)
                    }
                }
            }
        }
        finishTurn()
        return turns
    }

    private fun readParts(
        db: SQLiteDatabase, session: String, message: String, text: MutableList<String>, tools: MutableList<ToolCall>,
    ) {
        val query = """SELECT type, data FROM session_part WHERE session_id = ? AND message_id = ?
            AND type IN ('text', 'tool') ORDER BY ordinal"""
        db.rawQuery(query, arrayOf(session, message)).use { rows ->
            while (rows.moveToNext()) {
                val part = runCatching { JSONObject(rows.getString(1)) }.getOrNull() ?: continue
                if (part.optBoolean("ignored") || part.optBoolean("synthetic")) continue
                if (rows.getString(0) == "text") {
                    part.optString("text").takeIf { it.isNotBlank() }?.let(text::add)
                } else {
                    val event = parseEvent("tool_use", part) as? OpenCodeStreamEvent.ToolUse ?: continue
                    tools += ToolCall(id = event.callId, toolName = event.toolName, parametersJson = event.inputJson,
                        output = event.output.ifBlank { event.error }, isExecuting = false, isError = event.status == "error",
                        durationSeconds = event.durationSeconds)
                }
            }
        }
    }

    private fun parseEvent(type: String, part: JSONObject): OpenCodeStreamEvent? =
        OpenCodeStreamAdapter.parseOpenCodeEvent(JSONObject().put("type", type).put("part", part).toString())
}
