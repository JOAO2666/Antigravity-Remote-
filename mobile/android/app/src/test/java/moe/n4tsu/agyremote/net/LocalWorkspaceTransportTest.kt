package moe.n4tsu.agyremote.net

import android.app.Application
import com.androidworkspace.chat.CodexStreamAdapter
import com.androidworkspace.chat.OpenCodeStreamAdapter
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolCall
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.ConversationManager
import com.androidworkspace.service.EngineType
import com.androidworkspace.service.ExternalSession
import com.androidworkspace.service.ExternalTurn
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "pt-rBR")
class LocalWorkspaceTransportTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun resetServices() = moe.n4tsu.agyremote.AndroidTestRuntime.resetServices(app)

    private fun <T> Result<T>.requireSuccess(): T = when (this) {
        is Result.Ok -> value
        is Result.Err -> error(error.toString())
    }

    @Test fun localHistoryNotifiesListsOpensAndResumesTheOriginalEngine() = runBlocking {
        val transport = LocalWorkspaceTransport(app)
        val manager = ConversationManager(app)
        val settings = AppSettings.getInstance(app)
        val home = File(app.filesDir, "home").apply { mkdirs() }
        val project = File(home, "workspaces/demo").apply { mkdirs() }
        val stream = StreamJsonManager.getInstance(app)
        val client = ConnectorClient(transport, LocalWorkspaceTransport.TICKET)
        val id = "ses_0abc123"
        val session = ExternalSession(EngineType.OPENCODE, id, home.absolutePath)
        val first = ExternalTurn(session, "Onde ficam as tarefas?", "Em Projetos.", "opencode/free",
            TokenUsage(3, 5, 1, 9), 1.5, listOf(ToolCall(toolName = "bash", output = "ok", isExecuting = false)))
        settings.setOpenCodeEffort("high")
        settings.setOpenCodeModel(first.model)
        settings.setActiveWorkspace(project.absolutePath)
        val changed = async(start = CoroutineStart.UNDISPATCHED) { transport.chatEvents.first() }
        manager.saveExternalTurn(first)
        val notification = withTimeout(3_000) { changed.await() }
        assertEquals("chats.changed", notification.getString("event"))
        assertEquals(id, notification.getString("chatId"))
        assertFalse(notification.getBoolean("deleted"))
        manager.saveExternalTurn(first.copy(prompt = "E agora?", response = "Pronto!", tools = emptyList()))
        val item = client.chats().requireSuccess().single()
        assertEquals(first.prompt, item.title)
        assertEquals(home.absolutePath, item.folder)
        val info = client.info().requireSuccess()
        assertEquals("Chat principal", info.folders.single { it.path == item.folder }.name)
        assertTrue(info.models.all { it.efforts.isEmpty() })
        assertTrue(transport.selectConversation(item.id))
        assertEquals(EngineType.OPENCODE, settings.selectedEngine.value)
        assertEquals(home.absolutePath, settings.activeWorkspace.value)
        assertEquals(id, stream.conversationId.value)
        val chat = client.open(item.id).requireSuccess()
        assertEquals(listOf(first.prompt, first.response, "E agora?", "Pronto!"), chat.messages.map { it.text })
        assertEquals("high", chat.options.effort)
        assertEquals(9, chat.messages[1].tokens!!.total)
        assertEquals(1.5, chat.messages[1].seconds!!, 0.01)
        assertEquals("done", chat.messages[1].steps.single().status)
        assertEquals(18L, chat.context!!.used)
        val args = OpenCodeStreamAdapter.buildRunArgs("Continuar", stream.conversationId.value, chat.options.model, chat.options.effort)
        assertTrue(args.windowed(2).contains(listOf("--session", id)))
        assertTrue(args.windowed(2).contains(listOf("--model", "opencode/free#high")))

        val thread = "019368ae-1ad1-70d7-9fb2-92b4cad3f871"
        manager.saveExternalTurn(first.copy(session = ExternalSession(EngineType.CODEX, thread, home.absolutePath), model = "gpt-5-codex"))
        assertTrue(transport.selectConversation(thread))
        assertEquals(EngineType.CODEX, settings.selectedEngine.value)
        assertTrue(CodexStreamAdapter.buildExecArgs("Continue", stream.conversationId.value)
            .windowed(2).contains(listOf("resume", thread)))
        assertEquals(9L, client.open(thread).requireSuccess().context!!.used)
        // A background read should report that conversation's usage without switching engines.
        assertEquals(18L, client.open(id).requireSuccess().context!!.used)
        assertEquals(thread, stream.conversationId.value)
        assertTrue(transport.selectConversation(id))
        assertEquals("high", client.open(id).requireSuccess().options.effort)
        assertTrue(manager.exportTranscriptMarkdown(id).contains("Pronto!"))
        assertTrue(transport.exportMarkdown(id)!!.contains("Pronto!"))
        val deleted = async(start = CoroutineStart.UNDISPATCHED) { transport.chatEvents.first() }
        assertTrue(transport.deleteConversation(id))
        assertNull(stream.conversationId.value)
        assertTrue(stream.messages.value.isEmpty())
        assertNull(transport.exportMarkdown(id))
        assertFalse(transport.deleteConversation(id))
        assertTrue(withTimeout(3_000) { deleted.await() }.getBoolean("deleted"))
        assertEquals(thread, client.chats().requireSuccess().single().id)
        transport.close()
    }

    @Test fun codexReadsItsOwnAlpineCatalogAndPreservesConfiguredModel() = runBlocking {
        val file = File(app.filesDir, "alpine/root/.codex/models_cache.json")
        file.parentFile!!.mkdirs()
        file.writeText("""{"models":[{"slug":"codex-latest","display_name":"Codex Latest"}]}""")
        val transport = LocalWorkspaceTransport(app)
        val client = ConnectorClient(transport, LocalWorkspaceTransport.TICKET)
        val settings = AppSettings.getInstance(app)
        settings.setSelectedEngine(EngineType.CODEX)
        settings.setCodexModel("custom-codex")
        val models = client.models(false).requireSuccess().models
        assertEquals(listOf("codex-latest", "custom-codex"), models.map { it.id })
        assertEquals(models, transport.cachedModels().models)
        transport.close()
    }

    @Test fun freeAndPaidVariantsPersistWithoutChangingAntigravityDefaults() = runBlocking {
        File(app.filesDir, "opencode_models_cache.json").writeText("""
            {"opencode":{"models":{
                "example-free":{"name":"Free","reasoning":true,"cost":{"input":0,"output":0}},
                "example-pro":{"name":"Pro","reasoning":true,"cost":{"input":1,"output":2}}
            }}}
        """.trimIndent())
        val transport = LocalWorkspaceTransport(app)
        val client = ConnectorClient(transport, LocalWorkspaceTransport.TICKET)
        val settings = AppSettings.getInstance(app)
        val original = settings.reasoningEffort.value
        settings.setSelectedEngine(EngineType.OPENCODE)
        val models = client.models(false).requireSuccess().models
        assertEquals(listOf("opencode/example-free", "opencode/example-pro"), models.map { it.id })
        for (model in models) {
            assertTrue(model.efforts.any { it.id == "xhigh" })
            client.setOption(null, "model", model.id)
            val selected = client.setOption(null, "effort", "xhigh").requireSuccess()
            assertEquals("xhigh", selected.effort)
            assertEquals("xhigh", AppSettings(app).openCodeEffort.value)
            assertEquals("${model.id}#xhigh", OpenCodeStreamAdapter.formatModelWithEffort(selected.model, selected.effort))
        }
        client.setOption(null, "effort", "unsupported")
        assertEquals("default", settings.openCodeEffort.value)
        assertEquals(original, settings.reasoningEffort.value)
        settings.setSelectedEngine(EngineType.AGY)
        assertTrue(client.models(false).requireSuccess().models.all { it.efforts.isEmpty() })
        assertNull(client.info().requireSuccess().defaults.effort)
        assertEquals(original, settings.reasoningEffort.value)
        transport.close()
    }
}
