package com.androidworkspace.runtime

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant

/** Reads only bounded, local credential records. Never return the credentials to UI or logs. */
internal class PluginCredentials(private val home: File, private val now: Long = System.currentTimeMillis()) {
    private val mcpStores by lazy {
        listOf("mcp_oauth_tokens", "mcp-oauth-tokens", "mcp-oauth-tokens-v2", "oauth-tokens-v2")
            .mapNotNull { readJson(File(home, ".gemini/antigravity/$it.json")) }
    }

    /** A non-persistent stamp lets one auth session notice changes to its own record only. */
    fun stamp(pluginId: String): String? {
        val id = pluginId.trim().lowercase()
        if (!id.matches(Regex("[a-z0-9_.-]+")) || id == "." || id == "..") return null
        val credential = if (id == "github") {
            githubCredential()
        } else {
            val entry = MarketplacePluginCatalog.findById(id)
            val aliases = entry?.serverAliases ?: setOf(id)
            val local = if (entry?.authMode != PluginAuthMode.AGY_MCP_OAUTH) workspaceCredential(id) else null
            local ?: mcpStores.firstNotNullOfOrNull { credentialIn(it, aliases) }
        } ?: return null
        return MessageDigest.getInstance("SHA-256").digest(credential.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    fun changed(pluginId: String, baseline: String?): Boolean =
        stamp(pluginId)?.let { it != baseline } == true

    private fun read(file: File): String? = runCatching {
        if (!file.isFile || file.length() !in 1..1_048_576L || Files.isSymbolicLink(file.toPath()) ||
            !file.canonicalFile.toPath().startsWith(home.canonicalFile.toPath())) return null
        file.readText()
    }.getOrNull()

    private fun readJson(file: File): JSONObject? =
        read(file)?.let { text ->
            runCatching {
                val tokener = JSONTokener(text)
                (tokener.nextValue() as? JSONObject)?.takeIf { tokener.nextClean().code == 0 }
            }.getOrNull()
        }

    private fun githubCredential(): String? {
        val yaml = read(File(home, ".config/gh/hosts.yml")) ?: return null
        var github = false
        for (line in yaml.lineSequence()) {
            val text = line.trim().substringBefore(" #").trim()
            if (text.isEmpty() || text.startsWith("#")) continue
            if (!line.first().isWhitespace()) github = text.equals("github.com:", ignoreCase = true)
            if (github && text.startsWith("oauth_token:", ignoreCase = true)) {
                text.substringAfter(':').trim().trim('"', '\'').takeIf(::populated)?.let { return it }
            }
        }
        return null
    }

    private fun workspaceCredential(id: String): String? {
        val data = File(home, ".gemini/antigravity/plugin_data/$id")
        val official = File(data, "token.json")
        for (dir in listOf(data, File(home, ".config/$id"))) {
            if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) continue
            dir.walkTopDown().maxDepth(3).onEnter { !Files.isSymbolicLink(it.toPath()) && it.name != "bin" }
                .filter { file -> file.isFile && listOf("token", "cred", "oauth").any { file.name.contains(it, true) } }
                .forEach { file ->
                    val json = readJson(file) ?: return@forEach
                    // Build 1015343799 requires the token envelope here. A flat access_token
                    // in this file is reported as "Not logged in" by all six Workspace CLIs.
                    if (file == official && PluginAuthPtyManager.isWorkspaceCliPlugin(id)) {
                        if (invalid(json)) return@forEach
                        credentialIn(json.optJSONObject("token"), null)?.let { return it }
                    } else {
                        credentialIn(json, null)?.let { return it }
                    }
                }
        }
        return null
    }

    private fun populated(value: String): Boolean =
        value.isNotBlank() && !value.equals("null", true) && value != "{}" && value != "[]"

    private fun invalid(node: JSONObject) =
        node.optBoolean("revoked") || node.optBoolean("invalid") ||
            node.optString("error") in setOf("invalid_grant", "invalid_token", "revoked")

    /** While [aliases] is non-null we are looking for a server, not just any neighboring token. */
    private fun credentialIn(node: Any?, aliases: Set<String>?, depth: Int = 0): String? {
        if (depth > 8) return null
        if (node is JSONArray) {
            for (i in 0 until node.length()) credentialIn(node.opt(i), aliases, depth + 1)?.let { return it }
        }
        if (node !is JSONObject) return null
        val scoped = aliases == null || listOf("server", "serverName", "server_name", "plugin").any {
            matchesServer(node.optString(it), aliases)
        }
        if (scoped) {
            if (invalid(node)) return null
            fun token(key: String) = (node.opt(key) as? String)?.trim()?.takeIf(::populated)
            // A refresh token remains useful when the short-lived access token expires.
            val refresh = token("refresh_token") ?: token("refreshToken")
            val access = token("access_token") ?: token("accessToken") ?: token("token")
            if (refresh != null || (access != null && !expired(node))) return node.toString()
        }
        val keys = node.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val child = node.opt(key)
            val match = scoped || matchesServer(key, aliases)
            if (child is JSONObject || child is JSONArray) {
                credentialIn(child, if (match) null else aliases, depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun expired(node: JSONObject): Boolean {
        val key = listOf("expires_at", "expiresAt", "expiry", "expiration", "expiry_date")
            .firstOrNull { node.has(it) && !node.isNull(it) } ?: return false
        val raw = node.optString(key).trim()
        val millis = raw.toLongOrNull()?.let { if (it in 0..9_999_999_999L) it * 1000 else it }
            ?: runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull() ?: return true
        return millis <= now
    }

    private fun matchesServer(value: String, aliases: Set<String>): Boolean {
        val key = value.trim().lowercase()
        return aliases.any { name ->
            key == name || key.startsWith("${name}_") || key.startsWith("$name:") ||
                key.endsWith("_$name") || key.contains("mcp.$name.")
        }
    }
}
