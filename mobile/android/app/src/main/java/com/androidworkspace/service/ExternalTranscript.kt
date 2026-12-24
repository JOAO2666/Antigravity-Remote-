package com.androidworkspace.service

import com.androidworkspace.model.ChatMessage
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolCall
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** The CLI owns the session. AGY only mirrors the visible turns for the local history. */
internal data class ExternalSession(val engine: EngineType, val id: String, val workspace: String) {
    companion object {
        private val safeId = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,127}")

        fun accepts(engine: EngineType, id: String): Boolean =
            safeId.matches(id) && when (engine) {
                EngineType.OPENCODE -> id.startsWith("ses_") && id.length > 4
                EngineType.CODEX -> !id.startsWith("ses_") && id != "null"
                EngineType.AGY -> false
            }

        fun from(id: String, header: JSONObject): ExternalSession? {
            if (header.optString("type") != "USER_INPUT" || header.optString("source") != "agy-local") return null
            val engine = EngineType.fromId(header.optString("engine"))
            if (!accepts(engine, id)) return null
            return ExternalSession(engine, id, header.optString("workspace"))
        }

        fun read(id: String, file: File): ExternalSession? = runCatching {
            file.bufferedReader().useLines { lines ->
                val first = lines.firstOrNull { it.isNotBlank() } ?: return@useLines null
                from(id, JSONObject(first))
            }
        }.getOrNull()
    }
}

internal data class ExternalTurn(
    val session: ExternalSession,
    val prompt: String,
    val response: String,
    val model: String,
    val usage: TokenUsage?,
    val durationSeconds: Double,
    val tools: List<ToolCall>,
) {
    /** Write the original prompt, without instructions injected for the model or CLI diagnostics. */
    private fun records(): String {
        val user = JSONObject()
            .put("type", "USER_INPUT")
            .put("source", "agy-local")
            .put("engine", session.engine.id)
            .put("workspace", session.workspace)
            .put("content", prompt)
        val agent = JSONObject()
            .put("type", "PLANNER_RESPONSE")
            .put("source", "agy-local")
            .put("model", model)
            .put("content", response)
            .put("duration_seconds", durationSeconds.takeIf { it.isFinite() && it > 0 } ?: 0.0)
        usage?.let {
            agent.put("usage", JSONObject()
                .put("input_tokens", it.inputTokens)
                .put("output_tokens", it.outputTokens)
                .put("thinking_tokens", it.thinkingTokens)
                .put("total_tokens", it.totalTokens))
        }
        if (tools.isNotEmpty()) {
            agent.put("tool_calls", JSONArray(tools.map { tool ->
                JSONObject()
                    .put("id", tool.id)
                    .put("name", tool.toolName)
                    .put("args", runCatching { JSONObject(tool.parametersJson) }.getOrNull() ?: tool.parametersJson)
                    .put("output", tool.output)
                    .put("is_error", tool.isError)
                    .put("duration_seconds", tool.durationSeconds.takeIf { it.isFinite() && it > 0 } ?: 0.0)
            }))
        }
        return "$user\n$agent\n"
    }

    companion object {
        /** Publish all complete turns in a single rename. Readers never see a half-written turn. */
        fun writeTurns(directory: File, turns: List<ExternalTurn>) {
            val session = turns.first().session
            require(turns.all { it.session == session })
            require(ExternalSession.accepts(session.engine, session.id) && directory.name == session.id)
            val logs = File(directory, ".system_generated/logs")
            val target = File(logs, "transcript_full.jsonl")
            for (part in listOf(directory, logs.parentFile!!, logs)) {
                require(!Files.isSymbolicLink(part.toPath()))
                check(part.isDirectory || part.mkdirs())
            }
            val previous = ConversationManager.resolveFullTranscriptFile(directory)
            require(!Files.isSymbolicLink(target.toPath()))
            // Codex and Antigravity both use UUIDs. Never append to an unrelated CLI transcript.
            if (previous != null) {
                require(previous == target.canonicalFile && ExternalSession.read(session.id, previous) == session)
            }
            val pending = File.createTempFile("turn-", ".tmp", logs)
            try {
                FileOutputStream(pending).use { out ->
                    previous?.let { Files.newInputStream(it.toPath(), LinkOption.NOFOLLOW_LINKS).use { input -> input.copyTo(out) } }
                    for (turn in turns) out.write(turn.records().toByteArray(Charsets.UTF_8))
                    out.fd.sync()
                }
                Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                pending.delete()
            }
        }

        fun fromMessages(
            session: ExternalSession, prompt: String, messages: List<ChatMessage>, finalResponse: String,
            model: String, usage: TokenUsage?, durationSeconds: Double,
        ): ExternalTurn {
            val response = messages.filterIsInstance<ChatMessage.Agent>()
                .map { it.content }.filter { it.isNotBlank() }.joinToString("\n\n").ifBlank { finalResponse }
            return ExternalTurn(session, prompt, response, model, usage, durationSeconds,
                messages.filterIsInstance<ChatMessage.Tool>().map { it.toolCall })
        }
    }
}
