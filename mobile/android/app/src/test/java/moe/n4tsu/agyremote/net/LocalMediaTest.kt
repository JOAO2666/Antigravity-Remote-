package moe.n4tsu.agyremote.net

import com.androidworkspace.chat.CodexStreamAdapter
import com.androidworkspace.chat.OpenCodeStreamAdapter
import com.androidworkspace.service.EngineType
import moe.n4tsu.agyremote.ui.chat.modeAt
import moe.n4tsu.agyremote.ui.chat.quotedDraft
import moe.n4tsu.agyremote.ui.workspace.photoSize
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalMediaTest {
    @get:Rule val tmp = TemporaryFolder()
    private val image = Attachment("image", "../../test.jpg", "image/jpeg", "/9j/2Q==")

    @Test fun photosUseNativeOptionsBeforePromptInNewAndResumedSessions() {
        for (engine in EngineType.entries) {
            LocalPrompt(tmp.root).use { local ->
                val text = local.prepare("Veja", JSONArray().put(image.json()).put(image.json()))
                assertEquals(2, local.imagePaths.distinct().size)
                for (path in local.imagePaths) {
                    assertEquals(tmp.root, File(path).parentFile)
                    assertArrayEquals(byteArrayOf(-1,-40,-1,-39), File(path).readBytes())
                    if (engine == EngineType.AGY) {
                        val wire = com.androidworkspace.chat.withImageReferences(text, local.imagePaths)
                        assertTrue("view_file" in wire && "@$path" in wire)
                        assertEquals("Veja", com.androidworkspace.service.ConversationManager.cleanUserPrompt(wire))
                    } else for (session in listOf(null, "ses_abc")) {
                        assertEquals("Veja", text)
                        val oc = engine == EngineType.OPENCODE
                        val args = if (oc) OpenCodeStreamAdapter.buildRunArgs(text, session, imagePaths = local.imagePaths)
                                   else CodexStreamAdapter.buildExecArgs(text, session, imagePaths = local.imagePaths)
                        assertEquals(if (oc) "--file" else "--image", args[args.indexOf(path) - 1])
                        assertEquals(listOf("--", text), args.takeLast(2))
                        if (session != null) assertTrue(args.indexOf(session) in 1 until args.indexOf(path))
                    }
                }
            }
            assertTrue(tmp.root.listFiles()!!.isEmpty())
        }
    }

    @Test fun photoOnlyIsSendableAndFailedPreparationLeavesNoOrphans() {
        LocalPrompt(tmp.root).use { local ->
            assertTrue(local.prepare("", JSONArray().put(image.json())).isNotBlank())
        }
        assertTrue(runCatching {
            LocalPrompt(tmp.root).use {
                it.prepare("", JSONArray().put(image.json()).put(image.copy(data = "dGVzdA==").json()))
            }
        }.isFailure)
        assertTrue(tmp.root.listFiles()!!.isEmpty())
        assertEquals(1200 to 1600, photoSize(3000, 4000))
        assertEquals(45 to 20, photoSize(45, 20))
        assertTrue(runCatching { photoSize(0, 100) }.isFailure)
    }

    @Test fun activeModelSelectsItsOwnQuotaEvenWithoutClaudePrefix() {
        fun limit(group: String, left: Double) = Limit("x", group, "", "", left, null)
        val plans = Limits("", listOf(limit("Gemini Models", 0.0), limit("Gemini Models",100.0),
            limit("Claude and GPT models",38.0),limit("Claude and GPT models",94.0)), null)
        assertEquals(38.0, plans.forModel("alias", "Sonnet 5.5")?.remaining)
        assertEquals(38.0, plans.forModel("gpt-5", null)?.remaining)
        assertEquals(0.0, plans.forModel("gemini-pro", null)?.remaining)
        assertNull(plans.copy(limits = plans.limits.take(2)).forModel("claude-opus", null))
        assertEquals(75.0, plans.copy(limits = plans.limits + limit("Claude",75.0)).forModel("claude", null)?.remaining)
        assertEquals("week", quotaWindow("", "Weekly Limit Remaining"))
        assertEquals("five_hours", quotaWindow("", "Five Hour Limit Remaining"))
    }

    @Test fun measuredDragRespectsBoundsRtlAndExistingDraftSurvivesQuote() {
        val edges = intArrayOf(37, 133, 210, 245, 300)
        assertEquals(0, modeAt(-1f, edges, 300, false))
        assertEquals(1, modeAt(132f, edges, 300, false))
        assertEquals(2, modeAt(133f, edges, 300, false))
        assertEquals(3, modeAt(70f, edges, 300, true))
        assertEquals(4, modeAt(330f, edges, 300, false))
        assertEquals("> Olá\n> mundo\n\nRascunho", quotedDraft("Olá\nmundo", "Rascunho"))
    }

    @Test fun codexCatalogSkipsHiddenAndMalformedEntries() {
        val file = tmp.newFile("models_cache.json")
        file.writeText("""{"models":[{"slug":"gpt-test","display_name":"Test"},{"slug":"gpt-test"},
            {"slug":"hidden","visibility":"hide"},{"slug":"--bad"}]}""")
        assertEquals(listOf(CodexChoice("gpt-test", "Test", emptyList())), readCodexCatalog(file))
        file.writeText("{")
        assertTrue(readCodexCatalog(file).isEmpty())
    }
}
