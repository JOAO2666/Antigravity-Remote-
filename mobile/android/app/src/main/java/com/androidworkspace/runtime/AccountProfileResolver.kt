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
    val email: String? = null,
    val avatarUrl: String? = null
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
    private const val MAX_AVATAR_BYTES = 1024 * 1024
    private const val USERINFO_V3_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    private const val USERINFO_V2_URL = "https://www.googleapis.com/oauth2/v2/userinfo"
    private const val DRIVE_ABOUT_URL = "https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress,photoLink)"
    private const val GITHUB_USER_URL = "https://api.github.com/user"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000

    private val JWT_PATTERN = Regex("""eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]*""")
    private val ACCESS_TOKEN_PATTERN = Regex("""ya29\.[A-Za-z0-9._-]+""")
    private val ALPHA_WORD_PATTERN = Regex("""^\p{L}{2,}$""")

    private val WORKSPACE_PLUGINS = listOf("gdrive", "gdocs", "gmail", "gcalendar", "gsheets", "gslides")

    private val CANDIDATE_RELATIVE_PATHS = listOf(
        ".gemini/antigravity-cli/antigravity-oauth-token",
        ".gemini/antigravity-cli/account.json",
        ".gemini/antigravity-cli/user.json",
        ".gemini/antigravity-cli/profile.json",
        ".gemini/antigravity/oauth_creds.json",
        ".gemini/antigravity/account.json",
        ".gemini/antigravity/user.json",
        ".gemini/antigravity/profile.json",
        ".gemini/google_accounts.json",
        ".gemini/oauth_creds.json",
        ".gemini/settings.json",
        ".gemini/antigravity/plugin_data/gdrive/token.json",
        ".gemini/antigravity/plugin_data/gdocs/token.json",
        ".gemini/antigravity/plugin_data/gmail/token.json",
        ".gemini/antigravity/plugin_data/gcalendar/token.json",
        ".gemini/antigravity/plugin_data/gsheets/token.json",
        ".gemini/antigravity/plugin_data/gslides/token.json",
        ".codex/auth.json"
    )

    private val CANDIDATE_DIRS = listOf(
        ".config/antigravity",
        ".config/agy",
        ".gemini/antigravity"
    )

    suspend fun resolve(context: Context, allowNetwork: Boolean = true): AccountProfile? =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val appSettings = AppSettings.getInstance(appCtx)
            val homeDir = File(appCtx.filesDir, "home")
            val extraDirs = listOf(File(appCtx.filesDir, "alpine/root"))
            val roots = uniqueRoots(homeDir, extraDirs)

            if (appSettings.isUserDisplayNameManual.value && !appSettings.userDisplayName.value.isNullOrBlank()) {
                if (allowNetwork && appSettings.userAvatarPath.value.isNullOrBlank()) {
                    val fileAvatar = resolveFromFiles(homeDir, extraDirs)?.avatarUrl
                    val avatarUrl = fileAvatar ?: lookupRemoteProfile(homeDir, extraDirs, roots)?.avatarUrl
                    if (!avatarUrl.isNullOrBlank()) {
                        downloadAndCacheAvatar(appCtx, avatarUrl)?.let { appSettings.setUserAvatarPath(it) }
                    }
                    return@withContext AccountProfile(appSettings.userDisplayName.value, appSettings.userAccountEmail.value, avatarUrl)
                }
                return@withContext AccountProfile(appSettings.userDisplayName.value, appSettings.userAccountEmail.value)
            }

            val fromFiles = resolveFromFiles(homeDir, extraDirs)
            val fileDisplayName = fromFiles?.displayName?.trim()?.ifBlank { null }
            val fileEmail = fromFiles?.email?.trim()?.ifBlank { null }
            var resolvedAvatarUrl = fromFiles?.avatarUrl?.trim()?.ifBlank { null }

            if (!fileDisplayName.isNullOrBlank()) {
                appSettings.setUserAccountProfile(fileDisplayName, fileEmail ?: appSettings.userAccountEmail.value)
                if (allowNetwork && appSettings.userAvatarPath.value.isNullOrBlank()) {
                    val url = resolvedAvatarUrl ?: lookupRemoteProfile(homeDir, extraDirs, roots)?.avatarUrl
                    if (!url.isNullOrBlank()) {
                        downloadAndCacheAvatar(appCtx, url)?.let { appSettings.setUserAvatarPath(it) }
                    }
                }
                return@withContext AccountProfile(fileDisplayName, fileEmail, resolvedAvatarUrl)
            }

            var resolvedName: String? = null
            var resolvedEmail: String? = fileEmail

            if (allowNetwork) {
                val remote = lookupRemoteProfile(homeDir, extraDirs, roots)
                if (remote != null) {
                    if (resolvedName.isNullOrBlank()) resolvedName = remote.displayName
                    if (resolvedEmail.isNullOrBlank()) resolvedEmail = remote.email
                    if (resolvedAvatarUrl.isNullOrBlank()) resolvedAvatarUrl = remote.avatarUrl
                }
            }

            if (resolvedName.isNullOrBlank()) {
                resolvedName = findGitConfigName(roots)
            }

            if (allowNetwork && appSettings.userAvatarPath.value.isNullOrBlank() && !resolvedAvatarUrl.isNullOrBlank()) {
                downloadAndCacheAvatar(appCtx, resolvedAvatarUrl)?.let { appSettings.setUserAvatarPath(it) }
            }

            if (!resolvedName.isNullOrBlank()) {
                appSettings.setUserAccountProfile(resolvedName, resolvedEmail ?: appSettings.userAccountEmail.value)
                return@withContext AccountProfile(resolvedName, resolvedEmail, resolvedAvatarUrl)
            }

            val derived = resolvedEmail?.let(::deriveNameFromEmail)
            if (!derived.isNullOrBlank() || !resolvedEmail.isNullOrBlank()) {
                val cachedName = derived ?: appSettings.userDisplayName.value
                appSettings.setUserAccountProfile(cachedName, resolvedEmail)
                return@withContext AccountProfile(cachedName, resolvedEmail, resolvedAvatarUrl)
            }

            null
        }

    private fun lookupRemoteProfile(homeDir: File, extraDirs: List<File>, roots: List<File>): AccountProfile? {
        var resolvedName: String? = null
        var resolvedEmail: String? = null
        var resolvedAvatarUrl: String? = null
        val tokens = findAccessTokens(homeDir, extraDirs)
        for ((_, accessToken) in tokens) {
            val remote = fetchGoogleUserInfo(accessToken) ?: continue
            val name = remote.displayName?.trim()?.ifBlank { null }
            val email = remote.email?.trim()?.ifBlank { null }
            val avatar = remote.avatarUrl?.trim()?.ifBlank { null }
            if (resolvedEmail.isNullOrBlank() && !email.isNullOrBlank()) resolvedEmail = email
            if (resolvedAvatarUrl.isNullOrBlank() && !avatar.isNullOrBlank()) resolvedAvatarUrl = avatar
            if (resolvedName.isNullOrBlank() && !name.isNullOrBlank()) resolvedName = name
            if (!resolvedName.isNullOrBlank() && !resolvedAvatarUrl.isNullOrBlank()) break
        }
        if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
            val driveCandidates = tokens.filter { (tag, _) -> tag == "gdrive" || tag == "agy" }
            for ((_, accessToken) in driveCandidates) {
                val about = fetchDriveAboutProfile(accessToken) ?: continue
                if (resolvedName.isNullOrBlank() && !about.displayName.isNullOrBlank()) resolvedName = about.displayName
                if (resolvedEmail.isNullOrBlank() && !about.email.isNullOrBlank()) resolvedEmail = about.email
                if (resolvedAvatarUrl.isNullOrBlank() && !about.avatarUrl.isNullOrBlank()) resolvedAvatarUrl = about.avatarUrl
                if (!resolvedName.isNullOrBlank() && !resolvedAvatarUrl.isNullOrBlank()) break
            }
        }
        if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
            val ghToken = findGithubToken(roots)
            if (!ghToken.isNullOrBlank()) {
                val ghProfile = fetchGithubProfile(ghToken)
                if (resolvedName.isNullOrBlank() && !ghProfile?.displayName.isNullOrBlank()) resolvedName = ghProfile?.displayName
                if (resolvedEmail.isNullOrBlank() && !ghProfile?.email.isNullOrBlank()) resolvedEmail = ghProfile?.email
                if (resolvedAvatarUrl.isNullOrBlank() && !ghProfile?.avatarUrl.isNullOrBlank()) resolvedAvatarUrl = ghProfile?.avatarUrl
            }
        }
        return if (resolvedName != null || resolvedEmail != null || resolvedAvatarUrl != null) {
            AccountProfile(resolvedName, resolvedEmail, resolvedAvatarUrl)
        } else null
    }

    private fun uniqueRoots(homeDir: File, extraDirs: List<File>): List<File> =
        (listOf(homeDir) + extraDirs).distinctBy {
            runCatching { it.canonicalPath }.getOrDefault(it.absolutePath)
        }

    internal fun resolveFromFiles(homeDir: File, extraDirs: List<File> = emptyList()): AccountProfile? {
        val roots = (listOf(homeDir) + extraDirs).distinctBy {
            runCatching { it.canonicalPath }.getOrDefault(it.absolutePath)
        }
        var bestName: String? = null
        var bestEmail: String? = null
        var bestAvatarUrl: String? = null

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
                if (bestAvatarUrl.isNullOrBlank() && !extracted.avatarUrl.isNullOrBlank()) {
                    bestAvatarUrl = extracted.avatarUrl
                }
                if (!bestName.isNullOrBlank() && !bestEmail.isNullOrBlank() && !bestAvatarUrl.isNullOrBlank()) {
                    return AccountProfile(bestName, bestEmail, bestAvatarUrl)
                }
            }
        }

        return if (!bestName.isNullOrBlank() || !bestEmail.isNullOrBlank() || !bestAvatarUrl.isNullOrBlank()) {
            AccountProfile(bestName, bestEmail, bestAvatarUrl)
        } else {
            null
        }
    }

    internal fun extractFromJsonText(raw: String): AccountProfile? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        var displayName: String? = null
        var email: String? = null
        var avatarUrl: String? = null

        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
        if (obj != null) {
            val fromObj = extractFromJsonObject(obj, depth = 0)
            displayName = fromObj?.displayName
            email = fromObj?.email
            avatarUrl = fromObj?.avatarUrl
        }

        // Also scan any embedded JWT (e.g. id_token stored in JSON or bare token file).
        if (displayName.isNullOrBlank() || email.isNullOrBlank() || avatarUrl.isNullOrBlank()) {
            JWT_PATTERN.findAll(trimmed).forEach { match ->
                val payload = decodeJwtPayload(match.value) ?: return@forEach
                val jwtProfile = extractFromJsonObject(payload, depth = 1) ?: return@forEach
                if (displayName.isNullOrBlank() && !jwtProfile.displayName.isNullOrBlank()) {
                    displayName = jwtProfile.displayName
                }
                if (email.isNullOrBlank() && !jwtProfile.email.isNullOrBlank()) {
                    email = jwtProfile.email
                }
                if (avatarUrl.isNullOrBlank() && !jwtProfile.avatarUrl.isNullOrBlank()) {
                    avatarUrl = jwtProfile.avatarUrl
                }
            }
        }

        return if (!displayName.isNullOrBlank() || !email.isNullOrBlank() || !avatarUrl.isNullOrBlank()) {
            AccountProfile(displayName?.trim(), email?.trim(), avatarUrl?.trim())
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

        var avatarUrl = cleanAvatarUrl(
            firstNonBlank(
                obj.optStringOrNull("picture"),
                obj.optStringOrNull("photo_url"),
                obj.optStringOrNull("photoUrl"),
                obj.optStringOrNull("avatar_url"),
                obj.optStringOrNull("avatarUrl"),
                obj.optStringOrNull("photoLink")
            )
        )

        // Decode id_token field directly if present.
        val idToken = obj.optStringOrNull("id_token") ?: obj.optStringOrNull("idToken")
        if (!idToken.isNullOrBlank() && (name == null || email == null || avatarUrl == null)) {
            decodeJwtPayload(idToken)?.let { payload ->
                val jwtProfile = extractFromJsonObject(payload, depth = depth + 1)
                if (name == null) name = jwtProfile?.displayName
                if (email == null) email = jwtProfile?.email
                if (avatarUrl == null) avatarUrl = jwtProfile?.avatarUrl
            }
        }

        if (name == null || email == null || avatarUrl == null) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val child = obj.optJSONObject(key) ?: continue
                val nested = extractFromJsonObject(child, depth + 1) ?: continue
                if (name == null) name = nested.displayName
                if (email == null) email = nested.email
                if (avatarUrl == null) avatarUrl = nested.avatarUrl
                if (name != null && email != null && avatarUrl != null) break
            }
        }

        return if (name != null || email != null || avatarUrl != null) AccountProfile(name, email, avatarUrl) else null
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

    private fun findAccessTokens(homeDir: File, extraDirs: List<File>): List<Pair<String, String>> {
        val roots = uniqueRoots(homeDir, extraDirs)
        val candidates = buildList<Pair<String, String>> {
            add("agy" to ".gemini/antigravity-cli/antigravity-oauth-token")
            add("gdrive" to ".gemini/antigravity/plugin_data/gdrive/token.json")
            for (plugin in WORKSPACE_PLUGINS) {
                if (plugin != "gdrive") {
                    add("workspace" to ".gemini/antigravity/plugin_data/$plugin/token.json")
                }
            }
            add("gemini" to ".gemini/antigravity/oauth_creds.json")
            add("gemini" to ".gemini/oauth_creds.json")
        }
        val seen = LinkedHashSet<String>()
        val result = ArrayList<Pair<String, String>>()
        for (root in roots) {
            for ((tag, rel) in candidates) {
                val f = File(root, rel)
                if (!f.exists() || !f.isFile || f.length() <= 0L || f.length() > MAX_FILE_BYTES) continue
                val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                val token = extractAccessToken(text)
                if (!token.isNullOrBlank() && seen.add(token)) {
                    result.add(tag to token)
                }
            }
        }
        return result
    }

    internal fun extractDriveAboutProfile(raw: String): AccountProfile? {
        val obj = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return null
        val user = obj.optJSONObject("user") ?: return null
        val name = cleanName(
            firstNonBlank(
                user.optStringOrNull("displayName"),
                user.optStringOrNull("display_name"),
                user.optStringOrNull("name")
            )
        )
        val email = cleanEmail(
            firstNonBlank(
                user.optStringOrNull("emailAddress"),
                user.optStringOrNull("email")
            )
        )
        val avatarUrl = cleanAvatarUrl(user.optStringOrNull("photoLink"))
        return if (name != null || email != null || avatarUrl != null) AccountProfile(name, email, avatarUrl) else null
    }

    internal fun extractGitConfigName(raw: String): String? {
        var inUserSection = false
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) continue
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                val section = trimmed.substring(1, trimmed.length - 1).trim()
                inUserSection = section.equals("user", ignoreCase = true)
                continue
            }
            if (inUserSection && trimmed.contains("=")) {
                val key = trimmed.substringBefore("=").trim()
                if (key.equals("name", ignoreCase = true)) {
                    val value = trimmed.substringAfter("=").trim().trim('"', '\'')
                    return cleanName(value)
                }
            }
        }
        return null
    }

    private fun findGitConfigName(roots: List<File>): String? {
        for (root in roots) {
            val f = File(root, ".gitconfig")
            if (!f.exists() || !f.isFile || f.length() <= 0L || f.length() > MAX_FILE_BYTES) continue
            val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            extractGitConfigName(text)?.let { return it }
        }
        return null
    }

    internal fun extractGithubToken(hostsYml: String): String? {
        var inGithub = false
        for (line in hostsYml.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (!line.startsWith(" ") && !line.startsWith("\t") && trimmed.endsWith(":")) {
                inGithub = trimmed.removeSuffix(":").equals("github.com", ignoreCase = true)
                continue
            }
            if (inGithub && trimmed.startsWith("oauth_token:", ignoreCase = true)) {
                val value = trimmed.substringAfter(":").trim().trim('"', '\'')
                if (value.isNotBlank() && value.length >= 10) return value
            }
        }
        return null
    }

    private fun findGithubToken(roots: List<File>): String? {
        for (root in roots) {
            val f = File(root, ".config/gh/hosts.yml")
            if (!f.exists() || !f.isFile || f.length() <= 0L || f.length() > MAX_FILE_BYTES) continue
            val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            extractGithubToken(text)?.let { return it }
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
        fetchJsonWithBearer(USERINFO_V3_URL, accessToken)?.let { body ->
            extractFromJsonText(body)?.let { if (!it.displayName.isNullOrBlank() || !it.email.isNullOrBlank() || !it.avatarUrl.isNullOrBlank()) return it }
        }
        fetchJsonWithBearer(USERINFO_V2_URL, accessToken)?.let { body ->
            extractFromJsonText(body)?.let { if (!it.displayName.isNullOrBlank() || !it.email.isNullOrBlank() || !it.avatarUrl.isNullOrBlank()) return it }
        }
        return null
    }

    private fun fetchDriveAboutProfile(accessToken: String): AccountProfile? {
        val body = fetchJsonWithBearer(DRIVE_ABOUT_URL, accessToken) ?: return null
        return extractDriveAboutProfile(body)
    }

    private fun fetchGithubProfile(githubToken: String): AccountProfile? {
        val body = fetchJsonWithBearer(
            url = GITHUB_USER_URL,
            bearerToken = githubToken,
            accept = "application/vnd.github+json",
            userAgent = "AGY-Remote"
        ) ?: return null
        val obj = runCatching { JSONObject(body.trim()) }.getOrNull() ?: return null
        // Use real full name only — never fall back to GitHub login handle.
        val name = cleanName(obj.optStringOrNull("name"))
        val email = cleanEmail(obj.optStringOrNull("email"))
        val avatarUrl = cleanAvatarUrl(obj.optStringOrNull("avatar_url"))
        return if (name != null || email != null || avatarUrl != null) AccountProfile(name, email, avatarUrl) else null
    }

    private fun downloadAndCacheAvatar(appCtx: Context, avatarUrl: String): String? {
        val clean = cleanAvatarUrl(avatarUrl) ?: return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(clean).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > MAX_AVATAR_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            if (!isSupportedImageBytes(bytes)) return null
            val dir = File(appCtx.filesDir, "account").apply { mkdirs() }
            val target = File(dir, "avatar.img")
            val tmp = File(dir, "avatar.img.tmp")
            tmp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    internal fun isSupportedImageBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        val isWebp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        return isPng || isJpeg || isWebp
    }

    internal fun cleanAvatarUrl(raw: String?): String? {
        val v = raw?.trim() ?: return null
        if (v.length < 10 || v.length > 1024) return null
        return if (v.startsWith("https://", ignoreCase = true)) v else null
    }

    private fun fetchJsonWithBearer(
        url: String,
        bearerToken: String,
        accept: String = "application/json",
        userAgent: String? = null
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Authorization", "Bearer $bearerToken")
                setRequestProperty("Accept", accept)
                if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(8192)
                val sb = StringBuilder()
                var read: Int
                while (reader.read(buf).also { read = it } != -1 && sb.length < 32_768) {
                    sb.append(buf, 0, read)
                }
                sb.toString()
            }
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
