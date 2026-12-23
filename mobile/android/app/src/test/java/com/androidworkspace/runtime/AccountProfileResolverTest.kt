package com.androidworkspace.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class AccountProfileResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildJwt(payloadJson: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = enc.encodeToString(payloadJson.toByteArray(Charsets.UTF_8))
        return "$header.$payload.sig"
    }

    @Test
    fun extractsUtf8NameAndEmailFromIdTokenJwt() {
        val jwt = buildJwt("""{"name":"João Emanuel","email":"joao.emanuel@gmail.com"}""")
        val json = """{"access_token":"ya29.fake","id_token":"$jwt"}"""
        val profile = AccountProfileResolver.extractFromJsonText(json)
        assertEquals("João Emanuel", profile?.displayName)
        assertEquals("joao.emanuel@gmail.com", profile?.email)
    }

    @Test
    fun extractsGivenAndFamilyNameFromJwtWhenNameMissing() {
        val jwt = buildJwt("""{"given_name":"João","family_name":"Emanuel","email":"j@example.com"}""")
        val profile = AccountProfileResolver.extractFromJsonText("""{"id_token":"$jwt"}""")
        assertEquals("João Emanuel", profile?.displayName)
        assertEquals("j@example.com", profile?.email)
    }

    @Test
    fun extractsDirectJsonFieldsAndGoogleAccountsActiveEmail() {
        val direct = AccountProfileResolver.extractFromJsonText("""{"user":{"display_name":"Maria Silva","email":"maria@example.com"}}""")
        assertEquals("Maria Silva", direct?.displayName)
        assertEquals("maria@example.com", direct?.email)

        val accounts = AccountProfileResolver.extractFromJsonText("""{"active":"joao.emanuel@gmail.com","old":[]}""")
        assertNull(accounts?.displayName)
        assertEquals("joao.emanuel@gmail.com", accounts?.email)
    }

    @Test
    fun derivesNameFromCleanSeparatedEmailAndSkipsOpaqueHandles() {
        assertEquals("Joao Emanuel", AccountProfileResolver.deriveNameFromEmail("joao.emanuel@gmail.com"))
        assertEquals("Ana Paula", AccountProfileResolver.deriveNameFromEmail("ana_paula@example.org"))
        assertNull(AccountProfileResolver.deriveNameFromEmail("joao2666@gmail.com"))
        assertNull(AccountProfileResolver.deriveNameFromEmail("dev@gmail.com"))
        assertNull(AccountProfileResolver.deriveNameFromEmail("not-an-email"))
    }

    @Test
    fun handlesMalformedAndEmptyInputsSafely() {
        assertNull(AccountProfileResolver.extractFromJsonText(""))
        assertNull(AccountProfileResolver.extractFromJsonText("   "))
        assertNull(AccountProfileResolver.extractFromJsonText("{broken json"))
        assertNull(AccountProfileResolver.extractFromJsonText("eyJbad.eyJbad.sig"))
        assertNull(AccountProfileResolver.extractAccessToken("no token here"))
        assertEquals(
            "ya29.test_access_token",
            AccountProfileResolver.extractAccessToken("""{"access_token":"ya29.test_access_token"}""")
        )
    }

    @Test
    fun resolvesProfileAcrossCandidateCredentialFiles() {
        val home = tempFolder.newFolder("home")
        val cliDir = File(home, ".gemini/antigravity-cli").apply { mkdirs() }
        val jwt = buildJwt("""{"name":"João Emanuel","email":"joao.emanuel@gmail.com"}""")
        File(cliDir, "antigravity-oauth-token").writeText("""{"id_token":"$jwt"}""")

        val resolved = AccountProfileResolver.resolveFromFiles(home)
        assertEquals("João Emanuel", resolved?.displayName)
        assertEquals("joao.emanuel@gmail.com", resolved?.email)
    }

    @Test
    fun extractsDriveAboutProfileAndGitConfigAndGithubToken() {
        val aboutJson = """{"user":{"displayName":"João Emanuel","emailAddress":"joao.emanuel@gmail.com"}}"""
        val about = AccountProfileResolver.extractDriveAboutProfile(aboutJson)
        assertEquals("João Emanuel", about?.displayName)
        assertEquals("joao.emanuel@gmail.com", about?.email)
        assertNull(AccountProfileResolver.extractDriveAboutProfile("""{"other":{}}"""))

        val gitconfig = """
            [core]
                editor = nano
            [user]
                name = João Emanuel
                email = joao@example.com
        """.trimIndent()
        assertEquals("João Emanuel", AccountProfileResolver.extractGitConfigName(gitconfig))
        assertNull(AccountProfileResolver.extractGitConfigName("[core]\n\tname = NotUser"))

        val hostsYml = """
            github.com:
                oauth_token: gho_1234567890abcdef
                user: JOAO2666
        """.trimIndent()
        assertEquals("gho_1234567890abcdef", AccountProfileResolver.extractGithubToken(hostsYml))
        assertNull(AccountProfileResolver.extractGithubToken("gitlab.com:\n    oauth_token: glpat_1234567890"))
    }

    @Test
    fun resolvesProfileFromGoogleDrivePluginTokenFile() {
        val home = tempFolder.newFolder("home_drive")
        val driveDir = File(home, ".gemini/antigravity/plugin_data/gdrive").apply { mkdirs() }
        val jwt = buildJwt("""{"name":"João Emanuel","email":"joao.emanuel@gmail.com"}""")
        File(driveDir, "token.json").writeText("""{"access_token":"ya29.fake","id_token":"$jwt"}""")

        val resolved = AccountProfileResolver.resolveFromFiles(home)
        assertEquals("João Emanuel", resolved?.displayName)
        assertEquals("joao.emanuel@gmail.com", resolved?.email)
    }
}
