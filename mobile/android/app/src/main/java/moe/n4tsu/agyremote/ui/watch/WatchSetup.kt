package moe.n4tsu.agyremote.ui.watch

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.androidworkspace.runtime.AlpineInstallState
import com.androidworkspace.runtime.CodexInstallState
import com.androidworkspace.runtime.OpenCodeInstallState
import com.androidworkspace.service.EngineType
import com.androidworkspace.ui.setup.SetupStage
import com.androidworkspace.ui.setup.SetupViewModel
import moe.n4tsu.agyremote.state.WorkspaceViewModel

@Composable
internal fun WatchSetup(vm: WorkspaceViewModel, back: () -> Unit, done: () -> Unit) {
    val setup: SetupViewModel = viewModel()
    val stage by setup.currentStage.collectAsState()
    val engine by setup.selectedEngine.collectAsState()
    val alpine by setup.alpineInstallState.collectAsState()
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        setup.syncStageOnEntry(allowReconfigure = true)
        ready = true
    }
    if (!ready) {
        Page("Ambiente local", back) { Label("Verificando…") }
        return
    }
    val previous = if (stage == SetupStage.AUTH_LOGIN) setup::backToEngineSelect else back
    BackHandler(stage == SetupStage.AUTH_LOGIN) { previous() }
    key(stage) {
        Page(if (stage == SetupStage.AUTH_LOGIN) engine.displayName else "Ambiente local", previous) {
            when (stage) {
                SetupStage.ALPINE_SETUP -> {
                    Label("Use Wi-Fi e mantenha o relógio carregando. O Linux e os motores ocupam espaço no armazenamento.", Muted)
                    when (val state = alpine) {
                        AlpineInstallState.NotInstalled -> Action("Instalar Linux", selected = true) { setup.startAlpineInstall() }
                        is AlpineInstallState.Downloading -> Label("Baixando Linux…", Mint)
                        is AlpineInstallState.Extracting -> Label("Extraindo…", Mint)
                        AlpineInstallState.Configuring -> Label("Configurando…", Mint)
                        AlpineInstallState.Ready -> Action("Continuar", selected = true) { setup.completeSetupFromAlpine() }
                        is AlpineInstallState.Error -> {
                            Label(state.message)
                            Action("Tentar de novo") { setup.startAlpineInstall() }
                        }
                    }
                }
                SetupStage.ENGINE_SELECT -> {
                    val agyBusy by setup.isDownloadingEngine.collectAsState()
                    val codex by setup.codexInstallState.collectAsState()
                    val oc by setup.openCodeInstallState.collectAsState()
                    val error by setup.engineDownloadError.collectAsState()
                    val busy = agyBusy || codex is CodexInstallState.Downloading || codex is CodexInstallState.Extracting ||
                        oc is OpenCodeInstallState.Downloading || oc is OpenCodeInstallState.Extracting
                    EngineType.entries.forEach { e ->
                        Action(e.displayName, selected = engine == e, enabled = !busy) { setup.selectSetupEngine(e) }
                    }
                    val installed = remember(engine, busy) { vm.localTransport.isEngineReady(engine) }
                    Action(if (busy) "Instalando…" else if (installed) "Continuar" else "Instalar", selected = true, enabled = !busy) {
                        if (installed) setup.continueFromEngineSelect() else setup.installEngine(engine)
                    }
                    val problem = when (engine) {
                        EngineType.AGY -> error
                        EngineType.CODEX -> (codex as? CodexInstallState.Error)?.message
                        EngineType.OPENCODE -> (oc as? OpenCodeInstallState.Error)?.message
                    }
                    problem?.let { Label(it) }
                }
                SetupStage.AUTH_LOGIN -> WatchLogin(setup, engine)
                SetupStage.BATTERY_OPTIMIZATION, SetupStage.COMPLETED -> {
                    Label(engine.displayName, Mint, bold = true)
                    Action("Abrir chat", selected = true) {
                        setup.completeSetup()
                        if (vm.selectLocalEngine(engine)) {
                            vm.newChat(null)
                            done()
                        }
                    }
                    Action("Trocar motor") { setup.backToEngineSelect() }
                }
            }
        }
    }
}

@Composable
private fun WatchLogin(setup: SetupViewModel, engine: EngineType) {
    // Never put credentials in saved instance state.
    var secret by remember(engine) { mutableStateOf("") }
    var problem by remember(engine) { mutableStateOf<String?>(null) }
    if (engine == EngineType.AGY) {
        val auth by setup.authEvent.collectAsState()
        val error by setup.loginError.collectAsState()
        val generating by setup.isGeneratingAuth.collectAsState()
        val submitting by setup.isSubmittingCode.collectAsState()
        auth?.let { event ->
            Action("Login Google", selected = true) {
                runCatching { setup.openBrowser(event.url) }.onFailure { problem = "Navegador indisponível." }
            }
        }
        Entry(secret, "Código de acesso", secret = true) { secret = it }
        Action("Entrar", enabled = secret.isNotBlank() && !submitting) {
            setup.submitAuthCode(secret.trim()) { secret = "" }
        }
        Action(if (generating) "Aguarde…" else "Novo código", enabled = !generating && !submitting) { setup.retryAuthGeneration() }
        error?.let { Label(it) }
    } else {
        var provider by remember { mutableStateOf("opencode") }
        if (engine == EngineType.OPENCODE) {
            Action("Modelos gratuitos", selected = true) { setup.skipAuthToBatteryOptimization() }
            Label("Provedor", Muted)
            Entry(provider, "Provedor") { provider = it }
        }
        Entry(secret, "Chave de API", secret = true) { secret = it }
        val saved: (Result<Unit>) -> Unit = { result ->
            secret = ""
            problem = if (result.isFailure) "Confira a chave e tente novamente." else null
        }
        Action("Salvar chave", enabled = provider.isNotBlank() && secret.isNotBlank()) {
            if (engine == EngineType.CODEX) setup.saveCodexApiKey(secret.trim(), saved)
            else setup.saveOpenCodeApiKey(provider.trim(), secret.trim(), saved)
        }
    }
    problem?.let { Label(it) }
}
