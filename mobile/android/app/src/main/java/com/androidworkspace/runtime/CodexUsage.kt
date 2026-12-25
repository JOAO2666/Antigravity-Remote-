package com.androidworkspace.runtime

import android.content.Context
import com.androidworkspace.ui.i18n.AppLocalization
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Writer
import java.time.Instant
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Read account data through the signed-in CLI. No prompt, API key forwarding or transcript scan. */
internal object CodexUsage {
    fun read(context: Context, timeoutMs: Int): JSONObject {
        val pt = AppLocalization.isPortuguese(context)
        fun unavailable(en: String, br: String) = JSONObject()
            .put("limits", JSONArray()).put("error", if (pt) br else en)
        val auth = CodexAuthManager(context)
        if (!auth.hasCredentials()) return unavailable(
            "Sign in to Codex with ChatGPT to see your limits.",
            "Entre no Codex com o ChatGPT para consultar os limites.")
        if (auth.readApiKey() != null) return unavailable(
            "API billing is separate from your ChatGPT plan.",
            "A chave de API tem cobrança separada do plano ChatGPT. Entre com o ChatGPT para consultar a cota.")
        val windows = runCatching { query(context, timeoutMs)?.let { parse(it, pt) } }.getOrNull()
        if (windows == null || windows.length() == 0) return unavailable(
            "Codex did not return usage limits. Check your ChatGPT sign-in and try again.",
            "O Codex não informou os limites. Confira o login do ChatGPT e tente novamente.")
        return JSONObject().put("limits", windows).put("fetched", Instant.now().toString())
    }

    private fun query(context: Context, timeoutMs: Int): JSONObject? {
        val cli = CodexInstallManager.getInstance(context)
        if (!cli.isInstalled()) return null
        val alpine = AlpineManager.getInstance(context)
        alpine.ensureRootfsConfigured()
        val args = ProotRunner.buildProotArgs(context, alpine.alpineDir,
            listOf(cli.getGuestBinaryPath(), "app-server"), workingDir = "/root")
        val builder = ProcessBuilder(args).directory(ProotRunner.getProotTmpDir(context))
        builder.environment().apply {
            EnvironmentBootstrapper(context).clearedVars.forEach { remove(it) }
            remove("LD_LIBRARY_PATH")
            putAll(ProotRunner.getProotEnvironment(context, alpine.alpineDir))
        }
        val process = builder.redirectErrorStream(true).start()
        val request = FutureTask {
            process.inputStream.bufferedReader().use { input ->
                process.outputStream.bufferedWriter().use { output -> exchange(input, output) }
            }
        }
        return try {
            thread(name = "codex-usage", isDaemon = true) { request.run() }
            request.get(timeoutMs.coerceIn(1, 12000).toLong(), TimeUnit.MILLISECONDS)
        } finally {
            process.destroy()
            if (!process.waitFor(300, TimeUnit.MILLISECONDS)) process.destroyForcibly()
            request.cancel(true)
        }
    }

    internal fun exchange(input: BufferedReader, output: Writer): JSONObject? {
        fun send(method: String, id: Int? = null, params: JSONObject = JSONObject()) {
            val msg = JSONObject().put("method", method).put("params", params)
            if (id != null) msg.put("id", id)
            output.write(msg.toString() + "\n")
            output.flush()
        }
        fun response(id: Int): JSONObject? {
            repeat(64) {
                val line = input.readLine() ?: return null
                val msg = runCatching { JSONObject(line) }.getOrNull() ?: return@repeat
                if (msg.optInt("id", -1) == id) return msg.optJSONObject("result")
            }
            return null
        }
        send("initialize", 1, JSONObject().put("clientInfo", JSONObject()
            .put("name", "agy").put("title", "AGY").put("version", moe.n4tsu.agyremote.BuildConfig.VERSION_NAME)))
        response(1) ?: return null
        send("initialized")
        send("account/rateLimits/read", 2)
        return response(2)
    }

    internal fun parse(result: JSONObject, pt: Boolean): JSONArray {
        val windows = JSONArray()
        val snapshot = result.optJSONObject("rateLimitsByLimitId")?.optJSONObject("codex")
            ?: result.optJSONObject("rateLimits") ?: return windows
        for (key in listOf("primary", "secondary")) {
            val data = snapshot.optJSONObject(key) ?: continue
            val used = data.optDouble("usedPercent", Double.NaN)
            if (!used.isFinite() || used < 0) continue
            val minutes = data.optInt("windowDurationMins", 0)
            val label = when {
                minutes == 10080 -> if (pt) "Semanal" else "Weekly"
                minutes == 300 -> if (pt) "5 horas" else "5 hours"
                minutes <= 0 -> if (key == "primary") (if (pt) "Principal" else "Primary")
                    else (if (pt) "Secundário" else "Secondary")
                minutes % 60 == 0 -> "${minutes / 60} h"
                else -> "$minutes min"
            }
            val reset = data.optLong("resetsAt", 0).takeIf { it in 1L..253402300799L }
            windows.put(JSONObject().put("id", "codex-$key-$minutes").put("group", "ChatGPT · Codex")
                .put("label", label).put("window", when (minutes) { 300 -> "five_hours"; 10080 -> "week"; else -> "other" })
                .put("remaining", (100.0 - used).coerceIn(0.0, 100.0))
                .put("resets", reset?.let { Instant.ofEpochSecond(it).toString() }))
        }
        return windows
    }
}
