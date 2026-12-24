package com.androidworkspace.runtime

import org.json.JSONObject
import java.io.InputStream

/** Credentials are only used for the current login. Never persist the user's Cloud JSON in AGY. */
class GmailOAuthClient private constructor(
    private val id: String,
    private val secret: String,
    private val modify: Boolean,
) {
    internal fun loginArgs() = listOf(
        "auth", "login", "--client-id", id, "--client-secret", secret,
        "--scopes", "https://www.googleapis.com/auth/gmail." + if (modify) "modify" else "readonly"
    )

    companion object {
        internal fun read(input: InputStream, modify: Boolean): GmailOAuthClient {
            val bytes = ByteArray(65537)
            var length = 0
            while (length < bytes.size) {
                val count = input.read(bytes, length, bytes.size - length)
                if (count < 0) break
                require(count > 0)
                length += count
            }
            require(length in 1..65536)
            // Never use endpoints, redirects or scopes provided by a document.
            val installed = runCatching {
                JSONObject(String(bytes, 0, length, Charsets.UTF_8)).optJSONObject("installed")
            }.getOrNull() ?: throw IllegalArgumentException("Expected a desktop OAuth client")
            val id = installed.opt("client_id") as? String ?: error("Missing client ID")
            val secret = installed.opt("client_secret") as? String ?: error("Missing client secret")
            require(id.matches(Regex("""[0-9]+-[A-Za-z0-9_-]+\.apps\.googleusercontent\.com""")))
            require(secret.matches(Regex("""[A-Za-z0-9][A-Za-z0-9._-]{7,255}""")))
            return GmailOAuthClient(id, secret, modify)
        }
    }
}

internal fun workspaceLoginArgs(tool: String, gmailClient: GmailOAuthClient?): List<String> =
    if (tool == "gmail" && gmailClient != null) gmailClient.loginArgs() else listOf("auth", "login")
