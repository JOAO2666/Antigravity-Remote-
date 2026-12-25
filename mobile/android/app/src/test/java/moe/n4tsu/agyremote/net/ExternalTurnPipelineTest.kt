package moe.n4tsu.agyremote.net

import android.app.Application
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.runtime.OpenCodeInstallManager
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.ConversationManager
import com.androidworkspace.service.EngineType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.n4tsu.agyremote.AndroidTestRuntime
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/**
 * Exercise the real command builder, stdout parser, stream lifecycle, storage and transport.
 * Only the process at the PRoot boundary is a fixture. It returns recorded-format events
 * without requiring an ARM64 host, external service, account, or real user data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "pt-rBR")
class ExternalTurnPipelineTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val home get() = File(app.filesDir, "home")
    private val argsFile get() = File(app.filesDir, "argv.txt")

    @Before fun installFixtures() {
        AndroidTestRuntime.resetServices(app)
        home.mkdirs()
        val alpine = File(app.filesDir, "alpine")
        val magic = ByteArray(20).apply {
            byteArrayOf(127, 69, 76, 70, 2, 1).copyInto(this)
            this[18] = 183.toByte()
        }
        for (name in listOf("bin/sh", "bin/busybox", "usr/local/bin/opencode", "usr/local/bin/codex")) {
            val file = File(alpine, name)
            file.parentFile!!.mkdirs()
            RandomAccessFile(file, "rw").use {
                it.write(magic)
                if (name.endsWith("opencode")) it.setLength(OpenCodeInstallManager.MIN_OPENCODE_BINARY_SIZE)
            }
        }
    }

    private fun installScript(events: String) {
        val executable = File(app.applicationInfo.nativeLibraryDir, "libproot.so")
        executable.writeText("#!/bin/sh\nprintf '%s\\n' \"\$@\" > '${argsFile.absolutePath}'\n/bin/cat <<'END'\n$events\nEND\n")
        assertTrue(executable.setExecutable(true, true))
    }

    private fun turn(transport: LocalWorkspaceTransport, prompt: String, id: String? = null): List<JSONObject> {
        val events = mutableListOf<JSONObject>()
        val params = JSONObject().put("text", prompt).put("chatId", id)
        val result = transport.stream(LocalWorkspaceTransport.TICKET, prompt, "turn.start", params, events::add)
        assertEquals(events.toString(), 0, result)
        assertEquals(events.toString(), "turn.finished", events.last().optString("event"))
        return events
    }

    @Test(timeout = 30_000) fun openCodePersistsQuickMultiStepTurnAndResumesAfterRestart() = runBlocking {
        val settings = AppSettings.getInstance(app)
        settings.setSelectedEngine(EngineType.OPENCODE)
        settings.setOpenCodeModel("opencode/big-pickle")
        settings.setOpenCodeEffort("high")
        val transport = LocalWorkspaceTransport(app)
        val manager = ConversationManager(app)
        val id = "ses_example"
        installScript("""
            {"type":"step_start","sessionID":"$id","part":{"id":"s1"}}
            {"type":"text","sessionID":"$id","part":{"id":"p1","text":"Verificando."}}
            {"type":"tool_use","sessionID":"$id","part":{"callID":"c1","tool":"bash","state":{"status":"completed","input":{"command":"pwd"},"output":"home"}}}
            {"type":"step_finish","sessionID":"$id","part":{"reason":"tool-calls","tokens":{"input":10,"output":3,"total":13}}}
            {"type":"step_start","sessionID":"$id","part":{"id":"s2"}}
            {"type":"text","sessionID":"$id","part":{"id":"p2","text":"Tudo certo."}}
            {"type":"step_finish","sessionID":"$id","part":{"reason":"stop","tokens":{"input":12,"output":5,"total":17}}}
        """.trimIndent())
        val changed = async(start = CoroutineStart.UNDISPATCHED) { transport.chatEvents.first() }
        val prompt = "O projeto está pronto?"
        val events = turn(transport, prompt)
        assertEquals(id, events.single { it.optString("event") == "turn.chat" }.optString("chatId"))
        assertEquals("Verificando.\n\nTudo certo.", events.filter { it.optString("event") == "turn.text" }
            .joinToString("") { it.getString("text") })
        assertEquals(id, withTimeout(3_000) { changed.await() }.getString("chatId"))
        assertEquals(prompt, manager.getConversations().single().title)
        assertEquals(30, events.last().getJSONObject("usage").getInt("total_tokens"))
        assertFalse(argsFile.readLines().contains("--session"))
        transport.close()

        // A new stream manager has no in-memory ID, messages or usage from the previous process.
        AndroidTestRuntime.resetServices(app)
        val resumed = LocalWorkspaceTransport(app)
        resumed.selectConversation(id)
        assertEquals(id, StreamJsonManager.getInstance(app).conversationId.value)
        installScript("""
            {"type":"text","sessionID":"$id","part":{"id":"p3","text":"Feito."}}
            {"type":"step_finish","sessionID":"$id","part":{"reason":"stop","tokens":{"input":2,"output":1,"total":3}}}
        """.trimIndent())
        turn(resumed, "Continue.", id)
        val pairs = argsFile.readLines().windowed(2)
        assertTrue(pairs.contains(listOf("--model", "opencode/big-pickle#high")))
        assertTrue(pairs.contains(listOf("--session", id)))
        val disk = LocalWorkspaceTransport(app)
        StreamJsonManager.getInstance(app).resetConversationSession()
        val chat = (ConnectorClient(disk, LocalWorkspaceTransport.TICKET).open(id) as Result.Ok).value
        assertEquals(listOf(prompt, "Verificando.\n\nTudo certo.", "Continue.", "Feito."), chat.messages.map { it.text })
        assertEquals("done", chat.messages[1].steps.single().status)
        assertEquals(33L, chat.context!!.used)
        assertTrue(manager.exportTranscriptMarkdown(id).contains("Feito."))
        resumed.close()
        disk.close()
    }

    @Test(timeout = 30_000) fun failedOrEmptyResponseWithoutIdNeverCreatesAPhantomChat() = runBlocking {
        AppSettings.getInstance(app).setSelectedEngine(EngineType.OPENCODE)
        val transport = LocalWorkspaceTransport(app)
        for (input in listOf("""{"type":"error","error":{"message":"Conta desconectada"}}""", "invalid output")) {
            installScript(input)
            val events = mutableListOf<JSONObject>()
            transport.stream(LocalWorkspaceTransport.TICKET, "request", "turn.start",
                JSONObject().put("text", "Olá"), events::add)
            assertEquals(events.toString(), "turn.failed", events.last().optString("event"))
            assertTrue(events.none { it.optString("event") == "turn.chat" })
            assertTrue(ConversationManager(app).getConversations().isEmpty())
        }
        transport.close()
    }

    @Test(timeout = 30_000) fun toolOnlyResponseKeepsStepsAndUsageOnDisk() = runBlocking {
        AppSettings.getInstance(app).setSelectedEngine(EngineType.OPENCODE)
        val transport = LocalWorkspaceTransport(app)
        val id = "ses_toolonly"
        installScript("""
            {"type":"tool_use","sessionID":"$id","part":{"callID":"c1","tool":"bash","state":{"status":"completed","input":{"command":"pwd"},"output":"home"}}}
            {"type":"step_finish","sessionID":"$id","part":{"reason":"stop","tokens":{"input":10,"output":3,"total":13}}}
        """.trimIndent())
        val events = turn(transport, "Qual é a pasta atual?")
        assertEquals(13, events.last().getJSONObject("usage").getInt("total_tokens"))
        StreamJsonManager.getInstance(app).resetConversationSession()
        val chat = (ConnectorClient(transport, LocalWorkspaceTransport.TICKET).open(id) as Result.Ok).value
        assertEquals("done", chat.messages.last().steps.single().status)
        assertEquals(13, chat.messages.last().tokens!!.total)
        assertEquals(13L, chat.context!!.used)
        transport.close()
    }

    @Test(timeout = 30_000) fun cannotRedirectAResumedSessionToADifferentOrMissingProject() = runBlocking {
        AppSettings.getInstance(app).setSelectedEngine(EngineType.OPENCODE)
        val transport = LocalWorkspaceTransport(app)
        val project = File(home, "workspaces/demo").apply { mkdirs() }
        val id = "ses_registered"
        installScript("""{"type":"text","sessionID":"$id","part":{"id":"p1","text":"Tudo certo."}}""")
        fun request(chat: String?, path: String): JSONObject {
            val events = mutableListOf<JSONObject>()
            val params = JSONObject().put("text", "Revisar").put("chatId", chat).put("folder", path)
            transport.stream(LocalWorkspaceTransport.TICKET, "request", "turn.start", params, events::add)
            return events.last()
        }
        assertEquals("turn.finished", request(null, project.path).getString("event"))
        StreamJsonManager.getInstance(app).resetConversationSession()
        assertEquals("turn.finished", request(id, home.path).getString("event"))
        assertEquals(project.path, AppSettings.getInstance(app).activeWorkspace.value)
        assertTrue(argsFile.readLines().windowed(2).contains(listOf("--session", id)))
        assertTrue(project.renameTo(File(home, "hidden")))
        assertTrue(argsFile.delete())
        val failure = request(id, home.path)
        assertEquals("turn.failed", failure.optString("event"))
        assertEquals("local_workspace_missing", failure.getJSONObject("error").getString("code"))
        assertFalse(argsFile.exists())
        assertEquals(4, ConversationManager(app).loadConversationMessages(id).size)
        transport.close()
    }

    @Test(timeout = 30_000) fun codexAccountQuotaReachesThePlanGauge() {
        val settings = AppSettings.getInstance(app)
        settings.setSelectedEngine(EngineType.CODEX)
        val transport = LocalWorkspaceTransport(app)
        fun read() = Limits.from(transport.request(LocalWorkspaceTransport.TICKET, "limits.get", JSONObject(), 4000))
        assertTrue(read().limits.isEmpty())
        val auth = com.androidworkspace.runtime.CodexAuthManager(app).getAuthFile()
        auth.parentFile!!.mkdirs()
        auth.writeText("""{"tokens":{"access_token":"offline-fixture"}}""")
        val executable = File(app.applicationInfo.nativeLibraryDir, "libproot.so")
        executable.writeText("""
            #!/bin/sh
            printf '%s\n' "${'$'}@" > '${argsFile.absolutePath}'
            read init
            echo '{"id":1,"result":{}}'
            read ready
            read query
            echo '{"id":2,"result":{"rateLimits":{"primary":{"usedPercent":18,"windowDurationMins":300},"secondary":{"usedPercent":41,"windowDurationMins":10080}}}}'
        """.trimIndent())
        assertTrue(executable.setExecutable(true, true))
        val result = read()
        assertEquals(result.error, 2, result.limits.size)
        assertEquals(59.0, result.forModel("gpt-5-codex", null)!!.remaining, 0.0)
        assertTrue("app-server" in argsFile.readLines())
        assertFalse("exec" in argsFile.readLines())
        auth.writeText("""{"OPENAI_API_KEY":"offline-fixture"}""")
        val api = read()
        assertTrue(api.limits.isEmpty())
        assertTrue(api.error.orEmpty().contains("API"))
        transport.close()
    }

    @Test(timeout = 30_000) fun codexWritesItsThreadIdAndExecutesResume() = runBlocking {
        val settings = AppSettings.getInstance(app)
        settings.setSelectedEngine(EngineType.CODEX)
        com.androidworkspace.runtime.CodexAuthManager(app).getAuthFile().apply {
            parentFile!!.mkdirs()
            writeText("""{"tokens":{"access_token":"offline-fixture"}}""")
        }
        val transport = LocalWorkspaceTransport(app)
        transport.applyOption("model", "gpt-5-codex")
        transport.applyOption("effort", "high")
        val thread = "019368ae-1ad1-70d7-9fb2-92b4cad3f871"
        installScript("""
            {"type":"thread.started","thread_id":"$thread"}
            {"type":"item.completed","item":{"id":"msg_1","type":"agent_message","text":"Resposta."}}
            {"type":"turn.completed","usage":{"input_tokens":5,"output_tokens":2}}
        """.trimIndent())
        turn(transport, "Pergunta.")
        val manager = ConversationManager(app)
        assertEquals(thread, manager.getConversations().single().id)
        assertEquals(EngineType.CODEX, manager.externalSession(thread)!!.engine)
        StreamJsonManager.getInstance(app).resetConversationSession()
        turn(transport, "Continue.", thread)
        assertTrue(argsFile.readLines().windowed(2).contains(listOf("resume", thread)))
        assertTrue(argsFile.readLines().windowed(2).contains(listOf("-c", "model_reasoning_effort=\"high\"")))
        assertEquals(4, manager.loadConversationMessages(thread).size)
        transport.close()
    }
}
