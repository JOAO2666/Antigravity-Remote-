package moe.n4tsu.agyremote.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.androidworkspace.service.*
import com.androidworkspace.ui.settings.PluginsSheet
import com.androidworkspace.ui.settings.SettingsViewModel
import kotlinx.coroutines.runBlocking
import moe.n4tsu.agyremote.AndroidTestRuntime
import moe.n4tsu.agyremote.net.LocalWorkspaceTransport
import moe.n4tsu.agyremote.net.DemoConnector
import moe.n4tsu.agyremote.state.PairedDevice
import moe.n4tsu.agyremote.state.Store
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.chat.ZeroStateView
import moe.n4tsu.agyremote.ui.components.GlassModalHeader
import moe.n4tsu.agyremote.ui.sheets.AddSheet
import moe.n4tsu.agyremote.ui.sheets.ModelPickerSheet
import moe.n4tsu.agyremote.ui.sheets.SettingsSheet
import moe.n4tsu.agyremote.ui.sheets.SheetBar
import moe.n4tsu.agyremote.ui.theme.AppTheme
import moe.n4tsu.agyremote.ui.theme.ThemeSetting
import moe.n4tsu.agyremote.ui.workspace.ComposerState
import moe.n4tsu.agyremote.ui.workspace.WorkspaceScreen
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** Actual Compose screens with a local, offline fixture. Optional full-window PNGs for the README. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h800dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = compose.activity.application
    private lateinit var vm: WorkspaceViewModel

    private fun await(condition: () -> Boolean) {
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    private fun start(engine: EngineType = EngineType.AGY, withWorkspace: Boolean = true, sheet: @Composable () -> Unit = {}) {
        AndroidTestRuntime.resetServices(app)
        assertFalse(com.androidworkspace.service.SafUriUtils.hasAllFilesAccess(app))
        val settings = AppSettings.getInstance(app)
        settings.setAppLanguage("pt-BR")
        settings.setManualUserDisplayName("João Emanuel da Silva")
        settings.setSelectedEngine(engine)
        Store(app).homePromptIndex = 0
        File(app.filesDir, "home").mkdirs()
        if (engine == EngineType.OPENCODE) {
            File(app.filesDir, "opencode_models_cache.json").writeText("""
                {"opencode":{"models":{
                    "big-pickle":{"name":"Big Pickle","reasoning":true,"cost":{"input":0,"output":0}},
                    "gpt-5.4":{"name":"GPT-5.4","reasoning":true},
                    "claude-sonnet-4-6":{"name":"Claude Sonnet 4.6","reasoning":true},
                    "gemini-3-flash":{"name":"Gemini 3 Flash","reasoning":true},
                    "gpt-5.3-codex":{"name":"GPT-5.3 Codex","reasoning":true}
                }}}
            """.trimIndent())
            settings.setOpenCodeModel("opencode/big-pickle")
            settings.setOpenCodeEffort("high")
        }
        vm = ViewModelProvider(compose.activity, ViewModelProvider.AndroidViewModelFactory(app))[WorkspaceViewModel::class.java]
        assertSame(app, vm.getApplication<Application>())
        // Keep this local device in memory. No P2P ticket or hardware-backed key is needed.
        val base = LocalWorkspaceTransport.localDevice(app)
        val local = base.copy(osVersion = "${base.osVersion} • ${engine.displayName}")
        vm.javaClass.getDeclaredMethod("setDevices", List::class.java).apply { isAccessible = true }
            .invoke(vm, listOf(local))
        vm.enableLocalMode()
        await { vm.info != null }
        compose.setContent {
            AppTheme(ThemeSetting.DARK, languageCode = "pt-BR") {
                if (withWorkspace) WorkspaceScreen(vm)
                sheet()
            }
        }
        compose.waitForIdle()
    }

    private fun readWindow(window: Window): Bitmap {
        val view = window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var code: Int? = null
        PixelCopy.request(window, image, { code = it }, Handler(Looper.getMainLooper()))
        await { code != null }
        assertEquals(PixelCopy.SUCCESS, code)
        return image
    }

    private fun capture(name: String) {
        val dir = System.getenv("AGY_SCREENSHOT_DIR")?.let(::File) ?: return
        dir.mkdirs()
        compose.waitForIdle()
        val screen = readWindow(compose.activity.window)
        // Material renders a sheet in its own transparent Android window above the activity.
        ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.let {
            Canvas(screen).drawBitmap(readWindow(it), 0f, 0f, null)
        }
        assertEquals(1080, screen.width)
        assertEquals(2400, screen.height)
        File(dir, "$name.png").outputStream().use { output ->
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
    }

    @Test fun addMenuAt360dp() {
        start { AddSheet(vm, remember { ComposerState() }, onOpenTool = {}) {} }
        compose.onNodeWithText("Adicionar ao AGY").assertIsDisplayed()
        val labels = listOf("Diff Viewer", "Buscar Código", "Terminal Linux", "Tarefas (To-Do)",
            "Artefatos", "Projetos e Arquivos", "Swarm", "Logs da Sessão")
        val bounds = labels.map {
            compose.onNodeWithContentDescription(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        for (row in bounds.chunked(4)) {
            assertEquals(1, row.map { it.center.y }.distinct().size)
            assertTrue(row.zipWithNext().all { (left, right) -> left.right < right.left })
        }
        assertEquals(bounds.take(4).map { it.center.x }, bounds.drop(4).map { it.center.x })
        assertTrue(bounds[0].bottom < bounds[4].top)
        capture("02-adicionar")
    }

    @Test fun largeTextUsesTwoScrollableColumnsAndKeepsToolActionsReachable() {
        var opened: String? = null
        start {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                AddSheet(vm, remember { ComposerState() }, onOpenTool = { opened = it }) {}
            }
        }
        val actions = listOf("Diff Viewer", "Buscar Código", "Terminal Linux", "Tarefas (To-Do)",
            "Artefatos", "Projetos e Arquivos", "Swarm", "Logs da Sessão")
        for ((a, b) in actions.chunked(2)) {
            val left = compose.onNodeWithContentDescription(a).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val right = compose.onNodeWithContentDescription(b).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$a / $b", left.right < right.left && left.center.y == right.center.y)
        }
        compose.onNodeWithContentDescription("Logs da Sessão").performClick()
        compose.waitForIdle()
        assertEquals("logs", opened)
    }

    @Test fun antigravityHasNoEffortPicker() {
        start { ModelPickerSheet(vm) {} }
        compose.onNodeWithText("Selecionar modelo").assertIsDisplayed()
        compose.onNodeWithText("Esforço").assertDoesNotExist()
        capture("03-modelos-antigravity")
    }

    @Test fun openCodeEffortPickerAndPersistence() {
        start(EngineType.OPENCODE) { ModelPickerSheet(vm) {} }
        compose.onNodeWithText("Selecionar modelo").assertIsDisplayed()
        compose.onNodeWithText("Esforço").assertIsDisplayed()
        assertEquals(5, vm.models.size)
        assertEquals("high", vm.selectedEffort?.id)
        capture("04-modelos-opencode")
        compose.onNodeWithText("Esforço").performClick()
        compose.onNodeWithText("Médio").assertIsDisplayed()
        capture("05-esforco-opencode")
        compose.onNodeWithText("Médio").performClick()
        assertEquals("medium", vm.selectedEffort?.id)
        assertEquals("medium", AppSettings(app).openCodeEffort.value)
    }

    @Test fun remoteAntigravityCannotAdoptAnOpenCodeVariantEvenWhenAdvertisingEfforts() {
        start(EngineType.OPENCODE) { ModelPickerSheet(vm) {} }
        compose.onNodeWithText("Esforço").assertIsDisplayed()
        val local = requireNotNull(vm.selectedDevice)
        val remote = PairedDevice(DemoConnector.TICKET, DemoConnector.ENDPOINT_ID, DemoConnector.COMPUTER_NAME, "Mac16,10", osVersion = "macOS 26.1")
        compose.runOnIdle {
            vm.javaClass.getDeclaredMethod("setDevices", List::class.java).apply { isAccessible = true }
                .invoke(vm, listOf(local, remote))
            vm.selectDevice(remote.id)
        }
        await { vm.selectedDevice?.id == remote.id && vm.models.any { it.id == "neon-4" } }
        assertTrue(vm.models.any { it.efforts.isNotEmpty() })
        compose.onNodeWithText("Esforço").assertDoesNotExist()
        assertNull(vm.selectedEffort)
        assertNull(vm.options.effort)
        compose.runOnIdle { vm.selectDevice(local.id) }
        await { vm.isLocalSelected && vm.selectedEffort?.id == "high" }
        compose.onNodeWithText("Esforço").assertIsDisplayed()
    }

    @Test fun onlyDrawerShowsNewOpenCodeChat() {
        start(EngineType.OPENCODE)
        val title = "Revisar os testes do projeto"
        val session = ExternalSession(EngineType.OPENCODE, "ses_demo", File(app.filesDir, "home").absolutePath)
        runBlocking {
            ConversationManager(app).saveExternalTurn(ExternalTurn(session, title, "Vamos começar.", "opencode/big-pickle", null, 2.0, emptyList()))
        }
        await { vm.chats.any { it.title == title } }
        compose.onNodeWithText("João Emanuel", substring = true).assertIsDisplayed()
        compose.onNodeWithText("da Silva", substring = true).assertDoesNotExist()
        compose.onNodeWithText(title).assertDoesNotExist()
        capture("01-home")
        val home = vm.folders.single { it.name == "Chat principal" }
        compose.runOnIdle {
            if (!vm.folderIsOpen(home)) vm.toggleFolder(home)
            vm.showSidebar()
        }
        compose.onNodeWithText(title).assertIsDisplayed()
        capture("06-historico")
        compose.onNodeWithText(title).performClick()
        await { vm.currentChatId == session.id && !vm.loadingChat }
        compose.onNodeWithText("Vamos começar.").assertIsDisplayed()
        compose.runOnIdle { vm.draft = "Meu rascunho" }
        compose.onNodeWithContentDescription("Citar").performClick()
        compose.runOnIdle {
            assertEquals("Meu rascunho", vm.draft)
            assertEquals("Vamos começar.", vm.quote)
        }
        capture("12-citacao")
        compose.onNodeWithContentDescription("Remover citação").performClick()
        compose.runOnIdle {
            assertNull(vm.quote)
            assertEquals("Meu rascunho", vm.draft)
            vm.draft = ""
        }
        compose.runOnIdle { vm.showSidebar() }
        val entry = hasText(title) and hasClickAction()
        compose.onNode(entry).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        compose.onNodeWithText("Exportar Markdown").assertIsDisplayed()
        val exported = File(app.cacheDir, "conversation.md")
        compose.runOnIdle { vm.exportLocalChat(vm.currentChat!!, android.net.Uri.fromFile(exported)) }
        await { exported.isFile && exported.readText().contains("Vamos começar.") }
        assertTrue(exported.readText().contains(title))
        compose.onNodeWithText("Excluir").performClick()
        compose.onNodeWithText("Excluir conversa?").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        assertEquals(session.id, vm.currentChatId)
        compose.onNode(entry).performTouchInput { longClick() }
        compose.onNodeWithText("Excluir").performClick()
        compose.onNodeWithText("Excluir").performClick()
        await { vm.currentChatId == null && vm.chats.none { it.id == session.id } }
        assertTrue(runBlocking { ConversationManager(app).getConversations().isEmpty() })
    }

    @Test fun shortGreetingStaysInsideTheAreaAboveTheKeyboard() {
        val font = mutableStateOf(1f)
        val height = mutableStateOf(160)
        start(withWorkspace = false) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font.value)) {
                ZeroStateView(vm, draftEmpty = true, onProject = {}, keyboardUp = true,
                    modifier = Modifier.width(320.dp).height(height.value.dp).testTag("above-keyboard"))
            }
        }
        for (size in listOf(160, 120)) for (scale in listOf(1f, 1.3f, 2f)) {
            compose.runOnIdle { font.value = scale; height.value = size }
            val box = compose.onNodeWithTag("above-keyboard").fetchSemanticsNode().boundsInRoot
            val label = compose.onNodeWithText("João Emanuel", substring = true).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue("$size dp / $scale / $label | $box", label.top >= box.top && label.bottom < box.bottom)
            compose.onNodeWithText("da Silva", substring = true).assertDoesNotExist()
        }
    }

    @Test fun settingsAndEcosystem() {
        start { SettingsSheet(vm, {}, {}, onOpenTool = {}) }
        compose.onNodeWithText("Ajustes").assertIsDisplayed()
        capture("07-ajustes")
        compose.onNodeWithText("Ecossistema").performClick()
        compose.onNodeWithText("Ecossistema").assertIsDisplayed()
        capture("08-ecossistema")
        compose.onNodeWithText("Plugins e Marketplaces").performClick()
        compose.onNodeWithText("Google Drive").assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Ecossistema").assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Ajustes").assertIsDisplayed()
    }

    @Test fun nestedSettingsKeepTheirParentAndUseNativeNotifications() {
        start(EngineType.CODEX) { SettingsSheet(vm, {}, {}, onOpenTool = {}) }
        fun tap(name: String) = compose.onNodeWithText(name).performScrollTo().performClick()
        fun back() = compose.onNodeWithContentDescription("Voltar").performClick()
        tap("Modelo")
        compose.onNodeWithText("Selecionar modelo").assertIsDisplayed()
        tap("Esforço")
        compose.onNodeWithText("Médio").assertIsDisplayed()
        capture("13-esforco-codex")
        compose.onNodeWithText("Médio").performClick()
        assertEquals("medium", vm.appSettings.codexEffort.value)
        back()
        compose.onNodeWithText("Selecionar modelo").assertIsDisplayed()
        back()
        tap("Ambiente Local")
        tap("Diagnósticos")
        compose.onNodeWithText("Diagnósticos").assertIsDisplayed()
        back()
        compose.onNodeWithText("Ambiente Local").assertIsDisplayed()
        back()
        compose.onNodeWithText("Ajustes").assertIsDisplayed()
        compose.onNodeWithText("Ecossistema").performTouchInput { swipeUp() }
        tap("Versão")
        compose.onNodeWithText("Como nasceu o AGY").assertIsDisplayed()
        capture("11-sobre")
        compose.onNodeWithText("Android Workspace").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Antigravity AGY Remote").performScrollTo().assertIsDisplayed()
        back()
        compose.onNodeWithText("Ajustes").assertIsDisplayed()
    }

    @Test fun formulaInAListKeepsItsCopyActionAndWorksInTables() {
        start(withWorkspace = false) {
            moe.n4tsu.agyremote.ui.chat.MarkdownView("""
                ## Centro de massa
                - y_cm = (m·1,25 + 0,5m·0,400) / 1,5m = 0,967 m

                | Pedra | Posição |
                | --- | --- |
                | 1 | \(y_1 = 1{,}25\) |

                > Use \(g=10\) para a gravidade.
            """.trimIndent())
        }
        compose.onNodeWithText("Centro de massa").assertIsDisplayed()
        compose.onNodeWithContentDescription("Copiar LaTeX").assertIsDisplayed()
        compose.onNodeWithText("Posição").assertIsDisplayed()
    }

    @Test fun localNotificationCanBeEnabledAndPostedWithoutFirebase() {
        start(withWorkspace = false)
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val alerts = moe.n4tsu.agyremote.push.Notifications
        alerts.createChannels(app)
        compose.runOnIdle {
            vm.requestNotifications(true)
            assertTrue(vm.showNotificationExplainer)
            vm.confirmNotificationsTapped()
            assertTrue(vm.notificationPermissionRequest)
            vm.confirmNotifications(true)
            assertTrue(vm.notificationsEnabled)
        }
        val alert = moe.n4tsu.agyremote.push.PushMessage("turn_complete", "test-id", null,
            "AGY", "Resposta pronta", "local")
        alerts.post(app, alert, "local")
        val posted = nm.activeNotifications.single { it.tag == "test-id" }
        assertEquals(alerts.CHANNEL_FINISHED, posted.notification.channelId)
        assertNotNull(posted.notification.contentIntent)
        alerts.cancel(app, "test-id")
        assertTrue(nm.activeNotifications.none { it.tag == "test-id" })
    }

    @Test fun connectorsSetupClosesBackToConnectors() {
        start { moe.n4tsu.agyremote.ui.sheets.ComputerPickerSheet(vm, {}, {}) }
        compose.onNodeWithText("Configurar Ambiente Local").performClick()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Conectores").assertIsDisplayed()
    }

    @Test fun pluginsMarketplace() {
        start { PluginsSheet(ViewModelProvider(compose.activity, ViewModelProvider.AndroidViewModelFactory(app))[SettingsViewModel::class.java]) {} }
        compose.onNodeWithText("Google Drive").assertIsDisplayed()
        capture("09-plugins-marketplace")
    }

    @Test fun gmailOffersDesktopAuthorizationWithoutStartingALogin() {
        var imported = false
        start(withWorkspace = false) {
            com.androidworkspace.ui.settings.GmailLoginDialog(onDismiss = {}) { imported = true }
        }
        compose.onNodeWithText("Conectar Gmail").assertIsDisplayed()
        compose.onNodeWithText("403 restricted_client", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Importar JSON").assertIsDisplayed()
        compose.onNodeWithText("Permitir também enviar e alterar mensagens").performClick()
        assertFalse(imported)
    }

    @Test fun cameraUsesTheManifestProviderAndDecodesRealPixels() {
        val file = moe.n4tsu.agyremote.ui.workspace.cameraFile(app)
        try {
            val uri = moe.n4tsu.agyremote.ui.workspace.cameraUri(app, file)
            assertEquals("content", uri.scheme)
            assertEquals(app.packageName + ".fileprovider", uri.authority)
            val bitmap = Bitmap.createBitmap(72, 64, Bitmap.Config.ARGB_8888)
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            val photo = moe.n4tsu.agyremote.ui.workspace.readPhoto(app, uri)
            assertTrue(photo.isSendable)
            assertEquals("image/jpeg", photo.mime)
            assertFalse(photo.json().getString("data").isBlank())
        } finally { file.delete() }
    }

    @Test fun connectorsKeepTitleClearAndSwitchModelsImmediately() {
        start(EngineType.OPENCODE) {
            moe.n4tsu.agyremote.ui.sheets.ComputerPickerSheet(vm, {}, {})
        }
        val title = compose.onNodeWithText("Conectores").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val done = compose.onNodeWithText("Concluído").fetchSemanticsNode().boundsInRoot
        assertTrue(title.right < done.left)
        compose.onNodeWithText("Este Dispositivo (Local)").performClick()
        compose.onNodeWithText("Antigravity").assertIsDisplayed()
        capture("10-conectores")
        compose.onNodeWithText("Codex").performClick()
        compose.runOnIdle {
            assertEquals(EngineType.CODEX, vm.appSettings.selectedEngine.value)
            assertTrue(vm.models.any { it.id == "gpt-5-codex" })
            assertTrue(vm.availableEfforts.any { it.id == "high" })
            vm.selectEffort("low")
            assertEquals("low", vm.appSettings.codexEffort.value)
            vm.selectLocalEngine(EngineType.AGY)
            assertTrue(vm.availableEfforts.isEmpty())
            assertFalse(vm.models.any { it.id.startsWith("opencode/") })
            vm.selectLocalEngine(EngineType.OPENCODE)
            assertEquals("opencode/big-pickle", vm.selectedModelId)
            assertEquals("high", vm.selectedEffort?.id)
        }
        await { !vm.modelsLoading }
        assertEquals("opencode/big-pickle", vm.selectedModelId)
    }

    @Test fun modeDragCommitsOnlyOnReleaseAndCancelIsSafe() {
        val chosen = mutableListOf<String>()
        val modes = listOf("default", "edit", "auto", "plan", "turbo").map {
            moe.n4tsu.agyremote.net.Mode(it, it, null)
        }
        start(withWorkspace = false) {
            moe.n4tsu.agyremote.ui.chat.ModePill(modes, "default", { chosen.add(it) }, Modifier.testTag("modes"))
        }
        val node = compose.onNodeWithTag("modes")
        node.performTouchInput { down(centerLeft); moveTo(centerRight); cancel() }
        compose.runOnIdle { assertTrue(chosen.isEmpty()) }
        node.performTouchInput { down(centerLeft); moveTo(center); moveTo(centerRight); up() }
        compose.runOnIdle { assertEquals(listOf("turbo"), chosen) }
    }

    @Test fun modalTitlesReserveSpaceForTheDoneAction() {
        val scale = mutableStateOf(1f)
        val width = mutableStateOf(360)
        val titles = listOf("Adicionar ao AGY", "Selecionar modelo", "Preferências de notificações do dispositivo")
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale.value)) {
                AppTheme(ThemeSetting.LIGHT, languageCode = "pt-BR") {
                    Column(Modifier.width(width.value.dp)) {
                        SheetBar(titles[0], onDone = {})
                        SheetBar(titles[1], onBack = {}, onDone = {})
                        GlassModalHeader(titles[2], onDone = {})
                    }
                }
            }
        }
        for (dp in listOf(360, 320, 280)) for (factor in listOf(1f, 1.3f, 1.6f, 2f)) {
            compose.runOnIdle { width.value = dp; scale.value = factor }
            val actions = compose.onAllNodes(hasText("Concluído") or hasContentDescription("Concluído")).fetchSemanticsNodes()
            assertEquals(titles.size, actions.size)
            titles.forEachIndexed { i, text ->
                val title = compose.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val button = actions[i].boundsInRoot
                assertTrue("$dp dp / $factor / $text: $title | $button", title.right < button.left)
            }
        }
    }
}
