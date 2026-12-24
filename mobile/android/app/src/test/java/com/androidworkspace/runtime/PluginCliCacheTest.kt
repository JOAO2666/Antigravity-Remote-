package com.androidworkspace.runtime

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE
import java.nio.file.attribute.PosixFilePermission.OWNER_READ

class PluginCliCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private fun elf(patch: ByteBuffer.() -> Unit = {}): ByteArray =
        ByteBuffer.allocate(1_048_576).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, 0x464c457f)
            put(4, 2)
            put(5, 1)
            put(6, 1)
            putShort(16, 2)
            putShort(18, 183)
            putInt(20, 1)
            putLong(32, 64)
            putShort(52, 64)
            putShort(54, 56)
            putShort(56, 2)
            putInt(64, 1)
            putInt(68, 5)
            putLong(96, capacity().toLong())
            putLong(104, capacity().toLong())
            patch()
        }.array()

    @Test fun rejectsForeignDynamicTruncatedAndOverflowingBinaries() {
        val target = temp.newFile()
        target.writeBytes(elf())
        assertTrue(PluginCliCache.isStaticArm64(target))
        val link = Files.createSymbolicLink(File(temp.root, "link").toPath(), target.toPath())
        assertFalse(PluginCliCache.isStaticArm64(link.toFile()))
        for (invalid in listOf(
            elf { put(4, 1) }, elf { put(5, 2) }, elf { putShort(18, 62) },
            elf { putLong(32, Long.MAX_VALUE) }, elf { putShort(56, 0) },
            elf { putInt(68, 4) }, elf { putInt(120, 3) }, elf { putLong(72, -1) },
            elf { putLong(96, Long.MAX_VALUE) }, elf().copyOf(8192)
        )) {
            target.writeBytes(invalid)
            assertFalse(PluginCliCache.isStaticArm64(target))
        }
    }

    @Test fun incompleteDownloadCannotReplaceOriginalAndPinCannotBeBypassed() {
        val target = File(temp.root, "gh-${PluginAuthPtyManager.GH_VERSION}")
        target.writeText("previous")
        for (invalid in listOf(elf(), elf().copyOf(20), elf { putInt(120, 3) })) {
            assertThrows(IllegalStateException::class.java) {
                PluginCliCache.prepare(target) { it.writeBytes(invalid) }
            }
            assertEquals("previous", target.readText())
            assertEquals(listOf(target.name), temp.root.list()!!.toList())
        }
    }

    @Test fun repairsCorruptCacheAndRestoresPrivateExecutionModeWithoutDownloadingTwice() {
        val dir = PluginCliCache.directory(temp.root, "plugin_data/gdrive/bin")
        val target = File(dir, "gdrive-1099999999")
        var count = 0
        fun load() = PluginCliCache.prepare(target) { count++; it.writeBytes(elf()) }
        load()
        Files.setPosixFilePermissions(target.toPath(), setOf(OWNER_READ))
        load()
        assertEquals(1, count)
        assertEquals(setOf(OWNER_READ, OWNER_EXECUTE), Files.getPosixFilePermissions(target.toPath()))
        target.setWritable(true)
        target.writeBytes(elf { put(500_000, 99) })
        load()
        assertEquals(2, count)
        assertArrayEquals(elf(), target.readBytes())
        val command = File(dir, "gdrive")
        PluginCliCache.link(target, command)
        assertTrue(Files.isSymbolicLink(command.toPath()))
        command.delete()
        command.writeText("my own command")
        PluginCliCache.link(target, command)
        assertEquals("my own command", command.readText())
        Files.createSymbolicLink(File(dir, "unsafe").toPath(), temp.root.toPath())
        assertThrows(IllegalStateException::class.java) { PluginCliCache.directory(dir, "unsafe/downloads") }
    }

    @Test fun localizedErrorsKeepCredentialsAndProotTrailersOutOfUi() {
        val auth = PluginAuthPtyManager
        val trailer = "fatal error: see libproot.so --help"
        assertNull(auth.pickLastMeaningfulErrorLine(trailer))
        assertTrue(auth.authErrorMessage(trailer, true).contains("Repare"))
        assertTrue(auth.authErrorMessage("proot error: Permission denied\n$trailer", true).contains("negou"))
        assertTrue(auth.authErrorMessage("SHA-256 mismatch", true).contains("corrompido"))
        assertTrue(auth.authErrorMessage("reading credentials: parsing stored credentials", true).contains("credenciais"))
        for (reason in listOf("invalid_grant", "HTTP 401", "token expired", "token revoked", "expired (re-login required)")) {
            assertTrue(auth.authErrorMessage(reason, true).contains("Reconecte"))
            assertTrue(auth.authErrorMessage(reason, false).contains("Reconnect"))
        }
        for (status in listOf("not authenticated as sample", "Authentication Status: Not logged in",
                "logged in as: someone\nAuthentication failed", "not successfully authenticated")) {
            assertFalse(auth.isAuthSuccessOutput(status))
        }
        assertFalse(auth.isAuthSuccessOutput("Authentication Status: Logged in\nToken expiry: expired (re-login required)"))
        assertTrue(auth.authErrorMessage("connection refused", true).contains("conexão"))
        val redacted = auth.sanitizeForDisplay("""{"access_token":"exampleOne","refreshToken":"exampleTwo"} oauth_token: exampleThree""")
        assertFalse(redacted.contains("example"))
    }

    @Test fun validatesOfficialBinariesWhenSupplied() {
        val directory = System.getenv("AGY_TEST_CLI_DIR") ?: return
        for ((name, sha) in PluginCliCache.pinned) {
            val binary = File(directory, name.substringBefore('-'))
            assertTrue(name, PluginCliCache.isStaticArm64(binary))
            assertEquals(name, sha, PluginCliCache.sha256(binary))
        }
    }
}
