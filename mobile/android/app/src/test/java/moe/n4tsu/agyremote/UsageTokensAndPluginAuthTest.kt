package moe.n4tsu.agyremote

import com.androidworkspace.runtime.DynamicModelRepository
import com.androidworkspace.runtime.PluginAuthPtyManager
import moe.n4tsu.agyremote.net.Limits
import moe.n4tsu.agyremote.net.Message
import moe.n4tsu.agyremote.net.TurnTokens
import moe.n4tsu.agyremote.ui.chat.formatCompactTokens
import moe.n4tsu.agyremote.ui.chat.formatTurnDuration
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class UsageTokensAndPluginAuthTest {

    @Test
    fun turnTokens_parsesSnakeCaseAndCamelCaseAndComputesEffectiveTotal() {
        val snake = TurnTokens.from(
            JSONObject()
                .put("input_tokens", 1200)
                .put("output_tokens", 350)
                .put("thinking_tokens", 150)
                .put("total_tokens", 1700)
        )
        assertNotNull(snake)
        assertEquals(1200, snake!!.input)
        assertEquals(350, snake.output)
        assertEquals(150, snake.thinking)
        assertEquals(1700, snake.effectiveTotal)
        assertTrue(snake.hasAny)

        val fallbackTotal = TurnTokens.from(
            JSONObject()
                .put("input", 400)
                .put("output", 220)
                .put("thinking", 80)
        )
        assertNotNull(fallbackTotal)
        assertEquals(700, fallbackTotal!!.effectiveTotal)

        assertNull(TurnTokens.from(null))
        assertNull(TurnTokens.from(JSONObject().put("input_tokens", 0).put("output_tokens", 0)))
    }

    @Test
    fun messageFrom_parsesDurationAndUsageTokens() {
        val msg = Message.from(
            JSONObject()
                .put("id", "m-1")
                .put("from", "agent")
                .put("text", "Pronto!")
                .put("seconds", 3.42)
                .put(
                    "usage",
                    JSONObject()
                        .put("input_tokens", 900)
                        .put("output_tokens", 340)
                        .put("thinking_tokens", 60)
                        .put("total_tokens", 1300)
                )
        )
        assertEquals("m-1", msg.id)
        assertFalse(msg.fromUser)
        assertEquals(3.42, msg.seconds!!, 0.001)
        val tokens = requireNotNull(msg.tokens)
        assertEquals(900, tokens.input)
        assertEquals(340, tokens.output)
        assertEquals(60, tokens.thinking)
        assertEquals(1300, tokens.effectiveTotal)
    }

    @Test
    fun limitsFrom_parsesLimitsCreditsErrorAndNeedsAuth() {
        val authErr = Limits.from(
            JSONObject()
                .put("fetched", "2026-12-23T00:00:00Z")
                .put("limits", JSONArray())
                .put("credits", JSONObject.NULL)
                .put("needsAuth", true)
                .put("error", "Sign in required")
        )
        assertTrue(authErr.limits.isEmpty())
        assertTrue(authErr.needsAuth)
        assertEquals("Sign in required", authErr.error)
        assertNull(authErr.credits)

        val populated = Limits.from(
            JSONObject()
                .put("fetched", "2026-12-23T00:00:00Z")
                .put(
                    "limits",
                    JSONArray().put(
                        JSONObject()
                            .put("id", "gem-5h")
                            .put("group", "Gemini Models")
                            .put("window", "five_hours")
                            .put("label", "5 horas")
                            .put("remaining", 72.5)
                            .put("resets", "2026-12-23T03:00:00Z")
                    )
                )
                .put("credits", 12.5)
        )
        assertFalse(populated.needsAuth)
        assertNull(populated.error)
        assertEquals(12.5, populated.credits!!, 0.001)
        assertEquals(72.5, populated.tightestGemini!!.remaining, 0.001)
    }

    @Test
    fun parseQuotaOutput_extractsCreditsAlongsideBuckets() {
        val raw = """
            {
              "command": {
                "data": {
                  "credits": 42.75,
                  "groups": [
                    {
                      "name": "Gemini Models",
                      "description": "Primary quota",
                      "buckets": [
                        {
                          "window": "5h",
                          "name": "5-Hour Window",
                          "remaining_fraction": 0.64,
                          "reset_time": "2026-12-23T05:00:00Z"
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val parsed = DynamicModelRepository.parseQuotaOutput(raw, nowMs = 123456L)
        assertNotNull(parsed)
        assertEquals(42.75, parsed!!.credits!!, 0.001)
        assertEquals(1, parsed.groups.size)
        assertEquals(64f, parsed.groups[0].windows[0].remainingPercent, 0.01f)
    }

    @Test
    fun pluginAuthPtyManager_detectsStartupPromptsAndValidatesLoopbackUrls() {
        assertTrue(PluginAuthPtyManager.needsStartupPromptConfirm("Terms of Service & Data Use\nPress Enter"))
        assertTrue(PluginAuthPtyManager.needsStartupPromptConfirm("Choose your color scheme\nenter Confirm"))
        assertTrue(PluginAuthPtyManager.needsStartupPromptConfirm("Yes, I trust this folder"))
        assertFalse(PluginAuthPtyManager.needsStartupPromptConfirm("Type a message or /help for shortcuts"))

        assertTrue(PluginAuthPtyManager.isLoopbackCallbackUrl("http://localhost:41234/oauth2callback?code=abc&state=xyz"))
        assertTrue(PluginAuthPtyManager.isLoopbackCallbackUrl("http://127.0.0.1:8085/callback?code=123"))
        assertFalse(PluginAuthPtyManager.isLoopbackCallbackUrl("http://example.com:8080/callback?code=123"))
        assertFalse(PluginAuthPtyManager.isLoopbackCallbackUrl("https://localhost:8080/callback?code=123"))

        assertEquals(
            "http://localhost:41234/callback?code=4%2Fabc&state=s1",
            PluginAuthPtyManager.prepareSubmittedCode(" \"http://localhost:41234/callback?code=4%2Fabc&state=s1\" ")
        )
    }

    @Test
    fun durationAndCompactTokenFormatters_produceExpectedOutput() {
        assertEquals("0.0s", formatTurnDuration(-2.0, Locale.US))
        assertEquals("3.4s", formatTurnDuration(3.42, Locale.US))
        assertEquals("12s", formatTurnDuration(12.3, Locale.US))
        assertEquals("1m 5s", formatTurnDuration(65.2, Locale.US))
        assertEquals("2m", formatTurnDuration(120.0, Locale.US))

        assertEquals("0", formatCompactTokens(-10))
        assertEquals("842", formatCompactTokens(842))
        assertEquals("1.2K", formatCompactTokens(1240))
        assertEquals("12K", formatCompactTokens(12000))
        assertEquals("145K", formatCompactTokens(145600))
        assertEquals("1.5M", formatCompactTokens(1_500_000))
    }

    @Test
    fun workspaceCliSpecs_upgradeOldGlibcVersionsForAllSixPluginsAndPreserveNewer() {
        val tools = listOf("gdrive", "gdocs", "gsheets", "gslides", "gcalendar", "gmail")
        for (tool in tools) {
            val oldScript = """
                #!/bin/sh
                TOOL=$tool
                CLI_VERSION=986250228
                BASE_URL=https://storage.googleapis.com/antigravity-public/plugin/cli/${'$'}CLI_VERSION
            """.trimIndent()
            val resolved = PluginAuthPtyManager.resolveEffectiveWorkspaceCliSpec(tool, oldScript)
            assertNotNull("Expected spec for $tool", resolved)
            assertEquals("1015343799", resolved!!.version)
            assertEquals(
                "https://storage.googleapis.com/antigravity-public/plugin/cli/1015343799",
                resolved.baseUrl
            )

            val upgraded = PluginAuthPtyManager.upgradeLauncherScriptVersion(oldScript)
            assertTrue(upgraded.contains("CLI_VERSION=1015343799"))
            assertFalse(upgraded.contains("CLI_VERSION=986250228"))
        }

        val gmailOldScript = """
            #!/bin/sh
            TOOL=gmail
            CLI_VERSION=1013145354
            BASE_URL=https://storage.googleapis.com/antigravity-public/plugin/cli/${'$'}CLI_VERSION
        """.trimIndent()
        assertEquals(
            "1015343799",
            PluginAuthPtyManager.resolveEffectiveWorkspaceCliSpec("gmail", gmailOldScript)!!.version
        )

        val newerScript = """
            #!/bin/sh
            TOOL=gdocs
            CLI_VERSION=1099999999
            BASE_URL=https://storage.googleapis.com/antigravity-public/plugin/cli/${'$'}CLI_VERSION
        """.trimIndent()
        assertEquals(
            "1099999999",
            PluginAuthPtyManager.resolveEffectiveWorkspaceCliSpec("gdocs", newerScript)!!.version
        )
        assertEquals(newerScript, PluginAuthPtyManager.upgradeLauncherScriptVersion(newerScript))
    }

    @Test
    fun isStaticallyLinkedElf64_distinguishesStaticDynamicAndNonElf() {
        fun writeSyntheticElf(path: java.io.File, pType: Int) {
            val buf = java.nio.ByteBuffer.allocate(120).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            buf.put(0, 0x7F.toByte())
            buf.put(1, 'E'.code.toByte())
            buf.put(2, 'L'.code.toByte())
            buf.put(3, 'F'.code.toByte())
            buf.put(4, 2.toByte()) // ELF64
            buf.put(5, 1.toByte()) // Little-endian
            buf.put(6, 1) // EV_CURRENT
            buf.putShort(16, 2) // ET_EXEC
            buf.putShort(18, 183) // EM_AARCH64
            buf.putInt(20, 1)
            buf.putShort(52, 64)
            buf.putInt(68, 5) // PF_R | PF_X
            buf.putLong(96, 120)
            buf.putLong(104, 120)
            buf.putLong(32, 64L) // e_phoff
            buf.putShort(54, 56.toShort()) // e_phentsize
            buf.putShort(56, 1.toShort()) // e_phnum
            buf.putInt(64, pType) // p_type at offset 64
            path.writeBytes(buf.array())
        }

        val dir = java.nio.file.Files.createTempDirectory("elf_check_test").toFile()
        try {
            val staticElf = java.io.File(dir, "static_bin").also { writeSyntheticElf(it, 1) } // PT_LOAD
            val dynamicElf = java.io.File(dir, "dynamic_bin").also { writeSyntheticElf(it, 3) } // PT_INTERP
            val nonElf = java.io.File(dir, "script.sh").also { it.writeText("#!/bin/sh\necho hi\n") }

            assertTrue(PluginAuthPtyManager.isStaticallyLinkedElf64(staticElf))
            assertFalse(PluginAuthPtyManager.isStaticallyLinkedElf64(dynamicElf))
            assertFalse(PluginAuthPtyManager.isStaticallyLinkedElf64(nonElf))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun pickLastMeaningfulErrorLine_skipsProotHelpTrailerAndSurfacesRootCause() {
        val output = """
            proot info: v5.1.0
            proot warning: something minor
            proot error: '/data/user/0/moe.n4tsu.agyremote/files/home/.gemini/antigravity/plugin_data/gdocs/bin/gdocs-986250228' not found (root = /files/alpine)
            fatal error: see `libproot.so --help`.
        """.trimIndent()
        val picked = PluginAuthPtyManager.pickLastMeaningfulErrorLine(output)
        assertNotNull(picked)
        assertTrue(picked!!.startsWith("proot error:"))
        assertFalse(picked.contains("libproot.so --help"))

        val onlyTrailer = "fatal error: see `libproot.so --help`."
        assertNull(PluginAuthPtyManager.pickLastMeaningfulErrorLine(onlyTrailer))
    }
}
