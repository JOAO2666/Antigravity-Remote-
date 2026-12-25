package moe.n4tsu.agyremote.ui.watch

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.androidworkspace.service.EngineType
import kotlinx.coroutines.launch
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.net.*
import moe.n4tsu.agyremote.state.*
import moe.n4tsu.agyremote.ui.chat.QuestionCard
import moe.n4tsu.agyremote.ui.sheets.QrScannerSheet
import com.androidworkspace.ui.theme.LocalReducedMotion
import moe.n4tsu.agyremote.ui.workspace.rememberCapturePhoto

private enum class Screen {
    CHAT, MENU, HISTORY, COMPOSE, DEVICES, PAIR, LOCAL, MODELS, EFFORT, MODES, LIMITS, FOLDERS, FORGET, NOTIFICATIONS
}

internal fun supportsWatchRuntime(is64Bit: Boolean, abis: List<String>) = is64Bit && "arm64-v8a" in abis

@Composable
fun WatchWorkspace(vm: WorkspaceViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val local = remember { supportsWatchRuntime(android.os.Process.is64Bit(), Build.SUPPORTED_ABIS.toList()) }
    var path by rememberSaveable { mutableStateOf(listOf(Screen.CHAT)) }
    val current = path.last()
    var pop by remember { mutableStateOf(false) }
    fun open(screen: Screen) {
        if (screen != current) {
            pop = false
            path = if (screen in path) path.take(path.indexOf(screen) + 1) else path + screen
        }
    }
    fun home() { pop = true; path = listOf(Screen.CHAT) }
    fun back() {
        pop = true
        when {
            vm.showRelayAlert -> vm.declineRelay()
            vm.pendingPairLink != null -> vm.answerPairLink(false)
            vm.pendingPairing != null -> vm.cancelPairing()
            vm.folderPickerFor != null -> vm.folderPickerFor = null
            path.size > 1 -> path = path.dropLast(1)
        }
    }
    fun start() { vm.completeOnboarding(); home() }
    fun send() {
        if (vm.canSend && !vm.isRunning && vm.send()) {
            vm.draft = ""
            vm.draftAttachments.clear()
            home()
        }
    }
    val paired = vm.devices.any { local || !it.isLocal }
    BackHandler(path.size > 1 || vm.showRelayAlert || vm.pendingPairLink != null ||
        vm.pendingPairing != null || vm.folderPickerFor != null) { back() }
    LaunchedEffect(vm.localSetupRequested, vm.localAuthRequested) {
        if (vm.localSetupRequested || vm.localAuthRequested) {
            vm.consumeLocalSetupRequest()
            vm.consumeLocalAuthRequest()
            if (local) open(Screen.LOCAL)
        }
    }
    LaunchedEffect(vm.selectedDeviceId, vm.pendingPairing, current) {
        if (vm.pendingPairing == null && current == Screen.PAIR && vm.newlyPaired != null) start()
    }
    LaunchedEffect(vm.toastText) {
        vm.toastText?.let { android.widget.Toast.makeText(ctx, it, android.widget.Toast.LENGTH_SHORT).show() }
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!words.isNullOrBlank()) {
                vm.draft = listOf(vm.draft, words).filter { it.isNotBlank() }.joinToString(" ")
                open(Screen.COMPOSE)
            }
        }
    }
    fun dictate() {
        try {
            mic.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR"))
        } catch (_: Exception) {
            vm.toast("Ditado indisponível. Use o teclado.")
            open(Screen.COMPOSE)
        }
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(vm::pastePhoto) }
    val camera = rememberCapturePhoto(vm, vm::addAttachment)
    val reduced = LocalReducedMotion.current
    Box(Modifier.fillMaxSize().background(Color.Black)
        .background(Brush.linearGradient(listOf(Color(0xFF0B241D), Color.Black, Color(0xFF061A17))))
        .safeDrawingPadding().imePadding()) {
        val waiting = vm.pendingPairing
        when {
            vm.showRelayAlert -> Page("Relay", ::back) {
                Label("Permitir um retransmissor público quando não houver conexão direta? O tráfego continua criptografado.")
                Action("Permitir", selected = true) { vm.answerRelayConsent(true) }
                Action("Agora não") { vm.declineRelay() }
            }
            vm.pendingPairLink != null -> Page("Pareamento", ::back) {
                Label("Conecte apenas um computador de confiança.")
                Action("Conectar", selected = true) { vm.answerPairLink(true) }
                Action("Cancelar") { back() }
            }
            waiting != null -> Page("Confirmação", ::back) {
                Label(waiting.computer, center = true)
                Label(waiting.number, Mint, true, 24)
                Label(waiting.error ?: "Digite este número no computador.", center = true)
                Action("Fechar") { vm.cancelPairing() }
            }
            vm.folderPickerFor != null -> Page("Escolha a pasta", ::back) {
                vm.folders.filter { it.host == vm.selectedDeviceId }.forEach { f ->
                    Action(f.name, Icons.Outlined.Folder) {
                        vm.setFolderForPendingChat(f.path) { send() }
                    }
                }
            }
            else -> AnimatedContent(current, transitionSpec = {
                if (reduced) EnterTransition.None togetherWith ExitTransition.None
                else (slideInHorizontally(tween(180)) { if (pop) -it / 3 else it } + fadeIn(tween(140))) togetherWith
                    (slideOutHorizontally(tween(180)) { if (pop) it else -it / 3 } + fadeOut(tween(110)))
            }, label = "watch") { screen ->
                when (screen) {
                    Screen.CHAT -> if (paired) WatchChat(vm, ::open, ::dictate) else Page {
                        Brand()
                        if (local) Action("Usar no relógio", Icons.Outlined.Watch, true) { open(Screen.LOCAL) }
                        Action("Parear PC", Icons.Outlined.Computer, !local) { open(Screen.PAIR) }
                        Action(if (LocalConfiguration.current.isScreenRound) "Demo" else "Demonstração", Icons.Outlined.Visibility) {
                            scope.launch { if (vm.pair(DemoConnector.PAIRING_CODE)) vm.completeOnboarding() }
                        }
                        if (!local) Label("Android de 32 bits. O ambiente Linux exige ARM64.", Muted, size = 12, center = true)
                    }
                    Screen.MENU -> Page("AGY", ::back) {
                        Action("Nova conversa", Icons.Outlined.Add) { vm.newChat(null); home() }
                        Action("Histórico", Icons.Outlined.History) { open(Screen.HISTORY) }
                        Action("Modelo", Icons.Outlined.Memory, detail = vm.selectedModel?.name) { open(Screen.MODELS) }
                        Action("Uso", Icons.Outlined.Speed, detail = vm.gaugePercent?.let { "$it% restantes" }) { open(Screen.LIMITS) }
                        if (vm.modes.isNotEmpty()) Action("Modo", Icons.Outlined.Tune, detail = vm.selectedMode?.name) { open(Screen.MODES) }
                        Action("Conexões", Icons.Outlined.Devices, detail = vm.selectedDevice?.name) { open(Screen.DEVICES) }
                        if (vm.folders.isNotEmpty()) Action("Projetos", Icons.Outlined.Folder) { open(Screen.FOLDERS) }
                        Action("Notificações", Icons.Outlined.Notifications) { open(Screen.NOTIFICATIONS) }
                        Label("AGY · Android ${Build.VERSION.RELEASE} · ${if (local) "64" else "32"} bits", Muted, size = 12, center = true)
                    }
                    Screen.HISTORY -> History(vm, ::back, ::home)
                    Screen.COMPOSE -> Page("Mensagem", ::back) {
                        vm.quote?.let { Action(it, Icons.Outlined.Close, selected = true) { vm.cite(null) } }
                        Entry(vm.draft, "Perguntar ao AGY", onGo = ::send) { vm.draft = it }
                        Action("Enviar", Icons.AutoMirrored.Filled.Send, true, enabled = vm.canSend && !vm.isRunning) { send() }
                        vm.draftAttachments.toList().forEach { a -> Action(a.name, Icons.Outlined.Close) { vm.removeAttachment(a) } }
                        Action("Ditar", Icons.Outlined.Mic) { dictate() }
                        Action("Foto", Icons.Outlined.Photo) {
                            try { photo.launch("image/*") } catch (_: Exception) { vm.toast("Galeria indisponível.") }
                        }
                        if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
                            Action("Câmera", Icons.Outlined.PhotoCamera) { camera() }
                    }
                    Screen.PAIR -> WatchPair(vm, ::back, ::start)
                    Screen.LOCAL -> if (local) WatchSetup(vm, ::back, ::start) else Page("Ambiente local", ::back) {
                        Label("O Linux exige ARM64. Use a conexão remota.")
                    }
                    Screen.DEVICES -> Page("Conexões", ::back) {
                        if (local) Action("Neste relógio", Icons.Outlined.Watch, vm.isLocalSelected, enabled = !vm.localTransport.isGenerating) { open(Screen.LOCAL) }
                        vm.devices.filterNot { it.isLocal }.forEach { d ->
                            Action(d.name, Icons.Outlined.Computer, d.id == vm.selectedDeviceId) {
                                vm.selectDevice(d.id)
                                vm.newChat(null)
                                home()
                            }
                        }
                        Action("Parear PC", Icons.Outlined.Add) { open(Screen.PAIR) }
                        Action("Relay", Icons.Outlined.Wifi, vm.relayAllowed, if (vm.relayAllowed) "Ativado" else "Desativado") {
                            vm.setRelayAllowed(!vm.relayAllowed)
                        }
                        if (!vm.isLocalSelected) Action("Desconectar", Icons.Outlined.LinkOff) { open(Screen.FORGET) }
                    }
                    Screen.FORGET -> Page("Desconectar", ::back) {
                        Label("Esquecer ${vm.selectedDevice?.name} neste relógio?")
                        Action("Esquecer") { vm.selectedDeviceId?.let(vm::forgetDevice); home() }
                        Action("Cancelar", selected = true) { back() }
                    }
                    Screen.MODELS -> Page("Modelo", ::back) {
                        if (vm.availableEfforts.isNotEmpty()) Action("Esforço", Icons.Outlined.Tune, detail = vm.selectedEffort?.name) { open(Screen.EFFORT) }
                        vm.models.forEach { m -> Action(m.name, selected = m.id == vm.selectedModel?.id) { vm.selectModel(m); back() } }
                        vm.modelsError?.let { Label(it, Muted) }
                        Action(if (vm.modelsLoading) "Carregando…" else "Atualizar", Icons.Outlined.Refresh,
                            enabled = !vm.modelsLoading) { vm.refreshModels(true) }
                    }
                    Screen.EFFORT -> Page("Esforço", ::back) {
                        vm.availableEfforts.forEach { e -> Action(e.name, selected = e.id == vm.selectedEffort?.id) { vm.selectEffort(e.id); back() } }
                    }
                    Screen.MODES -> Page("Modo", ::back) {
                        vm.modes.forEach { m -> Action(m.name, selected = m.id == vm.currentModeId, detail = m.description) { vm.selectMode(m.id); back() } }
                    }
                    Screen.LIMITS -> Page("Uso", ::back) {
                        LaunchedEffect(Unit) { vm.refreshLimits(false) }
                        vm.limits?.limits?.forEach { l ->
                            Label("${l.remaining.toInt()}% · ${l.group}", Mint, bold = true)
                            Label(l.label, Muted, size = 12)
                        }
                        vm.quotaError?.let { Label(it, Muted) }
                        Action(if (vm.quotaLoading) "Consultando…" else "Atualizar", Icons.Outlined.Refresh,
                            enabled = !vm.quotaLoading) { vm.refreshLimits(true) }
                    }
                    Screen.FOLDERS -> Page("Projetos", ::back) {
                        vm.folders.forEach { f -> Action(f.name, Icons.Outlined.Folder, f.path == vm.currentFolder) { vm.startNewChat(f); home() } }
                    }
                    Screen.NOTIFICATIONS -> Page("Notificações", ::back) {
                        Label("O Android avisa quando uma tarefa termina enquanto o AGY acompanha a conversa.", Muted)
                        Action(if (vm.notificationsEnabled) "Desativar" else "Ativar", selected = true) {
                            if (vm.notificationsEnabled) vm.setNotifications(false) else vm.confirmNotificationsTapped()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Brand() {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Image(painterResource(R.drawable.ic_launcher_art), null, Modifier.size(29.dp).clip(CircleShape))
        Label("AGY", bold = true, size = 22)
    }
}

@Composable
private fun WatchPair(vm: WorkspaceViewModel, back: () -> Unit, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun pair(raw: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (vm.pair(raw.trim())) {
                    started = true
                    if (vm.pendingPairing == null) done()
                }
            } finally { busy = false }
        }
    }
    Page("Parear PC", back) {
        Entry(code, "Código do PC", secret = true, onGo = { pair(code) }) { code = it }
        Action(if (busy) "Conectando…" else "Conectar", Icons.Outlined.Link, true, enabled = !busy && code.isNotBlank()) { pair(code) }
        if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
            Action("Ler QR", Icons.Outlined.QrCodeScanner) { scanning = true }
        if (started && vm.isConnected) Action("Abrir chat", selected = true, click = done)
        vm.pairingError?.let { Label(it, Muted) }
        Label("No computador, execute agy-connector pair. Cole o link ou leia o QR e confirme o número no PC.", Muted, size = 13)
    }
    if (scanning) QrScannerSheet({ scanning = false }) { scanning = false; pair(it) }
}

@Composable
private fun History(vm: WorkspaceViewModel, back: () -> Unit, home: () -> Unit) {
    val cfg = LocalConfiguration.current
    val padding = watchInset(cfg.screenWidthDp, cfg.isScreenRound).dp
    LaunchedEffect(Unit) { vm.refreshChats() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(padding), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        item { Header("Histórico", back) }
        if (vm.chats.isEmpty()) item { Label("Nenhuma conversa", Muted) }
        items(vm.chats.toList()) { chat ->
            Action(chat.title.ifBlank { "Chat principal" }, selected = chat.id == vm.currentChatId) {
                vm.openChat(chat.id)
                home()
            }
        }
    }
}

@Composable
private fun WatchChat(vm: WorkspaceViewModel, open: (Screen) -> Unit, dictate: () -> Unit) {
    val cfg = LocalConfiguration.current
    val inset = watchInset(cfg.screenWidthDp, cfg.isScreenRound).dp
    val state = rememberLazyListState()
    val list = vm.messages
    LaunchedEffect(vm.currentChatId, list.size) { if (list.isNotEmpty()) state.scrollToItem(list.lastIndex) }
    Column(Modifier.fillMaxSize().padding(horizontal = inset, vertical = if (cfg.isScreenRound) inset else 2.dp)) {
        if (list.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Brand()
                val compact = cfg.screenHeightDp <= 180 || cfg.isScreenRound
                if (!compact) Label(if (vm.selectedDevice?.isDemo == true) "Demonstração" else "Como posso ajudar?", bold = true, size = 16, center = true)
                Label(if (compact && vm.selectedDevice?.isDemo == true) "Demo" else vm.selectedModel?.shortName
                    ?: vm.selectedDevice?.name.orEmpty(), Mint, size = 12, center = true, lines = if (compact) 1 else 2)
                vm.setupError?.let { Label(it, Muted, size = 12) }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list) { msg ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Label(if (msg.fromUser) "Você" else "AGY", if (msg.fromUser) Muted else Mint, bold = true, size = 12)
                        if (msg.text.isNotBlank()) SelectionContainer { Label(msg.text) }
                        if (msg.attachments.isNotEmpty()) Label("Anexos · ${msg.attachments.size}", Muted, size = 12)
                        if (msg.live) Label(msg.statusLabel.ifBlank { "Pensando…" }, Mint, size = 12)
                        for (a in msg.approvals.filter { it.chosen == null && !it.stale }) {
                            if (a.isQuestion) QuestionCard(a) { vm.answerQuestion(a, it) }
                            else {
                                Label(a.title, Mint, bold = true)
                                listOfNotNull(a.command, a.path, a.before, a.after).forEach { Label(it, Muted, size = 13) }
                                a.choices.forEach { choice -> Action(choice.label) { vm.answer(a, choice.id) } }
                            }
                        }
                        if (!msg.fromUser && !msg.live && msg.text.isNotBlank()) {
                            Action("Citar", Icons.Outlined.FormatQuote) { vm.cite(msg.text); open(Screen.COMPOSE) }
                        }
                    }
                }
                vm.selectedTurnNotice?.let { item { Label(it, Muted) } }
            }
        }
        Row(Modifier.fillMaxWidth().height(44.dp).watchGlass(),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            @Composable fun Key(image: ImageVector, label: String, action: () -> Unit) {
                Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick = action), contentAlignment = Alignment.Center) {
                    Icon(image, label, tint = Mint, modifier = Modifier.size(21.dp))
                }
            }
            Key(Icons.Outlined.Menu, "Menu") { open(Screen.MENU) }
            Key(Icons.Outlined.Edit, "Escrever") { open(Screen.COMPOSE) }
            if (vm.isRunning) Key(Icons.Outlined.Stop, "Parar") { vm.stop() }
            else Key(Icons.Outlined.Mic, "Ditar", dictate)
        }
    }
}
