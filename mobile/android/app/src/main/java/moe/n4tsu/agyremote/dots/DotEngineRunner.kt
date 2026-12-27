package moe.n4tsu.agyremote.dots

import android.content.Context
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.service.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.n4tsu.agyremote.net.Attachment
import moe.n4tsu.agyremote.net.ConnectorClient
import moe.n4tsu.agyremote.net.LocalWorkspaceTransport
import moe.n4tsu.agyremote.net.Options
import moe.n4tsu.agyremote.net.SharedTransport
import moe.n4tsu.agyremote.net.TurnTokens
import moe.n4tsu.agyremote.state.PairedDevice
import moe.n4tsu.agyremote.state.Store
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

data class DotTurnResult(
    val ok: Boolean,
    val text: String,
    val thinking: String? = null,
    val seconds: Double? = null,
    val tokens: TurnTokens? = null,
    val error: String? = null,
)

/**
 * Executes Dot turns and background 24h objectives against either the currently paired PC
 * (via protocol v1 P2P ConnectorClient) or the local Android runtime (via LocalWorkspaceTransport).
 */
object DotEngineRunner {

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    @Volatile
    private var activeRequestId: String? = null

    @Volatile
    private var activeTicket: String? = null

    @Volatile
    private var activeIsLocal: Boolean = true

    fun stopActiveTurn(context: Context) {
        val reqId = activeRequestId
        val ticket = activeTicket
        if (activeIsLocal) {
            runCatching { StreamJsonManager.getInstance(context.applicationContext).stopSession() }
            if (!reqId.isNullOrBlank()) {
                runCatching { LocalWorkspaceTransport(context.applicationContext).cancel(reqId) }
            }
        } else if (!reqId.isNullOrBlank() && !ticket.isNullOrBlank()) {
            val store = Store(context.applicationContext)
            runCatching { SharedTransport.get(store.secretKeyHex).cancel(reqId) }
        }
        activeRequestId = null
        activeTicket = null
        _isThinking.value = false
        _statusText.value = ""
    }

    internal fun serializeAttachments(attachments: List<Attachment>, basePrompt: String): Pair<JSONArray, String> {
        val items = JSONArray()
        val prompt = StringBuilder(basePrompt)
        for (a in attachments) {
            val path = a.path ?: if (a.kind != "image" && a.bytes == null) a.name else null
            if (path != null) {
                items.put(JSONObject().put("kind", "file").put("path", path))
                continue
            }
            if (a.kind == "image") {
                val data = a.data ?: a.bytes?.let { Base64.getEncoder().encodeToString(it) }
                if (data != null) {
                    val mime = a.mime ?: if (a.bytes?.take(4) == listOf(0x89.toByte(), 0x50, 0x4E, 0x47)) "image/png" else "image/jpeg"
                    items.put(
                        JSONObject()
                            .put("kind", "image")
                            .put("name", a.name)
                            .put("mime", mime)
                            .put("data", data),
                    )
                    continue
                }
            }
            val body = a.utf8Text
            if (body != null) {
                prompt.append("\n\n`${a.name}`:\n```\n$body\n```")
            }
        }
        return items to prompt.toString()
    }

    suspend fun runTurn(
        context: Context,
        prompt: String,
        attachments: List<Attachment> = emptyList(),
        preferredDeviceId: String? = null,
        isBackground: Boolean = false,
        timeoutMs: Long = 180_000L,
        onPartialText: ((String) -> Unit)? = null,
        onPartialThinking: ((String) -> Unit)? = null,
        onStatus: ((String) -> Unit)? = null,
    ): DotTurnResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val store = Store(appCtx)
        val appSettings = AppSettings.getInstance(appCtx)
        val repo = DotRepository.getInstance(appCtx)

        val devices = store.devices
        val targetDevice = preferredDeviceId?.let { id -> devices.firstOrNull { it.id == id } }
            ?: store.selectedDeviceId?.let { id -> devices.firstOrNull { it.id == id } }
            ?: devices.firstOrNull()

        val useLocal = targetDevice == null || targetDevice.isLocal
        if (useLocal) {
            val local = LocalWorkspaceTransport(appCtx)
            if (!local.isActiveEngineReady()) {
                return@withContext DotTurnResult(
                    ok = false,
                    text = "",
                    error = "Ambiente local não configurado. Abra Motores e Ecossistema para configurar.",
                )
            }
            if (isBackground && local.isGenerating) {
                return@withContext DotTurnResult(
                    ok = false,
                    text = "",
                    error = "BUSY",
                )
            }
        }

        val requestId = UUID.randomUUID().toString()
        val startedMs = System.currentTimeMillis()
        if (!isBackground) {
            activeRequestId = requestId
            activeTicket = targetDevice?.ticket
            activeIsLocal = useLocal
            _isThinking.value = true
            _statusText.value = ""
        }

        val textBuf = StringBuilder()
        val thinkingBuf = StringBuilder()
        var finalTokens: TurnTokens? = null
        var finalSeconds: Double? = null
        var errorMsg: String? = null
        var completed = false

        try {
            val (wireAttachments, effectivePrompt) = serializeAttachments(attachments, prompt)
            val params = JSONObject()
                .put("chatId", JSONObject.NULL)
                .put("dotInternal", true)
                .put("folder", appSettings.activeWorkspace.value.ifBlank { JSONObject.NULL })
                .put("text", effectivePrompt)
                .put("attachments", wireAttachments)
                .put(
                    "options",
                    Options(
                        model = appSettings.modelForEngine(appSettings.selectedEngine.value).ifBlank { null },
                        effort = appSettings.effortForEngine(appSettings.selectedEngine.value).ifBlank { null },
                        mode = if (repo.profile.value.autoApproveLowRisk) "auto" else appSettings.executionMode.value.ifBlank { null },
                    ).json(),
                )

            val flow = if (useLocal) {
                val local = LocalWorkspaceTransport(appCtx)
                ConnectorClient(local, PairedDevice.LOCAL_ENDPOINT_ID).startTurn(requestId, params)
            } else {
                val remote = SharedTransport.get(store.secretKeyHex)
                ConnectorClient(remote, targetDevice!!.ticket).startTurn(requestId, params)
            }

            val finished = withTimeoutOrNull(timeoutMs) {
                flow.collect { ev ->
                    when (ev.optString("event")) {
                        "turn.text" -> {
                            val delta = ev.optString("text").ifEmpty { ev.optString("delta") }
                            if (delta.isNotEmpty()) {
                                textBuf.append(delta)
                                onPartialText?.invoke(textBuf.toString())
                            }
                        }
                        "turn.thinking" -> {
                            val delta = ev.optString("text").ifEmpty { ev.optString("delta") }
                            if (delta.isNotEmpty()) {
                                thinkingBuf.append(delta)
                                onPartialThinking?.invoke(thinkingBuf.toString())
                            }
                        }
                        "turn.step" -> {
                            val stepObj = ev.optJSONObject("step")
                            val title = (stepObj?.optString("title") ?: ev.optString("title")).trim()
                            if (title.isNotEmpty()) {
                                if (!isBackground) _statusText.value = title
                                onStatus?.invoke(title)
                            }
                        }
                        "turn.approval" -> {
                            val appObj = ev.optJSONObject("approval") ?: ev
                            val title = appObj.optString("title").ifBlank { "Aprovação solicitada" }
                            val detail = appObj.optString("command").ifBlank { appObj.optString("path") }
                            val approvalId = appObj.optString("id").ifBlank { null }
                            repo.recordApproval(
                                DotApprovalEntry(
                                    title = title,
                                    detail = detail,
                                    status = DotApprovalStatus.PENDING,
                                    source = if (useLocal) "dot" else "remote",
                                    pendingApprovalId = approvalId,
                                    hostId = targetDevice?.id,
                                ),
                            )
                        }
                        "turn.usage" -> {
                            TurnTokens.from(ev.optJSONObject("usage") ?: ev)?.let { finalTokens = it }
                        }
                        "turn.finished" -> {
                            completed = true
                            val sec = ev.optDouble("seconds", Double.NaN)
                            if (!sec.isNaN() && sec > 0) finalSeconds = sec
                            TurnTokens.from(ev.optJSONObject("usage") ?: ev.optJSONObject("tokens"))?.let {
                                finalTokens = it
                            }
                        }
                        "turn.stopped" -> {
                            completed = true
                            errorMsg = "Execução interrompida."
                        }
                        "turn.failed" -> {
                            completed = false
                            errorMsg = ev.optJSONObject("error")?.optString("message")?.ifBlank { null }
                                ?: ev.optString("message").ifBlank { "Não foi possível concluir a resposta." }
                        }
                    }
                }
                true
            }

            if (finished == null) {
                errorMsg = "Tempo limite atingido durante a execução."
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            errorMsg = e.message?.takeIf { it.isNotBlank() } ?: "Falha ao executar o Dot."
        } finally {
            if (!isBackground && activeRequestId == requestId) {
                activeRequestId = null
                activeTicket = null
                _isThinking.value = false
                _statusText.value = ""
            }
        }

        val elapsed = finalSeconds ?: ((System.currentTimeMillis() - startedMs) / 1000.0).coerceAtLeast(0.1)
        val ok = (completed || textBuf.isNotBlank()) && errorMsg == null
        DotTurnResult(
            ok = ok,
            text = textBuf.toString().trim(),
            thinking = thinkingBuf.toString().trim().ifBlank { null },
            seconds = elapsed,
            tokens = finalTokens,
            error = errorMsg,
        )
    }
}
