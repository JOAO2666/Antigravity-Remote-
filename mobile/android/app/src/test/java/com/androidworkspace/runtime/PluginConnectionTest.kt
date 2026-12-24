package com.androidworkspace.runtime

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import java.nio.file.Files

/** No network, account or keyring needed. Exercise each provider's actual disk layout. */
@RunWith(Parameterized::class)
class PluginConnectionTest(private val id: String) {
    companion object {
        val workspace = listOf("gdrive", "gdocs", "gsheets", "gslides", "gcalendar", "gmail")
        val partners = listOf("canva", "vercel-plugin", "figma", "notion", "linear", "stripe",
            "supabase", "dropbox", "sentry", "trello", "zapier", "netlify", "firecrawl")

        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun plugins() = workspace + "github" + partners
    }

    @get:Rule val temp = TemporaryFolder()
    private val home get() = temp.root
    private val entry get() = requireNotNull(MarketplacePluginCatalog.findById(id))
    private val key get() = "${id}_${entry.mcpServerKey}"
    private val record get() = File(home, when (id) {
        "github" -> ".config/gh/hosts.yml"
        in workspace -> ".gemini/antigravity/plugin_data/$id/token.json"
        else -> ".gemini/antigravity/mcp_oauth_tokens.json"
    }).also { it.parentFile!!.mkdirs() }

    private fun write(data: String) {
        record.writeText(when (id) {
            in partners -> """{"$key":$data}"""
            in workspace -> """{"token":$data}"""
            else -> data
        })
    }

    private fun valid(label: String) = if (id == "github") {
        "github.com:\n    user: example\n    oauth_token: $label\n"
    } else """{"access_token":"$label","expires_at":4102444800}"""

    private fun connected(): Boolean = MarketplacePluginCatalog.detectConnectedPlugins(home, setOf(id))[id] == true

    @Test fun correctAuthMethodAndServer() {
        assertTrue(entry.requiresAuth)
        when (id) {
            "github" -> {
                assertEquals(PluginAuthMode.GITHUB_DEVICE_FLOW, entry.authMode)
                assertTrue(PluginCliCache.pinned.containsKey("gh-${PluginAuthPtyManager.GH_VERSION}"))
                assertEquals("https://github.com/login/device", PluginAuthPtyManager.GITHUB_DEVICE_URL)
                assertEquals("1", PluginAuthPtyManager.githubDeviceAuthEnvironment["GH_PROMPT_DISABLED"])
                assertEquals("echo", PluginAuthPtyManager.githubDeviceAuthEnvironment["GH_BROWSER"])
            }
            in workspace -> {
                assertEquals(PluginAuthMode.AGY_PLUGIN_OAUTH, entry.authMode)
                val spec = requireNotNull(PluginAuthPtyManager.defaultWorkspaceCliSpec(id))
                assertTrue(PluginCliCache.pinned.containsKey("$id-${spec.version}"))
                val launcher = "export CLI_VERSION='986250228'\r\nBASE_URL=\"https://storage.googleapis.com/antigravity-public/plugin/cli/\${CLI_VERSION}\"\r\n"
                val upgraded = PluginAuthPtyManager.upgradeLauncherScriptVersion(launcher)
                assertEquals(spec, PluginAuthPtyManager.parseWorkspaceLauncherScript(id, upgraded))
                assertNull(PluginAuthPtyManager.parseWorkspaceLauncherScript(id, launcher.replace("antigravity-public", "untrusted")))
                assertNull(PluginAuthPtyManager.parseWorkspaceLauncherScript(id, launcher + "CLI_VERSION=123\n"))
            }
            else -> {
                assertEquals(PluginAuthMode.AGY_MCP_OAUTH, entry.authMode)
                val names = entry.serverAliases.toList()
                assertFalse("mcp" in names)
                val screen = "> ✓ unrelated_mcp [Authed]\n  ✗ $key [Auth Expired]\n  ✓ sample [Authed]"
                val match = requireNotNull(PluginAuthPtyManager.findMcpServerRowOffset(screen, names))
                assertEquals(1, match.offsetFromSelected)
                assertTrue(match.needsAuth)
                assertFalse(match.isAlreadyAuthed)
                val ok = screen.replace("[Auth Expired]", "[Authed]")
                assertTrue(PluginAuthPtyManager.findMcpServerRowOffset(ok, names)!!.isAlreadyAuthed)
                assertNull(PluginAuthPtyManager.findMcpServerRowOffset("> ✓ unrelated_mcp [Authed]", names))
            }
        }
    }

    @Test fun rejectsEmptyMalformedExpiredAndRevokedRecords() {
        assertFalse(connected())
        listOf("", "{}", "{broken", "null", "oauth_token: invalid").forEach {
            record.writeText(it)
            assertFalse(connected())
        }
        if (id == "github") {
            for (yaml in listOf("github.com:\n    user: example", "example.com:\n    oauth_token: different",
                    "github.com:\n    oauth_token: ''", "github.com:\n    oauth_token: null")) {
                write(yaml)
                assertFalse(connected())
            }
        } else {
            if (id in workspace) {
                record.writeText(valid("example"))
                assertFalse("Flat credentials do not work in the CLI's token.json", connected())
                write("""{"access_token":"old","expiry":"2001-01-01T00:00:00Z"}""")
                assertFalse(connected())
                write("""{"access_token":"new","expiry":"2099-01-01T00:00:00Z"}""")
                assertTrue(connected())
                record.writeText("""{"token":${valid("example")},"revoked":true}""")
                assertFalse(connected())
            }
            for (data in listOf("""{"access_token":"","refresh_token":null}""",
                """{"token":"old","expiry":"2001-01-01T00:00:00Z"}""",
                """{"accessToken":"old","expiresAt":1650000000000}""",
                """{"token":"old","expires_at":1650000000}""",
                """{"token":"old","expires_at":"unknown"}""",
                """{"token":"old","refresh_token":"sample","revoked":true}""",
                """{"refresh_token":"sample","error":"invalid_grant"}""")) {
                write(data)
                assertFalse(data, connected())
            }
            write("""{"token":"old","expires_at":1,"refresh_token":"sample"}""")
            assertTrue(connected())
        }
        record.delete()
        Files.createSymbolicLink(record.toPath(), temp.newFile().apply { writeText(valid("sample")) }.toPath())
        assertFalse(connected())
    }

    @Test fun detectsOnlyThisPluginAndReconnectsEvenAtSameFileSizeAndTimestamp() {
        write(valid("exampleA"))
        val time = record.lastModified()
        val size = record.length()
        val baseline = PluginCredentials(home).stamp(id)
        assertNotNull(baseline)
        assertTrue(connected())
        assertEquals(mapOf(id to true), MarketplacePluginCatalog.detectConnectedPlugins(home, plugins().toSet()))
        assertTrue(MarketplacePluginCatalog.detectConnectedPlugins(home, emptySet()).isEmpty())
        val other = File(home, ".gemini/antigravity/mcp-oauth-tokens-v2.json")
        other.parentFile!!.mkdirs()
        other.writeText("""{"other_mcp":{"token":"separate"}}""")
        assertFalse(PluginCredentials(home).changed(id, baseline))
        if (id in partners) {
            record.writeText("""{"other_mcp":{"token":"unrelated"},"$key":${valid("exampleA")}}""")
            assertFalse(PluginCredentials(home).changed(id, baseline))
        }
        write(valid("exampleB"))
        record.setLastModified(time)
        assertEquals(size, record.length())
        assertTrue(PluginCredentials(home).changed(id, baseline))
        if (id in partners) {
            record.writeText("""{"tokens":[{"serverName":"$key","credentials":${valid("exampleB")}}]}""")
            assertTrue(connected())
        }
        record.delete()
        assertFalse(connected())
    }
}
