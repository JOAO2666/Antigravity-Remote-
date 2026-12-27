package com.androidworkspace.runtime

import android.media.ExifInterface
import moe.n4tsu.agyremote.ui.components.ExifTransform
import moe.n4tsu.agyremote.ui.components.exifOrientationTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class AccountProfileAvatarTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun extractsAvatarUrlFromJsonJwtPeopleApiAndProtocolRelativeDriveAbout() {
        val fromJson = AccountProfileResolver.extractFromJsonText(
            """{"name":"João Emanuel","email":"joao@example.com","picture":"https://lh3.googleusercontent.com/a/photo123"}"""
        )
        assertEquals("João Emanuel", fromJson?.displayName)
        assertEquals("https://lh3.googleusercontent.com/a/photo123", fromJson?.avatarUrl)

        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
            """{"name":"João Emanuel","avatar_url":"https://avatars.githubusercontent.com/u/12345"}""".toByteArray()
        )
        val jwt = "eyJhbGciOiJSUzI1NiJ9.$payload.signature"
        val fromJwt = AccountProfileResolver.extractFromJsonText("""{"id_token":"$jwt"}""")
        assertEquals("https://avatars.githubusercontent.com/u/12345", fromJwt?.avatarUrl)

        val fromDrive = AccountProfileResolver.extractDriveAboutProfile(
            """{"user":{"displayName":"João Emanuel","emailAddress":"joao@example.com","photoLink":"//lh3.googleusercontent.com/a/drive-pic"}}"""
        )
        assertEquals("https://lh3.googleusercontent.com/a/drive-pic", fromDrive?.avatarUrl)

        val fromPeople = AccountProfileResolver.extractPeopleMeProfile(
            """
            {
              "names": [{"displayName": "João Emanuel", "metadata": {"primary": true}}],
              "emailAddresses": [{"value": "joao@example.com", "metadata": {"primary": true}}],
              "photos": [{"url": "https://lh3.googleusercontent.com/a/people-pic", "default": false}]
            }
            """.trimIndent()
        )
        assertEquals("João Emanuel", fromPeople?.displayName)
        assertEquals("joao@example.com", fromPeople?.email)
        assertEquals("https://lh3.googleusercontent.com/a/people-pic", fromPeople?.avatarUrl)
    }

    @Test
    fun discoversBase64AndNestedUserScopeCredentialsAndSiblingClientConfig() {
        val home = tempFolder.newFolder("home_scope")
        val scopeFile = File(home, ".config/antigravity/keyring/credential-user-scope").apply { parentFile?.mkdirs() }
        val encoded = Base64.getEncoder().encodeToString(
            """{"name":"João Emanuel","email":"joao@example.com","picture":"https://lh3.googleusercontent.com/a/scope-pic"}""".toByteArray()
        )
        scopeFile.writeText(encoded)

        val resolved = AccountProfileResolver.resolveFromFiles(home)
        assertEquals("João Emanuel", resolved?.displayName)
        assertEquals("joao@example.com", resolved?.email)
        assertEquals("https://lh3.googleusercontent.com/a/scope-pic", resolved?.avatarUrl)

        val pluginDir = File(home, ".gemini/antigravity/plugin_data/gmail").apply { mkdirs() }
        val tokenFile = File(pluginDir, "token.json")
        tokenFile.writeText("""{"token":{"access_token":"ya29.expired_sample","refresh_token":"1//0gSampleRefreshTokenValue"}}""")
        File(pluginDir, "oauth_client.json").writeText(
            """{"installed":{"client_id":"123456789-abc.apps.googleusercontent.com","client_secret":"GOCSPX-sampleSecret"}}"""
        )

        val cand = AccountProfileResolver.extractTokenCandidateFromText(tokenFile.readText(), "workspace", tokenFile)
        assertNotNull(cand)
        assertEquals("ya29.expired_sample", cand?.accessToken)
        assertEquals("1//0gSampleRefreshTokenValue", cand?.refreshToken)
        assertEquals("123456789-abc.apps.googleusercontent.com", cand?.clientId)
        assertEquals("GOCSPX-sampleSecret", cand?.clientSecret)
    }

    @Test
    fun exifOrientationTransformCoversAllEightStandardOrientationsWithoutInversion() {
        assertEquals(ExifTransform(0f, false), exifOrientationTransform(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(ExifTransform(0f, true), exifOrientationTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        assertEquals(ExifTransform(180f, false), exifOrientationTransform(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(ExifTransform(180f, true), exifOrientationTransform(ExifInterface.ORIENTATION_FLIP_VERTICAL))
        assertEquals(ExifTransform(90f, true), exifOrientationTransform(ExifInterface.ORIENTATION_TRANSPOSE))
        assertEquals(ExifTransform(90f, false), exifOrientationTransform(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(ExifTransform(270f, true), exifOrientationTransform(ExifInterface.ORIENTATION_TRANSVERSE))
        assertEquals(ExifTransform(270f, false), exifOrientationTransform(ExifInterface.ORIENTATION_ROTATE_270))
    }

    @Test
    fun cleanAvatarUrlEnforcesHttpsAndLengthBounds() {
        assertEquals(
            "https://lh3.googleusercontent.com/a/valid",
            AccountProfileResolver.cleanAvatarUrl("  https://lh3.googleusercontent.com/a/valid  ")
        )
        assertEquals(
            "https://lh3.googleusercontent.com/a/proto-rel",
            AccountProfileResolver.cleanAvatarUrl("//lh3.googleusercontent.com/a/proto-rel")
        )
        assertNull(AccountProfileResolver.cleanAvatarUrl("http://insecure.example.com/pic.png"))
        assertNull(AccountProfileResolver.cleanAvatarUrl("javascript:alert(1)"))
        assertNull(AccountProfileResolver.cleanAvatarUrl("https://a"))
        assertNull(AccountProfileResolver.cleanAvatarUrl(null))
        assertNull(AccountProfileResolver.cleanAvatarUrl("https://example.com/" + "a".repeat(1024)))
    }

    @Test
    fun isSupportedImageBytesDetectsPngJpegWebpOnly() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.ISO_8859_1)
        val html = "<html><body>not image</body></html>".toByteArray(Charsets.UTF_8)

        assertTrue(AccountProfileResolver.isSupportedImageBytes(png))
        assertTrue(AccountProfileResolver.isSupportedImageBytes(jpeg))
        assertTrue(AccountProfileResolver.isSupportedImageBytes(webp))
        assertFalse(AccountProfileResolver.isSupportedImageBytes(html))
        assertFalse(AccountProfileResolver.isSupportedImageBytes(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun rejectsPluginAndMarketplaceSlugsAsAccountDisplayName() {
        assertFalse(AccountProfileResolver.isValidAccountDisplayName("antigravity-plugins-official"))
        assertFalse(AccountProfileResolver.isValidAccountDisplayName("google-cloud-sdk"))
        assertFalse(AccountProfileResolver.isValidAccountDisplayName("my-custom-marketplace"))
        assertFalse(AccountProfileResolver.isValidAccountDisplayName("plugin.json"))
        assertTrue(AccountProfileResolver.isValidAccountDisplayName("João Emanuel"))
        assertTrue(AccountProfileResolver.isValidAccountDisplayName("Ana-Paula"))
        assertTrue(AccountProfileResolver.isValidAccountDisplayName("Maria Silva"))

        val home = tempFolder.newFolder("home_plugins")
        val pluginDir = File(home, ".gemini/antigravity/plugins/marketplaces").apply { mkdirs() }
        File(pluginDir, "marketplace.json").writeText("""{"name":"antigravity-plugins-official"}""")
        val resolved = AccountProfileResolver.resolveFromFiles(home)
        assertNull(resolved?.displayName)
    }
}
