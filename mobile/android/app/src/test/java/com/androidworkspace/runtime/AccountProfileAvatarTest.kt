package com.androidworkspace.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun extractsAvatarUrlFromJsonAndJwtAndDriveAbout() {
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
            """{"user":{"displayName":"João Emanuel","emailAddress":"joao@example.com","photoLink":"https://lh3.googleusercontent.com/a/drive-pic"}}"""
        )
        assertEquals("https://lh3.googleusercontent.com/a/drive-pic", fromDrive?.avatarUrl)
    }

    @Test
    fun resolveFromFilesPreservesAvatarUrl() {
        val home = tempFolder.newFolder("home")
        val target = File(home, ".gemini/antigravity/account.json").apply { parentFile?.mkdirs() }
        target.writeText(
            """{"displayName":"João Emanuel","email":"joao@example.com","photoUrl":"https://lh3.googleusercontent.com/a/local-pic"}"""
        )
        val resolved = AccountProfileResolver.resolveFromFiles(home)
        assertEquals("João Emanuel", resolved?.displayName)
        assertEquals("joao@example.com", resolved?.email)
        assertEquals("https://lh3.googleusercontent.com/a/local-pic", resolved?.avatarUrl)
    }

    @Test
    fun cleanAvatarUrlEnforcesHttpsAndLengthBounds() {
        assertEquals(
            "https://lh3.googleusercontent.com/a/valid",
            AccountProfileResolver.cleanAvatarUrl("  https://lh3.googleusercontent.com/a/valid  ")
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
}
