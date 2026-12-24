package com.androidworkspace.service

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import com.androidworkspace.model.ChatMessage
import com.androidworkspace.runtime.PluginCliCache
import kotlinx.coroutines.runBlocking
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
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OpenCodeHistoryImportTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val source get() = File(app.filesDir, "alpine/root/.local/share/opencode/opencode.db")
    private val manager get() = ConversationManager(app)

    @Before fun reset() {
        AndroidTestRuntime.resetServices(app)
        source.parentFile!!.mkdirs()
    }

    private fun database(block: (SQLiteDatabase) -> Unit) {
        SQLiteDatabase.openOrCreateDatabase(source, null).use { db ->
            db.execSQL("CREATE TABLE session_v2 (id TEXT, directory TEXT, time_updated INTEGER, parent_id TEXT, time_archived INTEGER)")
            db.execSQL("CREATE TABLE session_message (id TEXT, session_id TEXT, type TEXT, seq INTEGER, data TEXT)")
            db.execSQL("CREATE TABLE session_part (message_id TEXT, session_id TEXT, ordinal INTEGER, type TEXT, data TEXT)")
            block(db)
        }
    }

    private fun SQLiteDatabase.addSession(
        id: String, directory: String = "/root/workspace", parent: String? = null, archived: Long? = null,
    ) {
        execSQL("INSERT INTO session_v2 VALUES (?,?,?,?,?)", arrayOf<Any?>(id, directory, 1700000000000L, parent, archived))
        for (idx in 1..2) {
            val prompt = "[Instruções de resposta]\nInstrução privada\n\n[Mensagem do usuário]\nPergunta $idx"
            execSQL("INSERT INTO session_message VALUES (?,?,'user',?,?)",
                arrayOf<Any?>("u$idx", id, idx * 2, JSONObject().put("text", prompt).toString()))
            execSQL("INSERT INTO session_message VALUES (?,?,'assistant',?,?)", arrayOf<Any?>("a$idx", id, idx * 2 + 1,
                """{"model":{"providerID":"opencode","id":"demo"},"time":{"created":2000,"completed":3500},"tokens":{"input":7,"output":4}}"""))
            execSQL("INSERT INTO session_part VALUES (?,?,0,'reasoning',?)",
                arrayOf<Any?>("a$idx", id, """{"text":"Raciocínio privado"}"""))
            execSQL("INSERT INTO session_part VALUES (?,?,1,'tool',?)",
                arrayOf<Any?>("a$idx", id, """{"tool":"bash","callID":"t$idx","state":{"status":"completed","output":"ok"}}"""))
            execSQL("INSERT INTO session_part VALUES (?,?,2,'text',?)",
                arrayOf<Any?>("a$idx", id, """{"text":"Resposta $idx"}"""))
        }
    }

    @Test fun importsOnlyRegisteredTopLevelHistoryOnceWithoutEditingTheDatabase() = runBlocking {
        database { db ->
            db.addSession("ses_old")
            db.addSession("ses_archived", archived = 1600000000000L)
            db.addSession("ses_child", parent = "ses_old")
            db.addSession("ses_unregistered", directory = "/outside")
            db.addSession("../unsafe")
        }
        val sha = PluginCliCache.sha256(source)
        val resumed = manager.getConversations().single()
        assertEquals("ses_old", resumed.id)
        assertEquals("Pergunta 1", resumed.title)
        assertEquals(1700000000000L, resumed.lastModified)
        assertEquals(File(app.filesDir, "home").absolutePath, resumed.workspacePath)
        val history = manager.loadConversationMessages(resumed.id)
        assertEquals(listOf("Pergunta 1", "Pergunta 2"), history.filterIsInstance<ChatMessage.User>().map { it.content })
        assertEquals(listOf("Resposta 1", "Resposta 2"), history.filterIsInstance<ChatMessage.Agent>().map { it.content })
        assertEquals(11, history.filterIsInstance<ChatMessage.Agent>().first().usage?.totalTokens)
        assertEquals("ok", history.filterIsInstance<ChatMessage.Tool>().last().toolCall.output)
        assertFalse(manager.exportTranscriptMarkdown(resumed.id).contains("privad"))
        assertEquals(6, manager.loadConversationMessages(resumed.id).size)
        assertTrue(manager.deleteConversation(resumed.id))
        assertTrue(manager.getConversations().isEmpty())
        assertEquals(sha, PluginCliCache.sha256(source))
    }

    @Test fun registeredProjectAliasCanBeContinuedAndDoesNotAbsorbOtherDirectories() = runBlocking {
        val project = File(app.filesDir, "home/workspaces/example").apply { mkdirs() }
        database {
            it.addSession("ses_project", "/root/workspace/workspaces/example")
            it.addSession("ses_unknown", "/root/workspace/workspaces/unknown")
            it.addSession("ses_nested", "/root/workspace/workspaces/example/other")
        }
        val sha = PluginCliCache.sha256(source)
        val chat = manager.getConversations().single()
        assertEquals("ses_project", chat.id)
        assertEquals(project.absolutePath, chat.workspacePath)
        val session = requireNotNull(manager.externalSession(chat.id))
        manager.saveExternalTurn(ExternalTurn(session, "Continue", "Pronto.", "opencode/demo", null, 1.0, emptyList()))
        assertEquals(listOf("Pergunta 1", "Pergunta 2", "Continue"),
            manager.loadConversationMessages(chat.id).filterIsInstance<ChatMessage.User>().map { it.content })
        assertEquals("Pergunta 1", manager.getConversations().single().title)
        assertEquals(sha, PluginCliCache.sha256(source))
    }

    @Test fun existingMirrorWinsOverNativeSession() = runBlocking {
        database { it.addSession("ses_existing") }
        val original = ExternalSession(EngineType.OPENCODE, "ses_existing", File(app.filesDir, "home").absolutePath)
        manager.saveExternalTurn(ExternalTurn(original, "Título original", "Resposta", "example", null, 1.0, emptyList()))
        assertEquals("Título original", manager.getConversations().single().title)
        assertEquals(2, manager.loadConversationMessages(original.id).size)
    }

    @Test fun corruptSourceIsNotDeletedOrRewritten() = runBlocking {
        source.writeText("not a database")
        assertTrue(manager.getConversations().isEmpty())
        assertEquals("not a database", source.readText())
    }

    @Test fun rejectsDatabaseSymlink() = runBlocking {
        database { it.addSession("ses_other") }
        val outside = File(app.filesDir, "other.db")
        assertTrue(source.renameTo(outside))
        Files.createSymbolicLink(source.toPath(), outside.toPath())
        assertTrue(manager.getConversations().isEmpty())
        assertTrue(outside.exists())
    }

    @Test fun twoTurnHistoryFromOpenCode25() = runBlocking {
        val fixture = System.getenv("AGY_TEST_OC_DATABASE")
        if (fixture != null) {
            // Optional database produced by two offline CLI turns, mounted at /root/workspace.
            File(fixture).copyTo(source)
        } else {
            database { it.addSession("ses_two_turns") }
        }
        val sha = PluginCliCache.sha256(source)
        val saved = manager.getConversations().single()
        val agents = manager.loadConversationMessages(saved.id).filterIsInstance<ChatMessage.Agent>()
        assertEquals(2, agents.size)
        assertEquals(22, agents.sumOf { it.usage?.totalTokens ?: 0 })
        assertEquals(sha, PluginCliCache.sha256(source))
    }
}
