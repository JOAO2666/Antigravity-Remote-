package com.androidworkspace.runtime

import org.json.JSONObject
import java.io.InputStream

/** Credentials are only used for the current login. Never persist the user's Cloud JSON in AGY. */
class GmailOAuthClient private constructor(
    private val id: String,
    private val secret: String,
    private val modify: Boolean,
) {
    internal val requestedScope: String
        get() = "https://www.googleapis.com/auth/gmail." + if (modify) "modify" else "readonly"

    internal fun loginArgs() = listOf(
        "auth", "login", "--client-id", id, "--client-secret", secret,
        "--scopes", requestedScope,
    )

    companion object {
        internal enum class ValidationError {
            EMPTY_OR_TOO_LARGE,
            INVALID_JSON,
            WEB_CLIENT_NOT_DESKTOP,
            MISSING_INSTALLED_CLIENT,
            MISSING_CLIENT_ID,
            MISSING_CLIENT_SECRET,
            INVALID_CLIENT_ID_FORMAT,
            INVALID_CLIENT_SECRET_FORMAT,
        }

        internal class InvalidClientException(val reason: ValidationError, message: String) :
            IllegalArgumentException(message)

        internal fun read(input: InputStream, modify: Boolean): GmailOAuthClient {
            val bytes = ByteArray(65537)
            var length = 0
            while (length < bytes.size) {
                val count = input.read(bytes, length, bytes.size - length)
                if (count < 0) break
                if (count == 0) {
                    throw InvalidClientException(ValidationError.EMPTY_OR_TOO_LARGE, "Empty credential stream")
                }
                length += count
            }
            if (length !in 1..65536) {
                throw InvalidClientException(ValidationError.EMPTY_OR_TOO_LARGE, "OAuth JSON size must be between 1 and 65536 bytes")
            }
            // Never use endpoints, redirects or scopes provided by a document.
            val root = runCatching {
                JSONObject(String(bytes, 0, length, Charsets.UTF_8))
            }.getOrNull() ?: throw InvalidClientException(ValidationError.INVALID_JSON, "Invalid JSON file")

            val installed = root.optJSONObject("installed")
                ?: if (root.has("web")) {
                    throw InvalidClientException(
                        ValidationError.WEB_CLIENT_NOT_DESKTOP,
                        "Expected a Desktop (installed) OAuth client, not a Web client",
                    )
                } else {
                    throw InvalidClientException(
                        ValidationError.MISSING_INSTALLED_CLIENT,
                        "Expected a desktop OAuth client",
                    )
                }
            val id = (installed.opt("client_id") as? String)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: throw InvalidClientException(ValidationError.MISSING_CLIENT_ID, "Missing client ID")
            val secret = (installed.opt("client_secret") as? String)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: throw InvalidClientException(ValidationError.MISSING_CLIENT_SECRET, "Missing client secret")
            if (!id.matches(Regex("""[0-9]+-[A-Za-z0-9_-]+\.apps\.googleusercontent\.com"""))) {
                throw InvalidClientException(ValidationError.INVALID_CLIENT_ID_FORMAT, "Invalid Google client ID format")
            }
            if (!secret.matches(Regex("""[A-Za-z0-9][A-Za-z0-9._-]{7,255}"""))) {
                throw InvalidClientException(ValidationError.INVALID_CLIENT_SECRET_FORMAT, "Invalid client secret format")
            }
            return GmailOAuthClient(id, secret, modify)
        }
    }
}

internal fun workspaceLoginArgs(tool: String, gmailClient: GmailOAuthClient?): List<String> =
    if (tool == "gmail" && gmailClient != null) gmailClient.loginArgs() else listOf("auth", "login")
