package com.androidworkspace.service

import com.androidworkspace.chat.CodexStreamAdapter
import com.androidworkspace.chat.OpenCodeStreamAdapter
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.model.ChatMessage
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class ExternalConversationTest {
    @get:Rule val temp = TemporaryFolder()
    private val home get() = temp.root
    private val brain get() = File(home, ".gemini/antigravity-cli/brain")
    private fun session(id: String = "ses_Exemplo1", engine: EngineType = EngineType.OPENCODE) =
        ExternalSession(engine, id, home.absolutePath)

    private fun turn(session: ExternalSession = session(), prompt: String = "Como testar o AGY?") =
        ExternalTurn(session, prompt, "Rode os testes.\n\nDepois confira o APK.", "opencode/test",
            TokenUsage(8, 4, 2, 14), 2.75,
            listOf(ToolCall("call-1", 1, "bash", """{"command":"pwd"}""", "/home", false, 0.25, false)))

    @Test fun openCodeSurvivesColdStartContinuationExportAndDeletion() = runBlocking {
        val first = turn()
        val id = first.session.id
        ConversationManager(home).saveExternalTurn(first)
        val transcript = File(brain, "$id/.system_generated/logs/transcript_full.jsonl")
        val records = transcript.readLines().map(::JSONObject)
        assertEquals(listOf("USER_INPUT", "PLANNER_RESPONSE"), records.map { it.getString("type") })
        assertEquals(14, records.last().getJSONObject("usage").getInt("total_tokens"))
        assertEquals("bash", records.last().getJSONArray("tool_calls").getJSONObject(0).getString("name"))

        val manager = ConversationManager(home)
        val item = manager.getConversations().single()
        assertEquals(first.prompt, item.title)
        assertEquals(home.absolutePath, item.workspacePath)
        assertEquals(id, item.id)
        val restored = manager.externalSession(id)!!
        assertEquals(first.session, restored)
        val args = OpenCodeStreamAdapter.buildRunArgs("Continue", restored.id, first.model, "xhigh")
        assertEquals(id, args[args.indexOf("--session") + 1])
        assertEquals("opencode/test#xhigh", args[args.indexOf("--model") + 1])
        manager.saveExternalTurn(turn(restored, "Continue").copy(response = "Pronto.", tools = emptyList()))
        val messages = manager.loadConversationMessages(id)
        assertEquals(listOf(first.prompt, "Continue"), messages.filterIsInstance<ChatMessage.User>().map { it.content })
        val agents = messages.filterIsInstance<ChatMessage.Agent>()
        assertEquals(listOf(first.response, "Pronto."), agents.map { it.content })
        assertEquals(2.75, agents.first().durationSeconds, 0.01)
        assertEquals(first.model, agents.first().modelTier)
        assertEquals(first.usage, agents.first().usage)
        assertEquals(28, StreamJsonManager.computeTokenUsageSummary(messages).first.totalTokens)
        val tool = messages.filterIsInstance<ChatMessage.Tool>().single().toolCall
        assertEquals("call-1", tool.id)
        assertEquals("pwd", JSONObject(tool.parametersJson).getString("command"))
        assertEquals("/home", tool.output)
        assertEquals(0.25, tool.durationSeconds, 0.01)
        assertFalse(tool.isExecuting)
        assertFalse(tool.isError)
        assertEquals(messages.size, messages.map { it.id }.distinct().size)
        assertEquals(first.prompt, manager.getConversations().single().title)
        val markdown = manager.exportTranscriptMarkdown(id)
        assertTrue(markdown.contains(first.prompt))
        assertTrue(markdown.contains(first.response))
        assertTrue(markdown.indexOf("Continue") < markdown.indexOf("Pronto."))
        assertTrue(manager.deleteConversation(id))
        assertFalse(manager.deleteConversation(id))
        assertTrue(manager.getConversations().isEmpty())
        assertNull(manager.externalSession(id))
        assertTrue(manager.loadConversationMessages(id).isEmpty())
        assertFalse(transcript.exists())
    }

    @Test fun codexThreadIsDistinctFromAgyAfterRestartAndVoiceIgnoresMirrors() = runBlocking {
        val uuid = "019368ae-1ad1-70d7-9fb2-92b4cad3f871"
        val codex = session(uuid, EngineType.CODEX)
        val manager = ConversationManager(home)
        manager.saveExternalTurn(turn(codex).copy(model = "gpt-5-codex"))
        manager.saveExternalTurn(turn())
        val restored = ConversationManager(home).externalSession(uuid)!!
        assertEquals(codex, restored)
        val args = CodexStreamAdapter.buildExecArgs("Continue", restored.id)
        assertEquals(uuid, args[args.indexOf("resume") + 1])
        assertNull(manager.findLatestConversationIdSince(0))
        val native = File(brain, "native/transcript.jsonl").apply {
            parentFile!!.mkdirs()
            writeText("""{"type":"USER_INPUT","content":"Projeto AGY"}""")
        }
        assertNull(manager.externalSession("native"))
        assertEquals("native", manager.findLatestConversationIdSince(0))
        assertTrue(runCatching { manager.saveExternalTurn(turn(session("native", EngineType.CODEX))) }.isFailure)
        assertEquals(1, native.readLines().size)
        assertEquals(3, manager.getConversations().size)
        assertTrue(manager.deleteConversation(uuid))
        assertTrue(native.isFile)
    }

    @Test fun onlyCurrentTurnIsMirroredIncludingInterleavedToolStepsAndMultilineContent() = runBlocking {
        val all = listOf(
            ChatMessage.User(content = "Antes"), ChatMessage.Agent(content = "Resposta anterior"),
            ChatMessage.User(content = "Depois"), ChatMessage.Agent(content = "Primeira etapa"),
            ChatMessage.Tool(toolCall = ToolCall(toolName = "lookup", parametersJson = "[1,2]",
                output = "linha 1\nlinha 2", isError = true)),
            ChatMessage.Agent(content = "Resposta final"),
        )
        val data = ExternalTurn.fromMessages(session(), "Depois", StreamJsonManager.scopeMessagesToCurrentTurn(all),
            "Resposta final", "model", null, 0.0)
        val manager = ConversationManager(home)
        manager.saveExternalTurn(data)
        val history = manager.loadConversationMessages(data.session.id)
        assertEquals(3, history.size)
        assertEquals("Primeira etapa\n\nResposta final", (history.last() as ChatMessage.Agent).content)
        val tool = (history[1] as ChatMessage.Tool).toolCall
        assertTrue(tool.isError)
        assertEquals("linha 1\nlinha 2", tool.output)
        assertEquals("[1,2]", tool.parametersJson)
        assertFalse(manager.exportTranscriptMarkdown(data.session.id).contains("anterior"))
    }

    @Test fun concurrentWritersNeverLoseOrInterleaveUserResponsePairs() = runBlocking {
        coroutineScope {
            repeat(12) { index ->
                launch(Dispatchers.IO) {
                    ConversationManager(home).saveExternalTurn(turn(prompt = "Q$index").copy(
                        response = "A$index", tools = emptyList()))
                }
            }
        }
        val history = ConversationManager(home).loadConversationMessages(session().id)
        assertEquals(24, history.size)
        assertEquals(12, history.filterIsInstance<ChatMessage.User>().map { it.content }.toSet().size)
        for ((q, a) in history.chunked(2)) {
            assertEquals((q as ChatMessage.User).content.drop(1), (a as ChatMessage.Agent).content.drop(1))
        }
    }

    @Test fun refusesTraversalSymlinksAndWrongEngineWithoutAffectingOtherFiles() = runBlocking {
        val manager = ConversationManager(home)
        for (id in listOf("", ".", "..", "ses_", "ses_../../x", "ses_a/b", "ses_x\\y", "ses_a\n", "wrong", "ses_" + "x".repeat(129))) {
            assertTrue(id, runCatching { manager.saveExternalTurn(turn(session(id))) }.isFailure)
        }
        assertFalse(ExternalSession.accepts(EngineType.CODEX, "ses_abc"))
        assertFalse(ExternalSession.accepts(EngineType.AGY, "native"))
        val outside = temp.newFolder("outside")
        val sentinel = File(outside, "keep.txt").apply { writeText("preserve") }
        val dir = File(brain, session().id).apply { mkdirs() }
        Files.createSymbolicLink(File(dir, ".system_generated").toPath(), outside.toPath())
        assertTrue(runCatching { manager.saveExternalTurn(turn()) }.isFailure)
        assertFalse(File(outside, "logs").exists())
        assertTrue(manager.deleteConversation(session().id))
        assertEquals("preserve", sentinel.readText())
        Files.createSymbolicLink(dir.toPath(), outside.toPath())
        assertFalse(manager.deleteConversation(session().id))
        assertTrue(runCatching { manager.saveExternalTurn(turn()) }.isFailure)
        assertTrue(manager.getConversations().isEmpty())
        Files.delete(dir.toPath())
    }
}
