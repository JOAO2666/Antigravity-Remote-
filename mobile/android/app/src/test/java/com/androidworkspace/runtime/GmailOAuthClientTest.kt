package com.androidworkspace.runtime

import org.junit.Assert.*
import org.junit.Test

class GmailOAuthClientTest {
    private val sample = """{"installed":{"client_id":"1234-example.apps.googleusercontent.com",
        "client_secret":"test-credential","auth_uri":"https://invalid.example"}}"""

    @Test fun customLoginIsScopedToGmailAndOnlyRequestsTheSelectedPermission() {
        for (modify in listOf(false, true)) {
            val client = GmailOAuthClient.read(sample.byteInputStream(), modify)
            val args = workspaceLoginArgs("gmail", client)
            assertEquals(listOf("auth", "login", "--client-id", "1234-example.apps.googleusercontent.com",
                "--client-secret", "test-credential", "--scopes",
                "https://www.googleapis.com/auth/gmail." + if (modify) "modify" else "readonly"), args)
            assertFalse(client.toString().contains("test-credential"))
            assertFalse(ProotRunner.redactArgsForLog(args).contains("test-credential"))
            for (tool in listOf("gdrive", "gsheets", "gdocs", "gcalendar", "gslides")) {
                assertEquals(listOf("auth", "login"), workspaceLoginArgs(tool, client))
            }
        }
        assertEquals(listOf("auth", "login"), workspaceLoginArgs("gmail", null))
    }

    @Test fun rejectsOversizedWebMalformedAndIncompleteDocuments() {
        for (doc in listOf(sample.replace("installed", "web"), sample + " ".repeat(65536),
            sample.replace("test-credential", ""), sample.replace(".com", ".com.evil"), "{", "{}")) {
            assertTrue(runCatching { GmailOAuthClient.read(doc.byteInputStream(), false) }.isFailure)
        }
    }

    @Test fun explainsRestrictedClientAndMasksFlagsBeforeDisplay() {
        for (separator in listOf("=", " ")) {
            val flag = "--client-secret" + separator
            val args = if (separator == " ") listOf(flag.trim(), "test-credential") else listOf(flag + "test-credential")
            assertFalse(ProotRunner.redactArgsForLog(args).contains("test-credential"))
            assertFalse(PluginAuthPtyManager.sanitizeForDisplay(flag + "test-credential").contains("test-credential"))
        }
        for (error in listOf("403: restricted_client", "Unregistered scope(s) in the request")) {
            assertTrue(PluginAuthPtyManager.authErrorMessage(error, true).contains("cliente OAuth"))
        }
    }

    @Test fun classifiesTypedValidationErrorsAndDetectsImmediateOAuthFailures() {
        val webErr = runCatching {
            GmailOAuthClient.read(sample.replace("installed", "web").byteInputStream(), false)
        }.exceptionOrNull() as? GmailOAuthClient.Companion.InvalidClientException
        assertEquals(GmailOAuthClient.Companion.ValidationError.WEB_CLIENT_NOT_DESKTOP, webErr?.reason)

        val secretErr = runCatching {
            GmailOAuthClient.read(sample.replace("test-credential", "").byteInputStream(), false)
        }.exceptionOrNull() as? GmailOAuthClient.Companion.InvalidClientException
        assertEquals(GmailOAuthClient.Companion.ValidationError.MISSING_CLIENT_SECRET, secretErr?.reason)

        val idErr = runCatching {
            GmailOAuthClient.read(sample.replace(".com", ".com.evil").byteInputStream(), false)
        }.exceptionOrNull() as? GmailOAuthClient.Companion.InvalidClientException
        assertEquals(GmailOAuthClient.Companion.ValidationError.INVALID_CLIENT_ID_FORMAT, idErr?.reason)

        assertNotNull(PluginAuthPtyManager.detectImmediateOAuthError("Error 403: restricted_client"))
        assertNotNull(PluginAuthPtyManager.detectImmediateOAuthError("Unregistered scope(s) in the request: gmail.readonly"))
        assertNotNull(PluginAuthPtyManager.detectImmediateOAuthError("Error 401: invalid_client"))
        assertNotNull(PluginAuthPtyManager.detectImmediateOAuthError("Error 400: redirect_uri_mismatch"))
        assertNotNull(PluginAuthPtyManager.detectImmediateOAuthError("access_denied"))
        assertNotNull(PluginAuthPtyManager.detectImmediateOAuthError("Gmail API has not been used in project"))
        assertNull(PluginAuthPtyManager.detectImmediateOAuthError("Open the following URL in your browser"))

        assertTrue(PluginAuthPtyManager.authErrorMessage("invalid_client", true).contains("inválido"))
        assertTrue(PluginAuthPtyManager.authErrorMessage("redirect_uri_mismatch", true).contains("URL de retorno"))
        assertTrue(PluginAuthPtyManager.authErrorMessage("access_denied", true).contains("Acesso negado"))
        assertTrue(PluginAuthPtyManager.authErrorMessage("accessNotConfigured", true).contains("Gmail API"))
    }
}
