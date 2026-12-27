package com.androidworkspace.runtime

import android.content.Context
import com.androidworkspace.service.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.util.Base64
import java.util.Locale

data class AccountProfile(
    val displayName: String? = null,
    val email: String? = null,
    val avatarUrl: String? = null
)

internal data class OAuthTokenCandidate(
    val tag: String,
    val file: File?,
    val accessToken: String?,
    val refreshToken: String?,
    val clientId: String?,
    val clientSecret: String?,
)

/**
 * Resolves the signed-in Google / Antigravity account display name and photo from local
 * OAuth/account files (JWT id_token payload, keyring user-scope files, or JSON profile fields),
 * with OAuth refresh-token exchange and HTTPS lookups across Google UserInfo, OpenID Connect,
 * People API, Drive About, TokenInfo, and Workspace CLI refresh when needed.
 *
 * Security: never logs, prints, or persists raw access/refresh/ID tokens.
 */
object AccountProfileResolver {

    private const val MAX_FILE_BYTES = 256 * 1024L
    private const val MAX_AVATAR_BYTES = 2 * 1024 * 1024
    private const val USERINFO_V3_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    private const val USERINFO_V2_URL = "https://www.googleapis.com/oauth2/v2/userinfo"
    private const val OIDC_USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo"
    private const val PEOPLE_ME_URL = "https://people.googleapis.com/v1/people/me?personFields=names,emailAddresses,photos"
    private const val DRIVE_ABOUT_URL = "https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress,photoLink)"
    private const val OAUTH_TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo?access_token="
    private const val GITHUB_USER_URL = "https://api.github.com/user"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000

    private val JWT_PATTERN = Regex("""eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]*""")
    private val ACCESS_TOKEN_PATTERN = Regex("""ya29\.[A-Za-z0-9._-]+""")
    private val REFRESH_TOKEN_PATTERN = Regex("""1//[A-Za-z0-9._-]+""")
    private val ALPHA_WORD_PATTERN = Regex("""^\p{L}{2,}$""")
    private val BASE64_BLOB_PATTERN = Regex("""^[A-Za-z0-9+/=_-]{20,}$""")
    private val HEX_BLOB_PATTERN = Regex("""^[0-9a-fA-F]{32,}$""")

    private val WORKSPACE_PLUGINS = listOf("gdrive", "gdocs", "gmail", "gcalendar", "gsheets", "gslides")

    private val CANDIDATE_RELATIVE_PATHS = listOf(
        ".gemini/antigravity-cli/antigravity-oauth-token",
        ".gemini/antigravity-cli/credential-user-scope",
        ".gemini/antigravity-cli/account.json",
        ".gemini/antigravity-cli/user.json",
        ".gemini/antigravity-cli/profile.json",
        ".gemini/antigravity/credential-user-scope",
        ".gemini/antigravity/antigravity-oauth-token",
        ".gemini/antigravity/oauth_creds.json",
        ".gemini/antigravity/mcp_oauth_tokens.json",
        ".gemini/antigravity/mcp-oauth-tokens.json",
        ".gemini/antigravity/mcp-oauth-tokens-v2.json",
        ".gemini/antigravity/oauth-tokens-v2.json",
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

    private val CANDIDATE_WALK_DIRS = listOf(
        ".gemini",
        ".config/antigravity",
        ".config/agy",
        ".cache/antigravity",
        ".local/share/antigravity",
        ".local/share/agy",
        ".local/share/keyrings",
        ".config/gdrive",
        ".config/gdocs",
        ".config/gmail",
        ".config/gcalendar",
        ".config/gsheets",
        ".config/gslides"
    )

    private val EXCLUDED_DIR_NAMES = setOf(
        "brain", "logs", "bin", "tmp", "node_modules", "workspaces", "workspace",
        "plugins", "plugin", "plugin_data", "marketplaces", "marketplace",
        "extensions", "skills", "mcp", "agents", "hooks", "commands",
        "prompts", "themes", "history", "sessions", "conversations", "cache", "backups"
    )

    private val MACHINE_SLUG_KEYWORDS = listOf(
        "antigravity", "plugins-official", "plugin-official", "-official", "marketplace",
        "plugin_data", "mcp-server", "gemini-cli", "opencode", "android-workspace",
        "agy-remote", "agyremote", "default-plugin", "claude-code", "codex-cli",
        "google-cloud-sdk", "plugins"
    )
    private val HYPHENATED_SLUG_PATTERN = Regex("""^[a-z0-9]+(?:[-_][a-z0-9]+){2,}$""")
    private val ALLOWED_PROFILE_FILE_NAMES = setOf(
        "credential-user-scope",
        "antigravity-oauth-token",
        "oauth_creds.json",
        "google_accounts.json",
        "account.json",
        "user.json",
        "profile.json",
        "auth.json",
        "token.json",
    )

    internal fun hasValidCachedAvatar(path: String?): Boolean =
        !path.isNullOrBlank() && File(path).let { it.isFile && it.length() > 32L }

    /**
     * Rejects plugin/marketplace/system slugs (such as `antigravity-plugins-official`)
     * so they are never persisted or displayed as the user's account name.
     */
    fun isValidAccountDisplayName(raw: String?): Boolean {
        val v = raw?.trim()?.replace(Regex("""\s+"""), " ") ?: return false
        if (v.length < 2 || v.length > 80) return false
        if (v.contains('@') || v.contains("http://", ignoreCase = true) || v.contains("https://", ignoreCase = true)) {
            return false
        }
        val lower = v.lowercase(Locale.ROOT)
        if (MACHINE_SLUG_KEYWORDS.any { lower.contains(it) }) return false
        if (!v.contains(' ') && HYPHENATED_SLUG_PATTERN.matches(v)) return false
        if (lower.endsWith(".json") || lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".toml")) {
            return false
        }
        if (v.contains('/') || v.contains('\\')) return false
        return true
    }

    suspend fun resolve(context: Context, allowNetwork: Boolean = true): AccountProfile? =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val appSettings = AppSettings.getInstance(appCtx)
            val homeDir = File(appCtx.filesDir, "home")
            val extraDirs = listOf(File(appCtx.filesDir, "alpine/root"), appCtx.filesDir)
            val roots = uniqueRoots(homeDir, extraDirs)

            // Auto-heal any poisoned plugin/marketplace slug persisted by an earlier build.
            val currentStoredName = appSettings.userDisplayName.value
            if (!currentStoredName.isNullOrBlank() && !isValidAccountDisplayName(currentStoredName)) {
                appSettings.setManualUserDisplayName(null)
            }

            val avatarMissing = !hasValidCachedAvatar(appSettings.userAvatarPath.value)
            if (avatarMissing && !appSettings.userAvatarPath.value.isNullOrBlank()) {
                appSettings.setUserAvatarPath(null)
            }

            val healedStoredName = appSettings.userDisplayName.value?.takeIf { isValidAccountDisplayName(it) }
            if (appSettings.isUserDisplayNameManual.value && !healedStoredName.isNullOrBlank()) {
                if (allowNetwork && avatarMissing) {
                    val fileAvatar = resolveFromFiles(homeDir, extraDirs)?.avatarUrl
                    val avatarUrl = fileAvatar ?: lookupRemoteProfile(appCtx, homeDir, extraDirs, roots)?.avatarUrl
                    if (!avatarUrl.isNullOrBlank()) {
                        downloadAndCacheAvatar(appCtx, avatarUrl)?.let { appSettings.setUserAvatarPath(it) }
                    }
                    return@withContext AccountProfile(healedStoredName, appSettings.userAccountEmail.value, avatarUrl)
                }
                return@withContext AccountProfile(healedStoredName, appSettings.userAccountEmail.value)
            }

            val fromFiles = resolveFromFiles(homeDir, extraDirs)
            val fileDisplayName = fromFiles?.displayName?.trim()?.takeIf { isValidAccountDisplayName(it) }
            val fileEmail = fromFiles?.email?.trim()?.ifBlank { null }
            var resolvedAvatarUrl = fromFiles?.avatarUrl?.trim()?.ifBlank { null }

            if (!fileDisplayName.isNullOrBlank()) {
                appSettings.setUserAccountProfile(fileDisplayName, fileEmail ?: appSettings.userAccountEmail.value)
                if (allowNetwork && avatarMissing) {
                    val url = resolvedAvatarUrl ?: lookupRemoteProfile(appCtx, homeDir, extraDirs, roots)?.avatarUrl
                    if (!url.isNullOrBlank()) {
                        downloadAndCacheAvatar(appCtx, url)?.let { appSettings.setUserAvatarPath(it) }
                    }
                }
                return@withContext AccountProfile(fileDisplayName, fileEmail, resolvedAvatarUrl)
            }

            var resolvedName: String? = null
            var resolvedEmail: String? = fileEmail

            if (allowNetwork) {
                val remote = lookupRemoteProfile(appCtx, homeDir, extraDirs, roots)
                if (remote != null) {
                    val remoteName = remote.displayName?.takeIf { isValidAccountDisplayName(it) }
                    if (resolvedName.isNullOrBlank()) resolvedName = remoteName
                    if (resolvedEmail.isNullOrBlank()) resolvedEmail = remote.email
                    if (resolvedAvatarUrl.isNullOrBlank()) resolvedAvatarUrl = remote.avatarUrl
                }
            }

            if (resolvedName.isNullOrBlank()) {
                resolvedName = findGitConfigName(roots)?.takeIf { isValidAccountDisplayName(it) }
            }

            if (allowNetwork && avatarMissing && !resolvedAvatarUrl.isNullOrBlank()) {
                downloadAndCacheAvatar(appCtx, resolvedAvatarUrl)?.let { appSettings.setUserAvatarPath(it) }
            }

            if (!resolvedName.isNullOrBlank()) {
                appSettings.setUserAccountProfile(resolvedName, resolvedEmail ?: appSettings.userAccountEmail.value)
                return@withContext AccountProfile(resolvedName, resolvedEmail, resolvedAvatarUrl)
            }

            val derived = resolvedEmail?.let(::deriveNameFromEmail)?.takeIf { isValidAccountDisplayName(it) }
            if (!derived.isNullOrBlank() || !resolvedEmail.isNullOrBlank()) {
                val cachedName = derived ?: appSettings.userDisplayName.value?.takeIf { isValidAccountDisplayName(it) }
                appSettings.setUserAccountProfile(cachedName, resolvedEmail)
                return@withContext AccountProfile(cachedName, resolvedEmail, resolvedAvatarUrl)
            }

            null
        }

    private suspend fun lookupRemoteProfile(
        appCtx: Context,
        homeDir: File,
        extraDirs: List<File>,
        roots: List<File>,
    ): AccountProfile? {
        var resolvedName: String? = null
        var resolvedEmail: String? = null
        var resolvedAvatarUrl: String? = null

        fun merge(p: AccountProfile?) {
            if (p == null) return
            val n = p.displayName?.trim()?.ifBlank { null }
            val e = p.email?.trim()?.ifBlank { null }
            val a = p.avatarUrl?.trim()?.ifBlank { null }
            if (resolvedName.isNullOrBlank() && !n.isNullOrBlank()) resolvedName = n
            if (resolvedEmail.isNullOrBlank() && !e.isNullOrBlank()) resolvedEmail = e
            if (resolvedAvatarUrl.isNullOrBlank() && !a.isNullOrBlank()) resolvedAvatarUrl = a
        }

        val candidates = findTokenCandidates(homeDir, extraDirs)
        val triedAccessTokens = HashSet<String>()

        fun queryWithGoogleToken(token: String): Boolean {
            if (token.isBlank() || !triedAccessTokens.add(token)) return false
            val beforeName = resolvedName
            val beforeAvatar = resolvedAvatarUrl
            merge(fetchGoogleUserInfo(token))
            if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
                merge(fetchPeopleMeProfile(token))
            }
            if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
                merge(fetchDriveAboutProfile(token))
            }
            if (resolvedEmail.isNullOrBlank()) {
                fetchTokenInfoEmail(token)?.let { resolvedEmail = it }
            }
            return resolvedName != beforeName || resolvedAvatarUrl != beforeAvatar
        }

        for (cand in candidates) {
            var hit = false
            if (!cand.accessToken.isNullOrBlank()) {
                hit = queryWithGoogleToken(cand.accessToken)
            }
            if ((!hit || resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) &&
                !cand.refreshToken.isNullOrBlank() &&
                !cand.clientId.isNullOrBlank()
            ) {
                val (freshToken, refreshedProfile) = refreshGoogleAccessToken(
                    refreshToken = cand.refreshToken,
                    clientId = cand.clientId,
                    clientSecret = cand.clientSecret,
                )
                merge(refreshedProfile)
                if (!freshToken.isNullOrBlank()) {
                    queryWithGoogleToken(freshToken)
                }
            }
            if (!resolvedName.isNullOrBlank() && !resolvedAvatarUrl.isNullOrBlank()) break
        }

        // If a Google Workspace CLI (like gdrive) is installed & has a refresh_token whose client_id
        // is compiled into the static Go binary, run `gdrive readonly quota --json` once via PRoot
        // so it refreshes token.json and returns user displayName/emailAddress/photoLink!
        if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
            merge(probeWorkspaceCliProfile(appCtx, homeDir))
            if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
                for (cand in findTokenCandidates(homeDir, extraDirs)) {
                    if (!cand.accessToken.isNullOrBlank()) {
                        queryWithGoogleToken(cand.accessToken)
                    }
                    if (!resolvedName.isNullOrBlank() && !resolvedAvatarUrl.isNullOrBlank()) break
                }
            }
        }

        if (resolvedName.isNullOrBlank() || resolvedAvatarUrl.isNullOrBlank()) {
            val ghToken = findGithubToken(roots)
            if (!ghToken.isNullOrBlank()) {
                merge(fetchGithubProfile(ghToken))
            }
        }

        return if (resolvedName != null || resolvedEmail != null || resolvedAvatarUrl != null) {
            AccountProfile(resolvedName, resolvedEmail, resolvedAvatarUrl)
        } else null
    }

    private suspend fun probeWorkspaceCliProfile(appCtx: Context, homeDir: File): AccountProfile? {
        return runCatching {
            val alpine = AlpineManager(appCtx)
            if (!alpine.isInstalled()) return null
            val gdriveToken = File(homeDir, ".gemini/antigravity/plugin_data/gdrive/token.json")
            val gdriveBinCandidates = listOf(
                File(homeDir, ".gemini/antigravity/plugin_data/gdrive/bin/gdrive-1015343799"),
                File(homeDir, ".local/bin/gdrive"),
            )
            val bin = gdriveBinCandidates.firstOrNull { it.exists() }
            if (gdriveToken.isFile && bin != null) {
                val escapedHome = homeDir.absolutePath.replace("'", "'\\''")
                val escapedBin = bin.absolutePath.replace("'", "'\\''")
                val res = ProotRunner.execute(
                    context = appCtx,
                    alpineDir = alpine.alpineDir,
                    command = listOf("/bin/sh", "-c", "HOME='$escapedHome' '$escapedBin' readonly quota --json"),
                    workingDir = homeDir.absolutePath,
                    timeoutMs = 7_000L,
                )
                if (res.exitCode == 0 && res.stdout.isNotBlank()) {
                    val jsonIdx = res.stdout.indexOf('{')
                    if (jsonIdx >= 0) {
                        val slice = res.stdout.substring(jsonIdx)
                        extractDriveAboutProfile(slice)?.let { return it }
                        extractFromJsonText(slice)?.let { return it }
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun uniqueRoots(homeDir: File, extraDirs: List<File>): List<File> =
        (listOf(homeDir) + extraDirs).distinctBy {
            runCatching { it.canonicalPath }.getOrDefault(it.absolutePath)
        }

    private fun collectCandidateFiles(roots: List<File>): List<File> {
        val seenPaths = LinkedHashSet<String>()
        val priorityFiles = ArrayList<File>()
        val walkedFiles = ArrayList<File>()

        fun register(f: File, target: MutableList<File>) {
            if (!f.exists() || !f.isFile) return
            if (runCatching { Files.isSymbolicLink(f.toPath()) }.getOrDefault(false)) return
            val len = f.length()
            if (len <= 0L || len > MAX_FILE_BYTES) return
            val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
            if (seenPaths.add(canon)) target.add(f)
        }

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            for (rel in CANDIDATE_RELATIVE_PATHS) {
                register(File(root, rel), priorityFiles)
            }
            for (relDir in CANDIDATE_WALK_DIRS) {
                val dir = File(root, relDir)
                if (!dir.exists() || !dir.isDirectory) continue
                if (runCatching { Files.isSymbolicLink(dir.toPath()) }.getOrDefault(false)) continue
                dir.walkTopDown()
                    .maxDepth(5)
                    .onEnter { sub ->
                        sub.name !in EXCLUDED_DIR_NAMES &&
                            !runCatching { Files.isSymbolicLink(sub.toPath()) }.getOrDefault(false)
                    }
                    .forEach { f ->
                        if (!f.isFile) return@forEach
                        val n = f.name
                        val isMatch = n == "credential-user-scope" ||
                            n == "antigravity-oauth-token" ||
                            n == "token" ||
                            n == "credentials" ||
                            n == "oauth_token" ||
                            n.endsWith(".token", ignoreCase = true) ||
                            n.endsWith(".json", ignoreCase = true)
                        if (isMatch) register(f, walkedFiles)
                    }
            }
        }
        walkedFiles.sortByDescending { runCatching { it.lastModified() }.getOrDefault(0L) }
        return priorityFiles + walkedFiles
    }

    internal fun unwrapCredentialTexts(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val results = LinkedHashSet<String>()
        results.add(trimmed)

        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length > 2) {
            runCatching { JSONTokener(trimmed).nextValue() as? String }
                .getOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { results.add(it) }
        }

        val compact = trimmed.replace("\n", "").replace("\r", "").trim('"', '\'')
        if (BASE64_BLOB_PATTERN.matches(compact) && !compact.contains('.')) {
            val decoded = runCatching { Base64.getDecoder().decode(compact) }.getOrNull()
                ?: runCatching { Base64.getUrlDecoder().decode(padBase64Url(compact)) }.getOrNull()
            decoded?.let { bytes ->
                val str = runCatching { String(bytes, Charsets.UTF_8).trim() }.getOrNull()
                if (!str.isNullOrBlank() && (str.contains('{') || str.contains("ya29.") || str.contains("eyJ"))) {
                    results.add(str)
                }
            }
        }

        if (compact.length % 2 == 0 && HEX_BLOB_PATTERN.matches(compact)) {
            runCatching {
                val bytes = ByteArray(compact.length / 2) { i ->
                    compact.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
                String(bytes, Charsets.UTF_8).trim()
            }.getOrNull()?.takeIf { it.contains('{') || it.contains("ya29.") || it.contains("eyJ") }?.let {
                results.add(it)
            }
        }

        return results.toList()
    }

    internal fun resolveFromFiles(homeDir: File, extraDirs: List<File> = emptyList()): AccountProfile? {
        val roots = uniqueRoots(homeDir, extraDirs)
        var bestName: String? = null
        var bestEmail: String? = null
        var bestAvatarUrl: String? = null

        for (file in collectCandidateFiles(roots)) {
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) continue
            val allowNameFromFile = file.name.lowercase(Locale.ROOT) in ALLOWED_PROFILE_FILE_NAMES ||
                file.name.endsWith(".token", ignoreCase = true) ||
                raw.contains("id_token", ignoreCase = true) ||
                raw.contains("idToken", ignoreCase = true) ||
                JWT_PATTERN.containsMatchIn(raw)
            for (text in unwrapCredentialTexts(raw)) {
                val extracted = extractFromJsonText(text) ?: continue
                if (allowNameFromFile && bestName.isNullOrBlank() && !extracted.displayName.isNullOrBlank()) {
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
        val variants = unwrapCredentialTexts(raw)
        if (variants.isEmpty()) return null

        var displayName: String? = null
        var email: String? = null
        var avatarUrl: String? = null

        for (trimmed in variants) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null) {
                val fromObj = extractFromJsonObject(obj, depth = 0)
                if (displayName.isNullOrBlank()) displayName = fromObj?.displayName
                if (email.isNullOrBlank()) email = fromObj?.email
                if (avatarUrl.isNullOrBlank()) avatarUrl = fromObj?.avatarUrl
            }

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
            if (!displayName.isNullOrBlank() && !email.isNullOrBlank() && !avatarUrl.isNullOrBlank()) break
        }

        return if (!displayName.isNullOrBlank() || !email.isNullOrBlank() || !avatarUrl.isNullOrBlank()) {
            AccountProfile(displayName?.trim(), email?.trim(), avatarUrl?.trim())
        } else {
            null
        }
    }

    private fun extractFromJsonObject(obj: JSONObject, depth: Int): AccountProfile? {
        if (depth > 4) return null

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

        var email = cleanEmail(
            firstNonBlank(
                obj.optStringOrNull("email"),
                obj.optStringOrNull("emailAddress"),
                obj.optStringOrNull("user_email"),
                obj.optStringOrNull("account"),
            )
        )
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
        for (trimmed in unwrapCredentialTexts(raw)) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null) {
                findAccessTokenInObject(obj, 0)?.let { return it }
            }
            ACCESS_TOKEN_PATTERN.find(trimmed)?.value?.let { return it }
        }
        return null
    }

    private fun findAccessTokenInObject(obj: JSONObject, depth: Int): String? {
        if (depth > 4) return null
        val direct = firstNonBlank(
            obj.optStringOrNull("access_token"),
            obj.optStringOrNull("accessToken"),
            obj.optStringOrNull("token"),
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

    internal fun extractTokenCandidateFromText(raw: String, tag: String = "agy", file: File? = null): OAuthTokenCandidate? {
        var accessToken: String? = null
        var refreshToken: String? = null
        var clientId: String? = null
        var clientSecret: String? = null

        fun scanObj(obj: JSONObject, depth: Int) {
            if (depth > 5) return
            if (accessToken == null) {
                firstNonBlank(obj.optStringOrNull("access_token"), obj.optStringOrNull("accessToken"), obj.optStringOrNull("token"))
                    ?.takeIf { it.startsWith("ya29.") }
                    ?.let { accessToken = it }
            }
            if (refreshToken == null) {
                firstNonBlank(obj.optStringOrNull("refresh_token"), obj.optStringOrNull("refreshToken"))
                    ?.takeIf { it.length >= 12 && !it.equals("null", true) }
                    ?.let { refreshToken = it }
            }
            if (clientId == null) {
                firstNonBlank(obj.optStringOrNull("client_id"), obj.optStringOrNull("clientId"))
                    ?.takeIf { it.contains(".apps.googleusercontent.com") || it.length >= 12 }
                    ?.let { clientId = it }
            }
            if (clientSecret == null) {
                firstNonBlank(obj.optStringOrNull("client_secret"), obj.optStringOrNull("clientSecret"))
                    ?.takeIf { it.length >= 8 && !it.equals("null", true) }
                    ?.let { clientSecret = it }
            }
            val keys = obj.keys()
            while (keys.hasNext()) {
                val child = obj.optJSONObject(keys.next()) ?: continue
                scanObj(child, depth + 1)
            }
        }

        for (text in unwrapCredentialTexts(raw)) {
            runCatching { JSONObject(text) }.getOrNull()?.let { scanObj(it, 0) }
            if (accessToken == null) accessToken = ACCESS_TOKEN_PATTERN.find(text)?.value
            if (refreshToken == null) refreshToken = REFRESH_TOKEN_PATTERN.find(text)?.value
        }

        if ((clientId == null || clientSecret == null) && file?.parentFile != null) {
            for (siblingName in listOf("oauth_client.json", "client_secret.json", "credentials.json")) {
                val sib = File(file.parentFile, siblingName)
                if (sib.isFile && sib.length() in 1..MAX_FILE_BYTES) {
                    val sibObj = runCatching { JSONObject(sib.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
                    scanObj(sibObj, 0)
                }
            }
        }

        if (accessToken == null && refreshToken == null) return null
        return OAuthTokenCandidate(tag, file, accessToken, refreshToken, clientId, clientSecret)
    }

    private fun findTokenCandidates(homeDir: File, extraDirs: List<File>): List<OAuthTokenCandidate> {
        val roots = uniqueRoots(homeDir, extraDirs)
        val result = ArrayList<OAuthTokenCandidate>()
        val seenKeys = LinkedHashSet<String>()
        for (file in collectCandidateFiles(roots)) {
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) continue
            val pathLower = file.path.lowercase(Locale.ROOT)
            val tag = when {
                "gdrive" in pathLower -> "gdrive"
                WORKSPACE_PLUGINS.any { it in pathLower } -> "workspace"
                "antigravity" in pathLower || "agy" in pathLower -> "agy"
                else -> "gemini"
            }
            val cand = extractTokenCandidateFromText(raw, tag, file) ?: continue
            val dedupKey = "${cand.accessToken.orEmpty()}|${cand.refreshToken.orEmpty()}"
            if (seenKeys.add(dedupKey)) {
                result.add(cand)
            }
        }
        return result
    }

    private fun refreshGoogleAccessToken(
        refreshToken: String,
        clientId: String,
        clientSecret: String?,
    ): Pair<String?, AccountProfile?> {
        var conn: HttpURLConnection? = null
        return try {
            val form = buildString {
                append("grant_type=refresh_token")
                append("&refresh_token=").append(URLEncoder.encode(refreshToken, "UTF-8"))
                append("&client_id=").append(URLEncoder.encode(clientId, "UTF-8"))
                if (!clientSecret.isNullOrBlank()) {
                    append("&client_secret=").append(URLEncoder.encode(clientSecret, "UTF-8"))
                }
            }.toByteArray(Charsets.UTF_8)

            conn = (URL(OAUTH_TOKEN_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
                setFixedLengthStreamingMode(form.size)
            }
            conn.outputStream.use { it.write(form) }
            if (conn.responseCode !in 200..299) return null to null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val freshAccess = extractAccessToken(body)
            val idProfile = extractFromJsonText(body)
            freshAccess to idProfile
        } catch (_: Exception) {
            null to null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    internal fun extractPeopleMeProfile(raw: String): AccountProfile? {
        val obj = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return null
        var name: String? = null
        obj.optJSONArray("names")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val n = cleanName(item.optStringOrNull("displayName"))
                val isPrimary = item.optJSONObject("metadata")?.optBoolean("primary", false) == true
                if (n != null && (isPrimary || name == null)) {
                    name = n
                    if (isPrimary) break
                }
            }
        }
        var email: String? = null
        obj.optJSONArray("emailAddresses")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val e = cleanEmail(item.optStringOrNull("value"))
                val isPrimary = item.optJSONObject("metadata")?.optBoolean("primary", false) == true
                if (e != null && (isPrimary || email == null)) {
                    email = e
                    if (isPrimary) break
                }
            }
        }
        var avatar: String? = null
        obj.optJSONArray("photos")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val u = cleanAvatarUrl(item.optStringOrNull("url")) ?: continue
                val isDefaultSilhouette = item.optBoolean("default", false)
                if (!isDefaultSilhouette) {
                    avatar = u
                    break
                } else if (avatar == null) {
                    avatar = u
                }
            }
        }
        return if (name != null || email != null || avatar != null) AccountProfile(name, email, avatar) else null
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
        for (endpoint in listOf(USERINFO_V3_URL, USERINFO_V2_URL, OIDC_USERINFO_URL)) {
            fetchJsonWithBearer(endpoint, accessToken)?.let { body ->
                extractFromJsonText(body)?.let {
                    if (!it.displayName.isNullOrBlank() || !it.email.isNullOrBlank() || !it.avatarUrl.isNullOrBlank()) {
                        return it
                    }
                }
            }
        }
        return null
    }

    private fun fetchPeopleMeProfile(accessToken: String): AccountProfile? {
        val body = fetchJsonWithBearer(PEOPLE_ME_URL, accessToken) ?: return null
        return extractPeopleMeProfile(body)
    }

    private fun fetchDriveAboutProfile(accessToken: String): AccountProfile? {
        val body = fetchJsonWithBearer(DRIVE_ABOUT_URL, accessToken) ?: return null
        return extractDriveAboutProfile(body)
    }

    private fun fetchTokenInfoEmail(accessToken: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = TOKENINFO_URL + URLEncoder.encode(accessToken, "UTF-8")
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            cleanEmail(JSONObject(body).optStringOrNull("email"))
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun fetchGithubProfile(githubToken: String): AccountProfile? {
        val body = fetchJsonWithBearer(
            url = GITHUB_USER_URL,
            bearerToken = githubToken,
            accept = "application/vnd.github+json",
            userAgent = "AGY"
        ) ?: return null
        val obj = runCatching { JSONObject(body.trim()) }.getOrNull() ?: return null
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
        val trimmed = raw?.trim() ?: return null
        val v = if (trimmed.startsWith("//") && trimmed.length > 4) "https:$trimmed" else trimmed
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
        return if (isValidAccountDisplayName(v)) v else null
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
