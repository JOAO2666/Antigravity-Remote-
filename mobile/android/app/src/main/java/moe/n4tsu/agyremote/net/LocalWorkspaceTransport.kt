package moe.n4tsu.agyremote.net

import android.content.Context
import android.os.Build
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.model.ChatMessage
import com.androidworkspace.model.ChecklistStep
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolActionType
import com.androidworkspace.model.ToolCall
import com.androidworkspace.runtime.AlpineManager
import com.androidworkspace.runtime.AuthManager
import com.androidworkspace.runtime.CodexInstallManager
import com.androidworkspace.runtime.DynamicModelRepository
import com.androidworkspace.runtime.EnvironmentBootstrapper
import com.androidworkspace.service.EngineUpdateManager
import com.androidworkspace.runtime.GlibcSymlinkManager
import com.androidworkspace.runtime.OpenCodeInstallManager
import com.androidworkspace.runtime.OpenCodeModelRepository
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.ConversationManager
import com.androidworkspace.service.EngineType
import com.androidworkspace.service.ExternalSession
import com.androidworkspace.service.WorkspaceManager
import com.androidworkspace.ui.chat.ActionResolver
import com.androidworkspace.ui.i18n.AppLocalization
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import moe.n4tsu.agyremote.BuildConfig
import moe.n4tsu.agyremote.state.PairedDevice
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * In-process [P2PTransport] backed directly by the local Android WorkSpace runtime
 * (Alpine Linux PRoot + Antigravity / Codex / OpenCode CLIs via [StreamJsonManager]).
 * Allows AGY Remote's exact Liquid Glass UI, sidebar, composer, sheets, and protocol v1
 * flow to operate locally on-device with zero network hop.
 */
class LocalWorkspaceTransport(context: Context) : P2PTransport {

    private val appContext = context.applicationContext
    private val appSettings by lazy { AppSettings.getInstance(appContext) }
    private val streamManager by lazy { StreamJsonManager.getInstance(appContext) }
    private val conversationManager by lazy { ConversationManager(appContext) }
    private val workspaceManager by lazy { WorkspaceManager(appContext) }
    private val modelRepo by lazy { DynamicModelRepository.getInstance(appContext) }
    private val openCodeModelRepo by lazy { OpenCodeModelRepository.getInstance(appContext) }
    private val alpineManager by lazy { AlpineManager(appContext) }
    private val glibcManager by lazy { GlibcSymlinkManager(appContext) }
    private val authManager by lazy { AuthManager(appContext) }
    private val bootstrapper by lazy { EnvironmentBootstrapper(appContext) }
    private val codexInstallManager by lazy { CodexInstallManager.getInstance(appContext) }
    private val openCodeInstallManager by lazy { OpenCodeInstallManager.getInstance(appContext) }

    private val activeStreams = ConcurrentHashMap<String, Job>()
    private val streamCancelled = ConcurrentHashMap.newKeySet<String>()
    private val streamScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var localAuthNeededListener: (() -> Unit)? = null

    @Volatile
    private var localSetupNeededListener: (() -> Unit)? = null

    fun setListeners(onSetupNeeded: () -> Unit, onAuthNeeded: () -> Unit) {
        localSetupNeededListener = onSetupNeeded
        localAuthNeededListener = onAuthNeeded
    }

    // Separate from turn.start: also delivered for turns run by tasks and deletes from Workspaces.
    val chatEvents = ConversationManager.changes.map { change ->
        JSONObject().put("event", "chats.changed").put("chatId", change.id).put("deleted", change.deleted)
    }

    /** Explicit selection only. Background chat.open requests must not cancel a running CLI. */
    suspend fun selectConversation(id: String): Boolean = selectConversation(id, conversationManager.externalSession(id))

    private suspend fun selectConversation(id: String, saved: ExternalSession?): Boolean {
        val before = appSettings.selectedEngine.value
        if (streamManager.isGenerating.value) return false
        if (saved == null && !before.isExternalCli) return false
        if (saved == null && conversationManager.getTranscriptFingerprint(id) == null) return false
        if (id != streamManager.conversationId.value || (saved?.engine ?: EngineType.AGY) != before) {
            streamManager.switchConversation(id, onlyIfIdle = true)
        }
        return before != appSettings.selectedEngine.value
    }

    internal suspend fun deleteConversation(id: String): Boolean = streamManager.deleteConversation(id)

    internal suspend fun exportMarkdown(id: String): String? {
        if (conversationManager.getTranscriptFingerprint(id) == null) return null
        return conversationManager.exportTranscriptMarkdown(id)
    }

    fun isAnyEngineInstalled(): Boolean = runCatching {
        glibcManager.isEngineInstalled() ||
            codexInstallManager.isInstalled() ||
            openCodeInstallManager.isInstalled()
    }.getOrDefault(false)

    val isGenerating: Boolean get() = streamManager.isGenerating.value

    fun isActiveEngineReady(): Boolean = isEngineReady(appSettings.selectedEngine.value)

    fun isEngineReady(engine: EngineType): Boolean = runCatching {
        val alpineOk = alpineManager.isInstalled()
        val engineOk = when (engine) {
            EngineType.AGY -> glibcManager.isEngineInstalled()
            EngineType.CODEX -> codexInstallManager.isInstalled()
            EngineType.OPENCODE -> openCodeInstallManager.isInstalled()
        }
        alpineOk && engineOk
    }.getOrDefault(false)

    override fun identity(): JSONObject = JSONObject()
    override fun parseTicket(raw: String): JSONObject = JSONObject().put("ok", false)
    override fun setRelayAllowed(allowed: Boolean) {}

    override fun request(
        ticket: String,
        method: String,
        params: JSONObject,
        timeoutMs: Int,
    ): JSONObject = runBlocking(Dispatchers.IO) {
        runCatching {
            val out = JSONObject().put("ok", true)
            when (method) {
                "connector.info" -> buildInfo().let { info ->
                    info.keys().forEach { out.put(it, info.get(it)) }
                }
                "chats.list" -> out.put("chats", buildChatsList())
                "chat.open" -> {
                    val chatId = params.optString("chatId")
                    buildOpenChat(chatId).let { chat ->
                        chat.keys().forEach { out.put(it, chat.get(it)) }
                    }
                }
                "chat.set_folder" -> {
                    val folder = params.optString("folder").trim()
                    if (folder.isNotEmpty()) {
                        appSettings.setActiveWorkspace(folder)
                    }
                }
                "chat.set_option" -> {
                    val option = params.optString("option")
                    val value = params.optString("value")
                    applyOption(option, value)
                    out.put("options", currentOptionsJson())
                }
                "turn.stop" -> {
                    streamManager.stopSession()
                }
                "approval.answer" -> {
                    val choice = params.optString("choice")
                    val reply = if (choice.startsWith("deny", ignoreCase = true)) "n" else "y"
                    streamManager.sendInteractiveResponse(reply)
                }
                "question.answer" -> {
                    val skip = params.optBoolean("skip", false)
                    val answers = params.optJSONObject("answers")
                    val text = if (skip || answers == null) "" else answers.toString()
                    streamManager.sendInteractiveResponse(text)
                }
                "files.search" -> {
                    out.put("files", searchFiles(params.optString("folder"), params.optString("query")))
                }
                "files.read" -> {
                    val read = readFile(params.optString("path"))
                    if (read == null) return@runBlocking fail("not_found", "File not found or unreadable")
                    read.keys().forEach { out.put(it, read.get(it)) }
                }
                "limits.get" -> {
                    val force = params.optBoolean("refresh", false)
                    val data = when (appSettings.selectedEngine.value) {
                        EngineType.CODEX -> com.androidworkspace.runtime.CodexUsage.read(appContext, timeoutMs)
                        EngineType.OPENCODE -> JSONObject().put("limits", JSONArray()).put("error",
                            AppLocalization.tr(appContext, "Check your OpenCode provider for usage limits.",
                                "Consulte os limites no provedor do modelo do OpenCode."))
                        EngineType.AGY -> {
                            if (glibcManager.isEngineInstalled()) {
                                runCatching {
                                    withTimeoutOrNull(timeoutMs.toLong().coerceAtMost(25_000L)) {
                                        modelRepo.refreshQuotaOnly(forceRefresh = force)
                                    }
                                }
                            }
                            buildLimits()
                        }
                    }
                    data.keys().forEach { out.put(it, data.get(it)) }
                }
                "models.refresh" -> {
                    val force = params.optBoolean("refresh", false)
                    val engine = appSettings.selectedEngine.value
                    when (engine) {
                        EngineType.AGY -> if (glibcManager.isEngineInstalled()) {
                            runCatching {
                                withTimeoutOrNull(timeoutMs.toLong().coerceAtMost(28_000L)) {
                                    modelRepo.refreshModelsAndQuota(forceRefresh = force)
                                }
                            }
                        }
                        EngineType.OPENCODE -> if (openCodeInstallManager.isInstalled()) {
                            runCatching {
                                withTimeoutOrNull(timeoutMs.toLong().coerceAtMost(28_000L)) {
                                    openCodeModelRepo.refreshModels(forceRefresh = force)
                                }
                            }
                        }
                        EngineType.CODEX -> {
                            codexCatalog = readCodexCatalog(File(alpineManager.alpineDir, "root/.codex/models_cache.json"))
                        }
                    }
                    out.put("models", buildModelsJson(engine))
                    out.put("defaults", currentOptionsJson())
                    val rawErr = when (engine) {
                        EngineType.AGY -> modelRepo.lastError.value
                        EngineType.OPENCODE -> openCodeModelRepo.lastError.value
                        EngineType.CODEX -> null
                    }
                    val needsAuth = engine == EngineType.AGY &&
                        (rawErr == DynamicModelRepository.QUOTA_ERR_AUTH_REQUIRED ||
                            !authManager.hasSavedCredentials(bootstrapper.homeDir))
                    out.put("needsAuth", needsAuth)
                    val displayErr = when {
                        needsAuth -> null
                        rawErr == DynamicModelRepository.QUOTA_ERR_NOT_INSTALLED ->
                            AppLocalization.tr(
                                appContext,
                                "Install Antigravity in Local Setup to load models.",
                                "Instale o Antigravity na Configuração Local para carregar os modelos."
                            )
                        !rawErr.isNullOrBlank() -> DynamicModelRepository.sanitizeErrorText(rawErr)
                        else -> null
                    }
                    if (!displayErr.isNullOrBlank()) {
                        out.put("error", displayErr)
                    }
                }
                "notifications.register", "notifications.unregister" -> {
                    // Local mode does not use remote FCM push relay.
                }
                else -> return@runBlocking fail("bad_request", "Unknown local method: $method")
            }
            out
        }.getOrElse { e ->
            fail("internal", e.message ?: "Local runtime error")
        }
    }

    override fun stream(
        ticket: String,
        requestId: String,
        method: String,
        params: JSONObject,
        onEvent: (JSONObject) -> Unit,
    ): Int {
        if (method != "turn.start") {
            onEvent(JSONObject().put("event", "turn.failed").put("error", JSONObject().put("code", "bad_request").put("message", "Unsupported stream: $method")))
            return 1
        }
        streamCancelled.remove(requestId)

        val requestedChatId = params.optString("chatId").takeIf { it.isNotEmpty() && it != "null" }
        if (streamManager.isGenerating.value) {
            onEvent(JSONObject().put("event", "turn.failed").put("error", JSONObject()
                .put("code", "local_busy").put("message", AppLocalization.tr(appContext,
                    "Wait for the current local turn to finish.", "Aguarde o fim do turno local atual."))))
            return 1
        }
        val saved = requestedChatId?.let { runBlocking(Dispatchers.IO) { conversationManager.externalSession(it) } }
        // A stale folder in the UI or a forged transcript cannot redirect a resumed CLI.
        if (saved != null && runBlocking(Dispatchers.IO) {
                workspaceManager.listWorkspaces().none { it.exists && it.path == saved.workspace }
            }) {
            onEvent(JSONObject().put("event", "turn.failed").put("error", JSONObject()
                .put("code", "local_workspace_missing").put("message", AppLocalization.tr(appContext,
                    "Restore access to this chat’s project before continuing.",
                    "Restaure o acesso ao projeto desta conversa antes de continuar."))))
            return 1
        }
        val switched = requestedChatId != null && runBlocking(Dispatchers.IO) { selectConversation(requestedChatId, saved) }
        if (!isActiveEngineReady()) {
            onEvent(
                JSONObject()
                    .put("event", "turn.failed")
                    .put(
                        "error",
                        JSONObject()
                            .put("code", "local_setup_required")
                            .put("message", "Local runtime is not installed yet. Open Local Setup to finish installation.")
                    )
            )
            localSetupNeededListener?.invoke()
            return 1
        }

        val requestedFolder = saved?.workspace ?: params.optString("folder").takeIf { it.isNotEmpty() && it != "null" }
        val rawText = params.optString("text")
        val attachments = params.optJSONArray("attachments") ?: JSONArray()
        val opts = params.optJSONObject("options")

        // Stale UI options from another engine must not replace the restored preferences.
        opts?.takeUnless { switched }?.let {
            it.optString("model").takeIf { v -> v.isNotEmpty() && v != "null" }?.let { m -> applyOption("model", m) }
            it.optString("effort").takeIf { v -> v.isNotEmpty() && v != "null" }?.let { e -> applyOption("effort", e) }
            it.optString("mode").takeIf { v -> v.isNotEmpty() && v != "null" }?.let { md -> applyOption("mode", md) }
        }

        if (!requestedFolder.isNullOrBlank()) {
            appSettings.setActiveWorkspace(requestedFolder)
        }

        val localPrompt = LocalPrompt(bootstrapper.homeDir,
            AppLocalization.tr(appContext, "Describe the attached image.", "Descreva a imagem anexada."))
        val startedAtMs = System.currentTimeMillis()
        var observerJob: Job? = null

        val isDotInternal = params.optBoolean("dotInternal", false)
        var createdDotChatId: String? = null

        return try {
            val prompt = try {
                localPrompt.prepare(rawText, attachments)
            } catch (_: Exception) {
                error(appContext.getString(moe.n4tsu.agyremote.R.string.cannot_read_photo))
            }
            onEvent(
                JSONObject()
                    .put("event", "transport.connected")
                    .put("_p2p", JSONObject().put("rtt_ms", 0).put("transport", "local"))
            )

            runBlocking(Dispatchers.IO) {
                val previousChatId = streamManager.conversationId.value
                if (requestedChatId != null && streamManager.conversationId.value != requestedChatId) {
                    streamManager.switchConversation(requestedChatId)
                } else if (requestedChatId == null && streamManager.conversationId.value != null) {
                    streamManager.resetConversationSession()
                }

                val existingIds = streamManager.messages.value.map { it.id }.toHashSet()
                val baselineTurnUsage = streamManager.latestTurnTokenUsage.value
                var sentChatId = requestedChatId ?: streamManager.conversationId.value
                var emittedChatEvent = false
                val emittedText = mutableMapOf<String, Int>()
                val emittedThinking = mutableMapOf<String, Int>()
                val emittedNotices = mutableSetOf<String>()
                val emittedSteps = HashMap<String, String>()
                var lastPlanJson = ""
                var lastContextUsed = -1L
                var lastEmittedUsageSig = ""
                var finalTurnUsage: TokenUsage? = null
                var finalDurationSec: Double? = null
                val externalTurn = appSettings.selectedEngine.value.isExternalCli
                var sawGenerating = false
                var emittedAuthAlert = false

                fun hasTokens(u: TokenUsage?): Boolean =
                    u != null && (u.totalTokens > 0 || u.inputTokens > 0 || u.outputTokens > 0 || u.thinkingTokens > 0)

                fun captureUsage(agentMsg: ChatMessage.Agent?, emitLive: Boolean) {
                    if (agentMsg != null && agentMsg.durationSeconds > 0.0) {
                        finalDurationSec = agentMsg.durationSeconds
                    }
                    val latest = streamManager.latestTurnTokenUsage.value
                    val candidate = agentMsg?.usage?.takeIf(::hasTokens)
                        ?: latest.takeIf { it != baselineTurnUsage && hasTokens(it) }
                    if (candidate != null) {
                        finalTurnUsage = candidate
                        if (emitLive) {
                            val obj = tokenUsageToJson(candidate)
                            val sig = obj.toString()
                            if (sig != lastEmittedUsageSig) {
                                lastEmittedUsageSig = sig
                                onEvent(JSONObject().put("event", "turn.usage").put("usage", obj))
                            }
                        }
                    }
                }

                fun emitChatIfKnown() {
                    if (emittedChatEvent) return
                    val cid = streamManager.conversationId.value ?: sentChatId ?: return
                    if (cid.isNotBlank()) {
                        sentChatId = cid
                        if (isDotInternal) createdDotChatId = cid
                        emittedChatEvent = true
                        if (!isDotInternal) {
                            onEvent(
                                JSONObject()
                                    .put("event", "turn.chat")
                                    .put("chatId", cid)
                                    .put("folder", appSettings.activeWorkspace.value)
                            )
                        }
                    }
                }

                // Emit existing chat ID immediately if continuing a chat.
                emitChatIfKnown()

                // Launch prompt send.
                val sendResult = streamManager.sendUserPrompt(prompt, imagePaths = localPrompt.imagePaths)
                if (sendResult.isFailure) {
                    val err = sendResult.exceptionOrNull()?.message ?: "Failed to start local turn"
                    onEvent(
                        JSONObject()
                            .put("event", "turn.failed")
                            .put("error", JSONObject().put("code", "local_error").put("message", err))
                    )
                    return@runBlocking 1
                }

                // Wait briefly for initial chat ID / generation start.
                val job = streamScope.launch {
                    while (!streamCancelled.contains(requestId)) {
                        emitChatIfKnown()

                        // Surface local auth requests to UI cleanly.
                        val authEv = streamManager.authEvent.value
                        if (authEv != null && !emittedAuthAlert) {
                            emittedAuthAlert = true
                            localAuthNeededListener?.invoke()
                            onEvent(
                                JSONObject()
                                    .put("event", "turn.notice")
                                    .put("code", "auth_required")
                                    .put("message", "Sign in required for local CLI")
                            )
                        }

                        // Emit plan checklist updates.
                        val steps = streamManager.liveSteps.value
                        if (steps.isNotEmpty()) {
                            val planArr = checklistToPlanJson(steps)
                            val s = planArr.toString()
                            if (s != lastPlanJson) {
                                lastPlanJson = s
                                onEvent(JSONObject().put("event", "turn.plan").put("plan", planArr))
                            }
                        }

                        // Emit context / token updates.
                        val usage = streamManager.sessionTokenUsage.value
                        if (usage.totalTokens > 0 && usage.totalTokens.toLong() != lastContextUsed) {
                            lastContextUsed = usage.totalTokens.toLong()
                            onEvent(
                                JSONObject()
                                    .put("event", "turn.context")
                                    .put("used", lastContextUsed)
                                    .put("size", 1_048_576L)
                            )
                        }

                        // Emit new agent / tool deltas.
                        // Read completion first, so a final text delta cannot slip between the
                        // message snapshot and the decision to stop polling.
                        val generating = streamManager.isGenerating.value
                        val newMsgs = streamManager.messages.value.filter { it.id !in existingIds }
                        for (m in newMsgs) {
                            when (m) {
                                is ChatMessage.Tool -> {
                                    val stepObj = toolCallToStepJson(m.toolCall)
                                    val key = stepObj.optString("id")
                                    val sig = stepObj.toString()
                                    if (emittedSteps[key] != sig) {
                                        emittedSteps[key] = sig
                                        onEvent(JSONObject().put("event", "turn.step").put("step", stepObj))
                                    }
                                }
                                is ChatMessage.Agent -> {
                                    val think = m.thinking.orEmpty()
                                    val thinkStart = emittedThinking[m.id] ?: 0
                                    if (think.length > thinkStart) {
                                        val delta = think.substring(thinkStart)
                                        emittedThinking[m.id] = think.length
                                        onEvent(JSONObject().put("event", "turn.thinking").put("text", delta))
                                    }
                                    val textStart = emittedText[m.id] ?: 0
                                    if (m.content.length > textStart) {
                                        val separator = if (textStart == 0 && emittedText.isNotEmpty()) "\n\n" else ""
                                        val delta = separator + m.content.substring(textStart)
                                        emittedText[m.id] = m.content.length
                                        onEvent(JSONObject().put("event", "turn.text").put("text", delta))
                                    }
                                }
                                is ChatMessage.SystemNotice -> {
                                    if (m.isError && emittedNotices.add(m.id)) {
                                        onEvent(
                                            JSONObject()
                                                .put("event", "turn.notice")
                                                .put("code", "notice")
                                                .put("message", m.message)
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        }
                        captureUsage(newMsgs.filterIsInstance<ChatMessage.Agent>().lastOrNull(), emitLive = true)

                        // External sendUserPrompt sets generating synchronously, even for a
                        // tool-only or very fast turn that finished before our first poll.
                        if (externalTurn && !generating) break
                        if (generating) sawGenerating = true
                        val elapsed = System.currentTimeMillis() - startedAtMs
                        if ((sawGenerating && !generating) || (!sawGenerating && elapsed > 4_000L && newMsgs.any { it is ChatMessage.Agent && !it.isStreaming })) {
                            break
                        }
                        if (streamManager.engineError.value != null && !generating && elapsed > 1_500L) {
                            break
                        }
                        delay(80L)
                    }
                }
                observerJob = job
                activeStreams[requestId] = job
                job.join()

                // Final pass to capture final result duration and token usage emitted on the finishing tick.
                val finalAgent = streamManager.messages.value
                    .filter { it.id !in existingIds }
                    .filterIsInstance<ChatMessage.Agent>()
                    .lastOrNull()
                captureUsage(finalAgent, emitLive = false)

                emitChatIfKnown()
                // Only Antigravity can resolve a temporary local ID. A failed external CLI
                // without a session must leave the draft unbound, never a phantom drawer item.
                if (!emittedChatEvent && !externalTurn && !isDotInternal) {
                    val fallbackId = sentChatId ?: "local-${System.currentTimeMillis()}"
                    onEvent(
                        JSONObject()
                            .put("event", "turn.chat")
                            .put("chatId", fallbackId)
                            .put("folder", appSettings.activeWorkspace.value)
                    )
                }

                if (isDotInternal) {
                    val dotCid = createdDotChatId ?: streamManager.conversationId.value
                    if (!dotCid.isNullOrBlank() && dotCid != previousChatId) {
                        runCatching { streamManager.deleteConversation(dotCid) }
                    } else {
                        runCatching { streamManager.resetConversationSession() }
                    }
                    if (!previousChatId.isNullOrBlank()) {
                        runCatching { streamManager.switchConversation(previousChatId, onlyIfIdle = true) }
                    }
                }

                if (streamCancelled.remove(requestId)) {
                    onEvent(JSONObject().put("event", "turn.stopped"))
                } else {
                    val engineErr = streamManager.engineError.value
                    if (!engineErr.isNullOrBlank() && emittedText.isEmpty()) {
                        onEvent(
                            JSONObject()
                                .put("event", "turn.failed")
                                .put("error", JSONObject().put("code", "local_error").put("message", engineErr))
                        )
                    } else {
                        val secs = finalDurationSec?.takeIf { it > 0.0 }
                            ?: ((System.currentTimeMillis() - startedAtMs) / 1000.0)
                        val finished = JSONObject().put("event", "turn.finished").put("seconds", secs)
                        finalTurnUsage?.takeIf(::hasTokens)?.let { finished.put("usage", tokenUsageToJson(it)) }
                        onEvent(finished)
                    }
                }
                0
            }
        } catch (e: Exception) {
            onEvent(
                JSONObject()
                    .put("event", "turn.failed")
                    .put("error", JSONObject().put("code", "local_error").put("message", e.message ?: "Local stream error"))
            )
            1
        } finally {
            localPrompt.close()
            observerJob?.cancel()
            activeStreams.remove(requestId)
            streamCancelled.remove(requestId)
        }
    }

    override fun cancel(requestId: String) {
        streamCancelled.add(requestId)
        activeStreams.remove(requestId)?.cancel()
    }

    override fun close() {
        streamScope.cancel()
    }

    private suspend fun buildInfo(): JSONObject {
        val engine = appSettings.selectedEngine.value
        val folders = runCatching { workspaceManager.listWorkspaces() }.getOrDefault(emptyList())
        val folderArr = JSONArray()
        for (f in folders) {
            folderArr.put(
                JSONObject()
                    .put("path", f.path)
                    .put("name", f.name)
                    .put("kind", detectFolderKind(File(f.path)))
            )
        }
        if (folderArr.length() == 0) {
            val active = appSettings.activeWorkspace.value
            folderArr.put(
                JSONObject()
                    .put("path", active)
                    .put("name", File(active).name.ifBlank { "home" })
                    .put("kind", JSONObject.NULL)
            )
        }

        when (engine) {
            EngineType.AGY -> if (glibcManager.isEngineInstalled() && authManager.hasSavedCredentials(bootstrapper.homeDir)) {
                streamScope.launch { runCatching { modelRepo.refreshModelsAndQuota(forceRefresh = false) } }
            }
            EngineType.OPENCODE -> if (openCodeInstallManager.isInstalled()) {
                streamScope.launch { runCatching { openCodeModelRepo.refreshModels(forceRefresh = false) } }
            }
            EngineType.CODEX -> codexCatalog = readCodexCatalog(File(alpineManager.alpineDir, "root/.codex/models_cache.json"))
        }
        val modelsArr = buildModelsJson(engine)
        val modesArr = JSONArray(
            listOf(
                Triple("default", "Default", "Ask before edits and commands."),
                Triple("accept-edits", "Accept edits", "Approve file edits without asking."),
                Triple("auto", "Auto", "Approve edits and safe commands automatically."),
                Triple("plan", "Plan", "Plan carefully before executing changes."),
                Triple("turbo", "Turbo", "Allows every request without asking."),
            ).map { (id, name, desc) ->
                JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("description", desc)
                    .put("bypassesPermissions", id == "turbo")
            }
        )

        val cmds = listOf(
            "help" to "Show available commands",
            "diff" to "Open Git Diff Viewer",
            "search" to "Search code across workspace",
            "artifacts" to "Open generated artifacts",
            "swarm" to "Open multi-agent swarm overview",
            "voice" to "Launch hands-free Live Voice mode",
            "terminal" to "Open Alpine Linux terminal",
            "todo" to "Open built-in To-Do list",
            "logs" to "View session debug logs",
            "btw" to "Ask a quick side question",
            "effort" to "Switch reasoning effort level",
            "usage" to "Show quota and token usage",
            "compact" to "Compact conversation context",
            "init" to "Create AGENTS.md for workspace",
        )
        val cmdArr = JSONArray(cmds.filter { (name, _) -> name != "effort" || engine.isExternalCli }.map { (n, d) -> JSONObject().put("name", n).put("description", d) })

        val engineVersion = when (engine) {
            EngineType.AGY -> appSettings.cachedEngineVersion.value.ifBlank { EngineUpdateManager.CURRENT_ENGINE_VERSION }
            EngineType.CODEX -> codexInstallManager.getInstalledVersion() ?: "not-installed"
            EngineType.OPENCODE -> openCodeInstallManager.getInstalledVersion() ?: "not-installed"
        }

        val localName = com.androidworkspace.ui.i18n.AppLocalization.tr(
            appContext,
            "This Device (Local)",
            "Este Dispositivo (Local)"
        )

        return JSONObject()
            .put("protocol", 1)
            .put(
                "computer",
                JSONObject()
                    .put("name", localName)
                    .put("model", HARDWARE_MODEL)
                    .put("os", "Android ${Build.VERSION.RELEASE} • ${engine.displayName}")
            )
            .put("agy", JSONObject().put("name", engine.displayName).put("version", engineVersion))
            .put(
                "connector",
                JSONObject()
                    .put("version", BuildConfig.VERSION_NAME)
                    .put("minAppVersion", "1.0")
                    .put("autoUpdate", false)
            )
            .put("folders", folderArr)
            .put("models", modelsArr)
            .put("modes", modesArr)
            .put("defaults", currentOptionsJson())
            .put("commands", cmdArr)
            .put("_p2p", JSONObject().put("rtt_ms", 0).put("transport", "local"))
    }

    private fun effortLabel(id: String): String = when (id.lowercase()) {
        "default" -> com.androidworkspace.ui.i18n.AppLocalization.tr(appContext, "Default", "Padrão")
        "none" -> AppLocalization.tr(appContext, "None", "Nenhum")
        "minimal" -> AppLocalization.tr(appContext, "Minimal", "Mínimo")
        "low" -> AppLocalization.tr(appContext, "Low", "Baixo")
        "medium" -> AppLocalization.tr(appContext, "Medium", "Médio")
        "high" -> AppLocalization.tr(appContext, "High", "Alto")
        "xhigh" -> AppLocalization.tr(appContext, "XHigh", "Muito alto")
        "max" -> AppLocalization.tr(appContext, "Max", "Máximo")
        else -> id.replaceFirstChar { it.uppercase() }
    }

    internal fun cachedModels(): ModelsReply = ModelsReply.from(JSONObject()
        .put("models", buildModelsJson(appSettings.selectedEngine.value))
        .put("defaults", currentOptionsJson()))

    @Volatile private var codexCatalog: List<CodexChoice> = emptyList()

    private fun buildModelsJson(engine: EngineType): JSONArray {
        // AGY encodes its tier in the model ID. Only OpenCode consumes #variant.
        val openCodeEfforts = JSONArray(AppSettings.VALID_OPENCODE_EFFORTS.map { id ->
            JSONObject().put("id", id).put("name", effortLabel(id))
        })
        val arr = JSONArray()
        when (engine) {
            EngineType.AGY -> {
                val list = modelRepo.availableModels.value.ifEmpty { DynamicModelRepository.STATIC_FALLBACK_MODELS }
                for (m in list) {
                    arr.put(
                        JSONObject()
                            .put("id", m.id)
                            .put("name", m.displayName)
                            .put("efforts", JSONArray())
                    )
                }
            }
            EngineType.OPENCODE -> {
                val list = openCodeModelRepo.models.value
                val selected = appSettings.openCodeModel.value.substringBefore('#')
                for (m in list) {
                    val name = if (m.isFree) AppLocalization.tr(appContext,
                        "${m.displayName} (Free)", "${m.displayName} (Grátis)") else m.displayName
                    arr.put(JSONObject().put("id", m.id).put("name", name).put("efforts", openCodeEfforts))
                }
                // Keep a configured provider/model selectable while offline or outside models.dev.
                if (selected.isNotBlank() && selected != "opencode/default" && list.none { it.id == selected }) {
                    arr.put(JSONObject().put("id", selected).put("name", selected).put("efforts", openCodeEfforts))
                }
                if (arr.length() == 0) {
                    arr.put(JSONObject().put("id", "opencode/default")
                        .put("name", AppLocalization.tr(appContext, "OpenCode Default", "OpenCode padrão"))
                        .put("efforts", openCodeEfforts))
                }
            }
            EngineType.CODEX -> {
                val choices = codexChoices(codexCatalog, appSettings.codexModel.value)
                for (choice in choices) {
                    val levels = JSONArray(choice.levels.map { id ->
                        JSONObject().put("id", id).put("name", effortLabel(id))
                    })
                    arr.put(JSONObject().put("id", choice.id).put("name", choice.name).put("efforts", levels))
                }
            }
        }
        return arr
    }

    private fun defaultCodexModel() = appSettings.codexModel.value.ifBlank {
        codexCatalog.firstOrNull()?.id ?: "gpt-5-codex"
    }

    private fun currentOptionsJson(): JSONObject {
        val engine = appSettings.selectedEngine.value
        val model = when (engine) {
            EngineType.AGY -> appSettings.selectedModel.value.ifBlank { AppSettings.DEFAULT_MODEL }
            EngineType.OPENCODE -> appSettings.openCodeModel.value.substringBefore('#').ifBlank {
                openCodeModelRepo.models.value.firstOrNull()?.id ?: "opencode/default"
            }
            EngineType.CODEX -> defaultCodexModel()
        }
        val mode = when (AppSettings.normalizeExecutionMode(appSettings.executionMode.value)) {
            "plan" -> "plan"
            "accept-edits" -> "accept-edits"
            "auto" -> "auto"
            "turbo" -> "turbo"
            else -> "default"
        }
        return JSONObject()
            .put("model", model)
            .put("effort", if (engine.isExternalCli) appSettings.effortForEngine(engine) else JSONObject.NULL)
            .put("mode", mode)
    }

    /** Keep local preferences in tap order. No network, PTY or binder round trip is involved. */
    internal fun applyOption(option: String, value: String) {
        when (option) {
            "model" -> when (appSettings.selectedEngine.value) {
                EngineType.AGY -> appSettings.setModel(value)
                EngineType.OPENCODE -> appSettings.setOpenCodeModel(value)
                EngineType.CODEX -> {
                    appSettings.setCodexModel(value)
                    if (appSettings.codexEffort.value !in codexChoices(codexCatalog, value).firstOrNull { it.id == value }?.levels.orEmpty())
                        appSettings.setCodexEffort("default")
                }
            }
            "effort" -> when (appSettings.selectedEngine.value) {
                EngineType.OPENCODE -> appSettings.setOpenCodeEffort(value)
                EngineType.CODEX -> {
                    val id = defaultCodexModel()
                    val levels = codexChoices(codexCatalog, id).firstOrNull { it.id == id }?.levels.orEmpty()
                    appSettings.setCodexEffort(if (value in levels) value else "default")
                }
                else -> Unit
            }
            "mode" -> {
                appSettings.setExecutionMode(value)
                when (AppSettings.normalizeExecutionMode(value)) {
                    "turbo" -> appSettings.setPermissionMode("allow")
                    "auto", "accept-edits" -> appSettings.setPermissionMode("allow-edits")
                    else -> appSettings.setPermissionMode("ask")
                }
            }
        }
    }

    private suspend fun buildChatsList(): JSONArray {
        val arr = JSONArray()
        val items = runCatching { conversationManager.getConversations() }.getOrDefault(emptyList())
        val activeId = streamManager.conversationId.value
        val activeGenerating = streamManager.isGenerating.value
        val folder = appSettings.activeWorkspace.value

        for (c in items) {
            if (isInternalDotTranscript(c.title, c.firstUserPrompt)) continue
            val state = if (c.id == activeId && activeGenerating) "running" else "idle"
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("title", c.title.ifBlank { c.firstUserPrompt.take(48).ifBlank { "New chat" } })
                    .put("folder", c.workspacePath ?: folder)
                    .put("updated", Instant.ofEpochMilli(c.lastModified).toString())
                    .put("state", state)
                    .put("revision", c.turnCount.toString())
            )
        }
        return arr
    }

    private suspend fun buildOpenChat(chatId: String): JSONObject {
        val isActive = chatId == streamManager.conversationId.value
        val chatMessages = if (isActive && streamManager.messages.value.isNotEmpty()) {
            streamManager.messages.value
        } else {
            runCatching { conversationManager.loadConversationMessages(chatId) }.getOrDefault(emptyList())
        }
        val wireMessages = convertMessagesToWire(chatMessages, isActive && streamManager.isGenerating.value)
        val used = if (isActive) streamManager.sessionTokenUsage.value.totalTokens.toLong()
            else StreamJsonManager.computeTokenUsageSummary(chatMessages).first.totalTokens.toLong()
        return JSONObject()
            .put("chatId", chatId)
            .put("state", if (isActive && streamManager.isGenerating.value) "running" else "idle")
            .put("readable", true)
            .put("context", if (used > 0) JSONObject().put("used", used).put("size", 1_048_576L) else JSONObject.NULL)
            .put("options", currentOptionsJson())
            .put("messages", wireMessages)
    }

    private fun convertMessagesToWire(list: List<ChatMessage>, isLive: Boolean): JSONArray {
        val arr = JSONArray()
        var currentAgent: JSONObject? = null
        var currentSteps = JSONArray()

        fun flushAgent() {
            currentAgent?.let { ag ->
                ag.put("steps", currentSteps)
                arr.put(ag)
            }
            currentAgent = null
            currentSteps = JSONArray()
        }

        for (m in list) {
            when (m) {
                is ChatMessage.User -> {
                    flushAgent()
                    arr.put(
                        JSONObject()
                            .put("id", m.id)
                            .put("from", "user")
                            .put("text", m.content)
                    )
                }
                is ChatMessage.Tool -> {
                    if (currentAgent == null) {
                        currentAgent = JSONObject()
                            .put("id", "ag-${m.id}")
                            .put("from", "agent")
                            .put("text", "")
                            .put("live", isLive && m.toolCall.isExecuting)
                    }
                    currentSteps.put(toolCallToStepJson(m.toolCall))
                }
                is ChatMessage.Agent -> {
                    val ag = currentAgent ?: JSONObject()
                        .put("id", m.id)
                        .put("from", "agent")
                        .put("text", "")
                    ag.put("id", m.id)
                    val prev = ag.optString("text")
                    ag.put("text", if (prev.isEmpty()) m.content else "$prev\n\n${m.content}")
                    if (!m.thinking.isNullOrBlank()) ag.put("thinking", m.thinking)
                    if (m.durationSeconds > 0.0) ag.put("seconds", m.durationSeconds)
                    m.usage?.takeIf {
                        it.totalTokens > 0 || it.inputTokens > 0 || it.outputTokens > 0 || it.thinkingTokens > 0
                    }?.let { ag.put("usage", tokenUsageToJson(it)) }
                    ag.put("live", m.isStreaming)
                    currentAgent = ag
                }
                is ChatMessage.SystemNotice -> {
                    flushAgent()
                    arr.put(
                        JSONObject()
                            .put("id", m.id)
                            .put("from", "agent")
                            .put("text", if (m.isError) "⚠️ ${m.message}" else m.message)
                            .put("live", false)
                    )
                }
                is ChatMessage.Btw -> {
                    flushAgent()
                    arr.put(
                        JSONObject()
                            .put("id", "${m.id}-q")
                            .put("from", "user")
                            .put("text", "/btw ${m.question}")
                    )
                    arr.put(
                        JSONObject()
                            .put("id", "${m.id}-a")
                            .put("from", "agent")
                            .put("text", m.answer)
                            .put("live", m.isLoading)
                    )
                }
            }
        }
        flushAgent()
        return arr
    }

    private fun tokenUsageToJson(u: TokenUsage): JSONObject {
        val total = if (u.totalTokens > 0) u.totalTokens else (u.inputTokens + u.outputTokens + u.thinkingTokens)
        return JSONObject()
            .put("input_tokens", u.inputTokens.coerceAtLeast(0))
            .put("output_tokens", u.outputTokens.coerceAtLeast(0))
            .put("thinking_tokens", u.thinkingTokens.coerceAtLeast(0))
            .put("total_tokens", total.coerceAtLeast(0))
    }

    private fun toolCallToStepJson(tc: ToolCall): JSONObject {
        val resolved = ActionResolver.resolve(tc)
        val kind = when (resolved.type) {
            ToolActionType.READ -> "read"
            ToolActionType.EDIT, ToolActionType.WRITE -> "edit"
            ToolActionType.COMMAND -> "run"
            ToolActionType.SEARCH -> "search"
            ToolActionType.SUBAGENT -> "think"
            ToolActionType.GENERIC -> "other"
        }
        val status = when {
            tc.isError -> "failed"
            tc.isExecuting -> "running"
            else -> "done"
        }
        val detail = buildString {
            if (tc.parametersJson.isNotBlank()) {
                append(tc.parametersJson)
            }
            if (tc.output.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append(tc.output.take(4000))
            }
        }.ifBlank { null }
        return JSONObject()
            .put("id", tc.id)
            .put("kind", kind)
            .put("title", resolved.headline)
            .put("status", status)
            .put("detail", detail ?: JSONObject.NULL)
    }

    private fun checklistToPlanJson(steps: List<ChecklistStep>): JSONArray {
        return JSONArray(
            steps.map { s ->
                val status = when (s.status.lowercase()) {
                    "done", "completed" -> "done"
                    "in_progress", "active" -> "active"
                    else -> "pending"
                }
                JSONObject().put("text", s.title).put("status", status)
            }
        )
    }

    private suspend fun searchFiles(folder: String, query: String): JSONArray {
        val dir = File(folder.ifBlank { appSettings.activeWorkspace.value })
        if (!dir.exists() || !dir.isDirectory) return JSONArray()
        val showHidden = appSettings.workspaceShowHiddenFiles.value
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            val results = runCatching {
                workspaceManager.searchFilesRecursive(
                    rootPath = dir.absolutePath,
                    workspacePath = dir.absolutePath,
                    query = trimmed,
                    showHidden = showHidden,
                    maxResults = 200,
                )
            }.getOrDefault(emptyList())
            return JSONArray(
                results.take(200).map { r ->
                    JSONObject()
                        .put("path", r.relativePath)
                        .put("size", r.item.sizeBytes)
                }
            )
        }
        val skipped = setOf(".git", "node_modules", "build", ".gradle", ".idea", "__pycache__")
        val hits = ArrayList<JSONObject>(200)
        val rootPath = dir.toPath()
        dir.walkTopDown()
            .onEnter { f ->
                val n = f.name
                f == dir || (n !in skipped && (showHidden || !n.startsWith(".")))
            }
            .filter { it.isFile && (showHidden || !it.name.startsWith(".")) }
            .take(200)
            .forEach { f ->
                val rel = runCatching { rootPath.relativize(f.toPath()).toString() }.getOrDefault(f.name)
                hits.add(JSONObject().put("path", rel).put("size", f.length()))
            }
        return JSONArray(hits)
    }

    private suspend fun readFile(rawPath: String): JSONObject? {
        val clean = rawPath.removePrefix("file://").substringBefore('#')
        if (clean.isBlank()) return null
        val file = if (clean.startsWith("/")) File(clean) else File(appSettings.activeWorkspace.value, clean)
        if (!file.exists() || !file.isFile) return null
        val content = workspaceManager.readFileContentStructured(
            filePath = file.absolutePath,
            workspacePath = appSettings.activeWorkspace.value,
        )
        if (content.isBinary || content.error != null) return null
        return JSONObject()
            .put("path", file.absolutePath)
            .put("name", file.name)
            .put("text", content.content)
            .put("truncated", content.isTruncated)
    }

    private fun buildLimits(): JSONObject {
        val q = modelRepo.quotaInfo.value
        val arr = JSONArray()
        for (g in q.groups) {
            for ((idx, w) in g.windows.withIndex()) {
                val windowName = quotaWindow(w.windowName, w.label)
                val label = when (windowName) {
                    "five_hours" -> AppLocalization.tr(appContext, "5 hours", "5 horas")
                    "week" -> AppLocalization.tr(appContext, "Weekly", "Semanal")
                    else -> w.label.ifBlank { w.windowName }
                }
                arr.put(
                    JSONObject()
                        .put("id", "${g.groupName}-$windowName-$idx")
                        .put("group", g.groupName)
                        .put("window", windowName)
                        .put("label", label)
                        .put("remaining", w.remainingPercent.toDouble())
                        .put("resets", if (w.resetsAtEpochMs > 0L) Instant.ofEpochMilli(w.resetsAtEpochMs).toString() else JSONObject.NULL)
                )
            }
        }
        val out = JSONObject()
            .put("fetched", Instant.ofEpochMilli(if (q.lastRefreshedMs > 0L) q.lastRefreshedMs else System.currentTimeMillis()).toString())
            .put("limits", arr)
            .put("credits", q.credits ?: JSONObject.NULL)
        if (arr.length() == 0) {
            val installed = runCatching { glibcManager.isEngineInstalled() }.getOrDefault(false)
            val hasCreds = runCatching { authManager.hasSavedCredentials(bootstrapper.homeDir) }.getOrDefault(false)
            val repoErr = modelRepo.lastError.value
            val needsAuth = installed && (!hasCreds || repoErr == DynamicModelRepository.QUOTA_ERR_AUTH_REQUIRED)
            val errMsg = when {
                !installed -> AppLocalization.tr(appContext, "Local runtime is not installed.", "Ambiente local não instalado.")
                needsAuth -> AppLocalization.tr(appContext, "Sign in to Antigravity to view plan limits.", "Faça login no Antigravity para ver os limites do plano.")
                repoErr == DynamicModelRepository.QUOTA_ERR_NOT_INSTALLED -> AppLocalization.tr(appContext, "Local runtime is not installed.", "Ambiente local não instalado.")
                !repoErr.isNullOrBlank() -> repoErr
                else -> null
            }
            out.put("needsAuth", needsAuth)
            out.put("error", errMsg ?: JSONObject.NULL)
        } else {
            out.put("needsAuth", false)
        }
        return out
    }

    private fun detectFolderKind(dir: File): Any = when {
        File(dir, "Package.swift").exists() -> "swift"
        File(dir, "Cargo.toml").exists() -> "rust"
        File(dir, "package.json").exists() -> "node"
        File(dir, "pyproject.toml").exists() || File(dir, "requirements.txt").exists() -> "python"
        File(dir, "go.mod").exists() -> "go"
        File(dir, "build.gradle.kts").exists() || File(dir, "build.gradle").exists() -> "android"
        else -> JSONObject.NULL
    }

    private fun fail(code: String, message: String) = JSONObject()
        .put("ok", false)
        .put("error", JSONObject().put("code", code).put("message", message))

    companion object {
        const val TICKET = PairedDevice.LOCAL_TICKET
        const val ENDPOINT_ID = PairedDevice.LOCAL_ENDPOINT_ID
        const val HARDWARE_MODEL = PairedDevice.LOCAL_HARDWARE_MODEL

        fun owns(ticket: String): Boolean = ticket == TICKET

        internal fun isInternalDotTranscript(title: String?, firstPrompt: String?): Boolean {
            val t = title?.trim().orEmpty()
            val p = firstPrompt?.trim().orEmpty()
            return t.startsWith("[Contexto do Dot pessoal") ||
                t.startsWith("[Personal Dot context") ||
                p.startsWith("[Contexto do Dot pessoal") ||
                p.startsWith("[Personal Dot context")
        }

        fun localDevice(context: Context): PairedDevice = PairedDevice(
            ticket = TICKET,
            id = ENDPOINT_ID,
            name = com.androidworkspace.ui.i18n.AppLocalization.tr(
                context,
                "This Device (Local)",
                "Este Dispositivo (Local)"
            ),
            hardwareModel = HARDWARE_MODEL,
            relayAllowed = false,
            osVersion = "Android ${Build.VERSION.RELEASE}",
        )
    }
}

/** Codex populates this catalog during login and normal CLI usage. Never start a paid turn to probe models. */
internal data class CodexChoice(val id: String, val name: String, val levels: List<String>)

private fun fallbackLevels(id: String): List<String> = when {
    id.startsWith("gpt-5.5") || id.startsWith("gpt-5.4") || id.startsWith("gpt-5.3") ||
        id.startsWith("gpt-5.2") -> listOf("default", "low", "medium", "high", "xhigh")
    id.startsWith("gpt-5") || id.startsWith("o3") || id.startsWith("o4-") -> listOf("default", "low", "medium", "high")
    else -> emptyList()
}

internal fun codexChoices(cached: List<CodexChoice>, selected: String): List<CodexChoice> {
    val choices = cached.ifEmpty {
        listOf("gpt-5-codex" to "GPT-5 Codex", "o3" to "o3", "o4-mini" to "o4-mini", "gpt-4.1" to "GPT-4.1")
            .map { (id, name) -> CodexChoice(id, name, fallbackLevels(id)) }
    }
    return if (selected.isBlank() || choices.any { it.id == selected }) choices
        else choices + CodexChoice(selected, selected, fallbackLevels(selected))
}

internal fun readCodexCatalog(file: File): List<CodexChoice> = runCatching {
    if (!file.isFile || file.length() !in 1..4_194_304 || java.nio.file.Files.isSymbolicLink(file.toPath())) return emptyList()
    val entries = JSONObject(file.readText()).getJSONArray("models")
    (0 until entries.length()).mapNotNull { index ->
        val obj = entries.optJSONObject(index) ?: return@mapNotNull null
        if (obj.optString("visibility", "list") != "list") return@mapNotNull null
        val id = obj.optString("slug")
        if (!id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._/-]{0,127}"))) return@mapNotNull null
        val advertised = obj.optJSONArray("supported_reasoning_levels")
        val levels = if (advertised == null) fallbackLevels(id) else {
            val supported = (0 until advertised.length()).mapNotNull { i ->
                advertised.optJSONObject(i)?.optString("effort") ?: advertised.optString(i)
            }
            AppSettings.CODEX_EFFORTS.filter { it in supported }
                .let { if (it.isEmpty()) emptyList() else listOf("default") + it }
        }
        CodexChoice(id, obj.optString("display_name").ifBlank { id }, levels)
    }.distinctBy { it.id }
}.getOrDefault(emptyList())

internal fun quotaWindow(name: String, label: String): String {
    val text = "$name $label".lowercase().replace('_', ' ').replace('-', ' ')
    return when {
        listOf("5h", "5 h", "five hour").any(text::contains) -> "five_hours"
        "week" in text || "seman" in text -> "week"
        else -> "other"
    }
}
