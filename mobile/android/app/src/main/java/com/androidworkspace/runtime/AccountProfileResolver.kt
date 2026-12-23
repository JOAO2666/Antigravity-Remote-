package com.androidworkspace.runtime

import android.content.Context
import com.androidworkspace.service.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.Locale

data class AccountProfile(
    val displayName: String? = null,
    val email: String? = null
)

/**
 * Resolves the signed-in Google / Antigravity account display name from local
 * OAuth/account files (JWT id_token payload or JSON profile fields), with a
 * single optional HTTPS lookup to Google's OAuth2 UserInfo endpoint when only
 * an access_token is stored on disk.
 *
 * Security: never logs, prints, or persists raw access/refresh/ID tokens.
 */
object AccountProfileResolver {

    private const val MAX_FILE_BYTES = 256 * 1024L
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000

    private val JWT_PATTERN = Regex("""eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]*""")
    private val ACCESS_TOKEN_PATTERN = Regex("""ya29\.[A-Za-z0-9._-]+""")
    private val ALPHA_WORD_PATTERN = Regex("""^\p{L}{2,}$""")

    private val CANDIDATE_RELATIVE_PATHS = listOf(
        ".gemini/antigravity-cli/antigravity-oauth-token",
        ".gemini/antigravity-cli/account.json",
        ".gemini/antigravity-cli/user.json",
        ".gemini/antigravity-cli/profile.json",
        ".gemini/google_accounts.json",
        ".gemini/oauth_creds.json",
        ".gemini/settings.json",
        ".codex/auth.json"
    )

    private val CANDIDATE_DIRS = listOf(
        ".config/antigravity",
        ".config/agy"
    )

    suspend fun resolve(context: Context, allowNetwork: Boolean = true): AccountProfile? =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val appSettings = AppSettings.getInstance(appCtx)
            val homeDir = File(appCtx.filesDir, "home")
            val extraDirs = listOf(File(appCtx.filesDir, "alpine/root"))

            val fromFiles = resolveFromFiles(homeDir, extraDirs)
            val fileDisplayName = fromFiles?.displayName?.trim()?.ifBlank { null }
            val fileEmail = fromFiles?.email?.trim()?.ifBlank { null }

            if (!fileDisplayName.isNullOrBlank()) {
                appSettings.setUserAccountProfile(fileDisplayName, fileEmail ?: appSettings.userAccountEmail.value)
                return@withContext AccountProfile(fileDisplayName, fileEmail)
            }

            if (allowNetwork) {
                val accessToken = findAccessToken(homeDir, extraDirs)
                if (!accessToken.isNullOrBlank()) {
                    val remote = fetchGoogleUserInfo(accessToken)
                    if (remote != null) {
                        val name = remote.displayName?.trim()?.ifBlank { null }
                            ?: remote.email?.let(::deriveNameFromEmail)
                        val email = remote.email?.trim()?.ifBlank { null } ?: fileEmail
                        if (!name.isNullOrBlank() || !email.isNullOrBlank()) {
                            appSettings.setUserAccountProfile(name, email)
                            return@withContext AccountProfile(name, email)
                        }
                    }
                }
            }

            val derived = fileEmail?.let(::deriveNameFromEmail)
            if (!derived.isNullOrBlank() || !fileEmail.isNullOrBlank()) {
                val cachedName = derived ?: appSettings.userDisplayName.value
                appSettings.setUserAccountProfile(cachedName, fileEmail)
                return@withContext AccountProfile(cachedName, fileEmail)
            }

            null
        }

    internal fun resolveFromFiles(homeDir: File, extraDirs: List<File> = emptyList()): AccountProfile? {
        val roots = (listOf(homeDir) + extraDirs).distinctBy {
            runCatching { it.canonicalPath }.getOrDefault(it.absolutePath)
        }
        var bestName: String? = null
        var bestEmail: String? = null

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            val files = buildList {
                for (rel in CANDIDATE_RELATIVE_PATHS) {
                    add(File(root, rel))
                }
                for (relDir in CANDIDATE_DIRS) {
                    val dir = File(root, relDir)
                    if (dir.exists() && dir.isDirectory) {
                        dir.listFiles()?.forEach { f ->
                            if (f.isFile && f.name.endsWith(".json", ignoreCase = true)) {
                                add(f)
                            }
                        }
                    }
                }
            }
            for (file in files) {
                if (!file.exists() || !file.isFile || file.length() <= 0L || file.length() > MAX_FILE_BYTES) continue
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                if (text.isBlank()) continue
                val extracted = extractFromJsonText(text) ?: continue
                if (bestName.isNullOrBlank() && !extracted.displayName.isNullOrBlank()) {
                    bestName = extracted.displayName
                }
                if (bestEmail.isNullOrBlank() && !extracted.email.isNullOrBlank()) {
                    bestEmail = extracted.email
                }
                if (!bestName.isNullOrBlank() && !bestEmail.isNullOrBlank()) {
                    return AccountProfile(bestName, bestEmail)
                }
            }
        }

        return if (!bestName.isNullOrBlank() || !bestEmail.isNullOrBlank()) {
            AccountProfile(bestName, bestEmail)
        } else {
            null
        }
    }

    internal fun extractFromJsonText(raw: String): AccountProfile? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        var displayName: String? = null
        var email: String? = null

        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
        if (obj != null) {
            val fromObj = extractFromJsonObject(obj, depth = 0)
            displayName = fromObj?.displayName
            email = fromObj?.email
        }

        // Also scan any embedded JWT (e.g. id_token stored in JSON or bare token file).
        if (displayName.isNullOrBlank() || email.isNullOrBlank()) {
            JWT_PATTERN.findAll(trimmed).forEach { match ->
                val payload = decodeJwtPayload(match.value) ?: return@forEach
                val jwtProfile = extractFromJsonObject(payload, depth = 1) ?: return@forEach
                if (displayName.isNullOrBlank() && !jwtProfile.displayName.isNullOrBlank()) {
                    displayName = jwtProfile.displayName
                }
                if (email.isNullOrBlank() && !jwtProfile.email.isNullOrBlank()) {
                    email = jwtProfile.email
                }
            }
        }

        return if (!displayName.isNullOrBlank() || !email.isNullOrBlank()) {
            AccountProfile(displayName?.trim(), email?.trim())
        } else {
            null
        }
    }

    private fun extractFromJsonObject(obj: JSONObject, depth: Int): AccountProfile? {
        if (depth > 3) return null

        var name = cleanName(
            firstNonBlank(
                obj.optStringOrNull("name"),
                obj.optStringOrNull("display_name"),
                obj.optStringOrNull("displayName"),
                obj.optStringOrNull("full_name"),
                obj.optStringOrNull("fullName")
            )
        )
        if (name == null) {
            val given = cleanName(
                firstNonBlank(obj.optStringOrNull("given_name"), obj.optStringOrNull("givenName"))
            )
            val family = cleanName(
                firstNonBlank(obj.optStringOrNull("family_name"), obj.optStringOrNull("familyName"))
            )
            name = when {
                !given.isNullOrBlank() && !family.isNullOrBlank() -> "$given $family"
                !given.isNullOrBlank() -> given
                else -> null
            }
        }

        var email = cleanEmail(obj.optStringOrNull("email"))
        if (email == null) {
            val active = obj.optStringOrNull("active")
            email = cleanEmail(active)
        }

        // Decode id_token field directly if present.
        val idToken = obj.optStringOrNull("id_token") ?: obj.optStringOrNull("idToken")
        if (!idToken.isNullOrBlank() && (name == null || email == null)) {
            decodeJwtPayload(idToken)?.let { payload ->
                val jwtProfile = extractFromJsonObject(payload, depth = depth + 1)
                if (name == null) name = jwtProfile?.displayName
                if (email == null) email = jwtProfile?.email
            }
        }

        if (name == null || email == null) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val child = obj.optJSONObject(key) ?: continue
                val nested = extractFromJsonObject(child, depth + 1) ?: continue
                if (name == null) name = nested.displayName
                if (email == null) email = nested.email
                if (name != null && email != null) break
            }
        }

        return if (name != null || email != null) AccountProfile(name, email) else null
    }

    internal fun extractAccessToken(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
        if (obj != null) {
            findAccessTokenInObject(obj, 0)?.let { return it }
        }
        return ACCESS_TOKEN_PATTERN.find(trimmed)?.value
    }

    private fun findAccessTokenInObject(obj: JSONObject, depth: Int): String? {
        if (depth > 3) return null
        val direct = firstNonBlank(
            obj.optStringOrNull("access_token"),
            obj.optStringOrNull("accessToken")
        )
        if (!direct.isNullOrBlank() && direct.startsWith("ya29.")) {
            return direct
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val child = obj.optJSONObject(keys.next()) ?: continue
            findAccessTokenInObject(child, depth + 1)?.let { return it }
        }
        return null
    }

    private fun findAccessToken(homeDir: File, extraDirs: List<File>): String? {
        val roots = (listOf(homeDir) + extraDirs).distinctBy {
            runCatching { it.canonicalPath }.getOrDefault(it.absolutePath)
        }
        val relPaths = listOf(
            ".gemini/antigravity-cli/antigravity-oauth-token",
            ".gemini/oauth_creds.json"
        )
        for (root in roots) {
            for (rel in relPaths) {
                val f = File(root, rel)
                if (!f.exists() || !f.isFile || f.length() <= 0L || f.length() > MAX_FILE_BYTES) continue
                val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                val token = extractAccessToken(text)
                if (!token.isNullOrBlank()) return token
            }
        }
        return null
    }

    private fun decodeJwtPayload(jwt: String): JSONObject? {
        val parts = jwt.split('.')
        if (parts.size < 2) return null
        return runCatching {
            val decoded = Base64.getUrlDecoder().decode(padBase64Url(parts[1]))
            JSONObject(String(decoded, Charsets.UTF_8))
        }.getOrNull()
    }

    private fun padBase64Url(s: String): String = when (s.length % 4) {
        2 -> "$s=="
        3 -> "$s="
        else -> s
    }

    /**
     * Derives a friendly display name from an email ONLY when the local-part consists
     * solely of separator-delimited alphabetic words (e.g. `joao.emanuel@gmail.com`).
     * Returns null for opaque handles or digit-containing locals.
     */
    internal fun deriveNameFromEmail(email: String): String? {
        val clean = cleanEmail(email) ?: return null
        val local = clean.substringBefore('@')
        if (!local.any { it == '.' || it == '_' || it == '-' }) return null
        val parts = local.split('.', '_', '-').filter { it.isNotBlank() }
        if (parts.size < 2 || parts.size > 4) return null
        if (parts.any { !ALPHA_WORD_PATTERN.matches(it) }) return null
        return parts.joinToString(" ") { w ->
            w.lowercase(Locale.getDefault()).replaceFirstChar { ch ->
                ch.titlecase(Locale.getDefault())
            }
        }
    }

    private fun fetchGoogleUserInfo(accessToken: String): AccountProfile? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(USERINFO_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(8192)
                val sb = StringBuilder()
                var read: Int
                while (reader.read(buf).also { read = it } != -1 && sb.length < 32_768) {
                    sb.append(buf, 0, read)
                }
                sb.toString()
            }
            extractFromJsonText(body)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun cleanName(raw: String?): String? {
        val v = raw?.trim()?.replace(Regex("""\s+"""), " ") ?: return null
        if (v.length < 2 || v.length > 80) return null
        if (v.contains('@') || v.contains("http://", ignoreCase = true) || v.contains("https://", ignoreCase = true)) {
            return null
        }
        return v
    }

    private fun cleanEmail(raw: String?): String? {
        val v = raw?.trim() ?: return null
        if (v.length < 5 || v.length > 160 || !v.contains('@') || v.contains(' ')) return null
        return v
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) {
            val raw = opt(key)
            (raw as? String)?.trim()?.ifBlank { null }
        } else {
            null
        }
}
