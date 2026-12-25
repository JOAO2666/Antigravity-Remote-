package moe.n4tsu.agyremote.ui.workspace

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import moe.n4tsu.agyremote.ui.sheets.pageMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.runtime.AuthManager
import com.androidworkspace.runtime.CodexAuthManager
import com.androidworkspace.runtime.EnvironmentBootstrapper
import com.androidworkspace.runtime.OpenCodeAuthManager
import com.androidworkspace.ui.chat.ArtifactsSheet
import com.androidworkspace.ui.chat.AuthBottomSheet
import com.androidworkspace.ui.chat.ChatLoggerSheet
import com.androidworkspace.ui.chat.ChatViewModel
import com.androidworkspace.ui.chat.CodeSearchSheet
import com.androidworkspace.ui.chat.DiffViewerDialog
import com.androidworkspace.ui.chat.LiveVoiceOverlay
import com.androidworkspace.ui.chat.MinimizedVoiceFloatingPill
import com.androidworkspace.ui.chat.SwarmActivityPill
import com.androidworkspace.ui.chat.SwarmOverviewSheet
import com.androidworkspace.ui.components.EngineSwitchingOverlay
import com.androidworkspace.ui.diagnostics.DiagnosticsScreen
import com.androidworkspace.ui.diagnostics.DiagnosticsViewModel
import com.androidworkspace.ui.i18n.AppLocalization
import com.androidworkspace.ui.i18n.t
import com.androidworkspace.ui.settings.CodexLoginScreen
import com.androidworkspace.ui.settings.EcosystemConfigSheet
import com.androidworkspace.ui.settings.McpServersSheet
import com.androidworkspace.ui.settings.MultiEngineScreen
import com.androidworkspace.ui.settings.OpenCodeLoginScreen
import com.androidworkspace.ui.settings.PluginsSheet
import com.androidworkspace.ui.settings.SettingsViewModel
import com.androidworkspace.ui.setup.SetupScreen as LocalRuntimeSetupScreen
import com.androidworkspace.ui.setup.SetupViewModel
import com.androidworkspace.ui.terminal.AlpineQuickCommand
import com.androidworkspace.ui.terminal.RawTerminalScreen
import com.androidworkspace.ui.terminal.TerminalViewModel
import com.androidworkspace.ui.todo.TodoCategory
import com.androidworkspace.ui.todo.TodoPriority
import com.androidworkspace.ui.todo.TodoScreen
import com.androidworkspace.ui.todo.TodoViewModel
import com.androidworkspace.ui.workspaces.WorkspacesScreen
import com.androidworkspace.ui.workspaces.WorkspacesViewModel
import com.androidworkspace.widget.WidgetDeepLinkRouter
import com.androidworkspace.widget.WidgetRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.components.GlassHeaderAction
import moe.n4tsu.agyremote.ui.components.GlassScreenShell

enum class LocalToolScreen {
    TERMINAL,
    WORKSPACES,
    TODO,
    LOCAL_SETUP,
    MULTI_ENGINE,
    DIAGNOSTICS,
    CODEX_LOGIN,
    OPENCODE_LOGIN,
    FULL_LOCAL_SETTINGS,
    SESSION_LOGS,
}

enum class LocalToolSheet {
    DIFF,
    CODE_SEARCH,
    ARTIFACTS,
    SWARM,
    LOGS,
    MCP,
    PLUGINS,
    ECOSYSTEM_CONFIG,
    LOCAL_AUTH,
}

@Composable
fun LocalSwarmBanner(onOpenSwarm: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val streamManager = remember(context) { StreamJsonManager.getInstance(context.applicationContext) }
    val swarmSession by streamManager.swarmSession.collectAsState()
    SwarmActivityPill(
        swarmSession = swarmSession,
        onClick = onOpenSwarm,
        modifier = modifier,
    )
}

@Composable
fun LocalEngineSwitchingBanner() {
    val context = LocalContext.current
    val streamManager = remember(context) { StreamJsonManager.getInstance(context.applicationContext) }
    val switchState by streamManager.engineSwitchState.collectAsState()
    EngineSwitchingOverlay(switchState = switchState)
}

/**
 * Hosts every Android WorkSpace full-screen tool, modal sheet, and Live Voice surface
 * inside AGY Remote's Liquid Glass visual shell and navigation flow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalToolsOverlay(
    vm: WorkspaceViewModel,
    activeScreen: LocalToolScreen?,
    activeSheet: LocalToolSheet?,
    onScreenChange: (LocalToolScreen?) -> Unit,
    onSheetChange: (LocalToolSheet?) -> Unit,
    onInsertIntoComposer: (String) -> Unit,
    openLiveVoiceSignal: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val chatVm: ChatViewModel = viewModel()
    val settingsVm: SettingsViewModel = viewModel()
    val todoVm: TodoViewModel = viewModel()

    val streamManager = remember(context) { StreamJsonManager.getInstance(context.applicationContext) }
    val artifacts by streamManager.artifacts.collectAsState()
    val swarmSession by streamManager.swarmSession.collectAsState()
    val isGenerating by streamManager.isGenerating.collectAsState()
    val authEvent by streamManager.authEvent.collectAsState()
    val activeWorkspace by vm.appSettings.activeWorkspace.collectAsState()
    val liveVoiceState by chatVm.liveVoiceState.collectAsState()
    val streamConversationId by streamManager.conversationId.collectAsState()
    val streamMessages by streamManager.messages.collectAsState()
    val pendingWidgetReq by WidgetDeepLinkRouter.pendingRequest.collectAsState()
    var wasLiveVoiceActive by remember { mutableStateOf(false) }
    var lastVoiceMsgCount by remember { mutableStateOf(-1) }

    fun prepareAndStartLiveVoice() {
        scope.launch {
            if (!vm.isLocalSelected) {
                vm.enableLocalMode(selectNow = true)
            }
            val hasCreds = withContext(Dispatchers.IO) {
                runCatching {
                    val home = EnvironmentBootstrapper(context).homeDir
                    AuthManager(context).hasSavedCredentials(home)
                }.getOrDefault(false)
            }
            if (!hasCreds) {
                vm.toast(
                    AppLocalization.tr(
                        context,
                        "Sign in to Antigravity to use Live Voice",
                        "Faça login no Antigravity para usar Voz ao Vivo",
                    )
                )
                withContext(Dispatchers.IO) {
                    runCatching { streamManager.triggerAuthProbe() }
                }
                onSheetChange(LocalToolSheet.LOCAL_AUTH)
                return@launch
            }
            if (streamManager.isGenerating.value) {
                streamManager.stopSession()
                delay(250L)
            }
            val activeId = vm.currentChatId
            vm.appSettings.setTargetConversation(activeId)
            withContext(Dispatchers.IO) {
                if (activeId != null && streamManager.conversationId.value != activeId) {
                    streamManager.switchConversation(activeId)
                } else if (activeId == null && streamManager.conversationId.value != null) {
                    streamManager.resetConversationSession()
                }
            }
            chatVm.startLiveVoice()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            prepareAndStartLiveVoice()
        } else {
            vm.toast(
                AppLocalization.tr(
                    context,
                    "Microphone permission is required for Live Voice",
                    "Permissão de microfone necessária para Voz ao Vivo",
                )
            )
        }
    }

    fun launchLiveVoice() {
        if (liveVoiceState.isActive) {
            chatVm.expandLiveVoice()
            return
        }
        if (!vm.isLocalRuntimeReady) {
            vm.toast(
                AppLocalization.tr(
                    context,
                    "Set up Local Runtime to use Live Voice",
                    "Configure o Ambiente Local para usar Voz ao Vivo",
                )
            )
            onScreenChange(LocalToolScreen.LOCAL_SETUP)
            return
        }
        if (vm.appSettings.selectedEngine.value.isExternalCli) {
            vm.toast(
                AppLocalization.tr(
                    context,
                    "Live Voice is only available with Antigravity engine",
                    "Voz ao Vivo está disponível apenas no motor Antigravity",
                )
            )
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            prepareAndStartLiveVoice()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(liveVoiceState.isActive, liveVoiceState.isMinimized, streamConversationId) {
        val convId = streamConversationId ?: vm.appSettings.targetConversationId.value
        if (wasLiveVoiceActive && !liveVoiceState.isActive) {
            vm.syncLocalConversation(convId, openIfIdle = true)
            lastVoiceMsgCount = -1
        } else if (liveVoiceState.isActive && liveVoiceState.isMinimized && !convId.isNullOrBlank()) {
            vm.syncLocalConversation(convId, openIfIdle = true)
        }
        wasLiveVoiceActive = liveVoiceState.isActive
    }

    LaunchedEffect(liveVoiceState.isActive, streamMessages.size, streamConversationId) {
        if (!liveVoiceState.isActive) return@LaunchedEffect
        val count = streamMessages.size
        if (count != lastVoiceMsgCount) {
            lastVoiceMsgCount = count
            val convId = streamConversationId ?: vm.appSettings.targetConversationId.value
            if (!convId.isNullOrBlank()) {
                vm.syncLocalConversation(convId, openIfIdle = true)
            }
        }
    }

    fun openUrlInBrowser(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    LaunchedEffect(chatVm) {
        chatVm.voiceUiActions.collect { action ->
            if (action == ChatViewModel.VoiceUiAction.OPEN_LIVE) {
                launchLiveVoice()
            }
        }
    }

    // Respond to Live Voice trigger signals from Composer / AddSheet / More menu / slash commands.
    LaunchedEffect(openLiveVoiceSignal) {
        if (openLiveVoiceSignal > 0) {
            launchLiveVoice()
        }
    }

    // Respond to local setup/auth signals emitted by LocalWorkspaceTransport.
    LaunchedEffect(vm.localSetupRequested) {
        if (vm.localSetupRequested) {
            vm.consumeLocalSetupRequest()
            onScreenChange(LocalToolScreen.LOCAL_SETUP)
        }
    }
    LaunchedEffect(vm.localAuthRequested) {
        if (vm.localAuthRequested) {
            vm.consumeLocalAuthRequest()
            if (authEvent != null) {
                onSheetChange(LocalToolSheet.LOCAL_AUTH)
            } else {
                onScreenChange(LocalToolScreen.MULTI_ENGINE)
            }
        }
    }

    // Respond to Home Screen Glance Widget deep links.
    LaunchedEffect(pendingWidgetReq) {
        val req = pendingWidgetReq ?: return@LaunchedEffect
        when (req) {
            is WidgetRequest.OpenTodo -> {
                onScreenChange(LocalToolScreen.TODO)
                if (req.openNewSheet) todoVm.requestOpenCreateSheet()
            }
            is WidgetRequest.OpenTerminal -> onScreenChange(LocalToolScreen.TERMINAL)
            is WidgetRequest.OpenWorkspaces -> onScreenChange(LocalToolScreen.WORKSPACES)
            is WidgetRequest.OpenSetup -> onScreenChange(LocalToolScreen.LOCAL_SETUP)
            is WidgetRequest.OpenVoice -> launchLiveVoice()
            is WidgetRequest.OpenSwarm -> onSheetChange(LocalToolSheet.SWARM)
            is WidgetRequest.SwitchWorkspace -> {
                vm.enableLocalMode(selectNow = true)
                vm.appSettings.setActiveWorkspace(req.path)
            }
            else -> Unit
        }
        WidgetDeepLinkRouter.consume(req)
    }

    val currentWorkspace = vm.currentFolder?.takeIf { vm.isLocalSelected && it.isNotBlank() } ?: activeWorkspace

    // Keep the outgoing screen composed until the reverse slide has finished.
    AnimatedContent(
        targetState = activeScreen,
        transitionSpec = { pageMotion(targetState == null || (targetState == LocalToolScreen.MULTI_ENGINE &&
            initialState in listOf(LocalToolScreen.CODEX_LOGIN, LocalToolScreen.OPENCODE_LOGIN))) },
        label = "localTool",
    ) { screen ->
        if (screen == null) return@AnimatedContent
        BackHandler(enabled = screen == activeScreen) {
            onScreenChange(when (screen) {
                LocalToolScreen.CODEX_LOGIN, LocalToolScreen.OPENCODE_LOGIN -> LocalToolScreen.MULTI_ENGINE
                else -> null
            })
        }
        LocalToolPage(vm, screen, onScreenChange, onSheetChange, onInsertIntoComposer) { onScreenChange(null) }
    }

    // Modal tool sheets.
    when (activeSheet) {
        LocalToolSheet.DIFF -> DiffViewerDialog(
            workspacePath = currentWorkspace,
            isGenerating = isGenerating,
            onSendReviewComments = { reviewPrompt ->
                onSheetChange(null)
                onInsertIntoComposer(reviewPrompt)
            },
            onDismiss = { onSheetChange(null) },
        )
        LocalToolSheet.CODE_SEARCH -> CodeSearchSheet(
            workspacePath = currentWorkspace,
            onInsertMention = { mention ->
                onInsertIntoComposer("$mention ")
                onSheetChange(null)
            },
            onDismiss = { onSheetChange(null) },
        )
        LocalToolSheet.ARTIFACTS -> ArtifactsSheet(
            artifacts = artifacts,
            onDismissRequest = { onSheetChange(null) },
            onProceed = { item ->
                streamManager.markArtifactReviewed(item.path, true)
                onSheetChange(null)
                onInsertIntoComposer("Proceed with ${item.title}")
            },
        )
        LocalToolSheet.SWARM -> {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            SwarmOverviewSheet(
                swarmSession = swarmSession,
                onDismissRequest = { onSheetChange(null) },
                sheetState = sheetState,
                isGenerating = isGenerating,
                onSteerAgent = { agent, instruction ->
                    onInsertIntoComposer("@$agent $instruction")
                    onSheetChange(null)
                },
            )
        }
        LocalToolSheet.LOGS -> ChatLoggerSheet(
            onDismiss = { onSheetChange(null) },
        )
        LocalToolSheet.MCP -> McpServersSheet(
            settingsViewModel = settingsVm,
            onOpenTerminalFallback = {
                onSheetChange(null)
                onScreenChange(LocalToolScreen.TERMINAL)
            },
            onDismiss = { onSheetChange(null) },
        )
        LocalToolSheet.PLUGINS -> PluginsSheet(
            settingsViewModel = settingsVm,
            onOpenTerminalFallback = {
                onSheetChange(null)
                onScreenChange(LocalToolScreen.TERMINAL)
            },
            onDismiss = { onSheetChange(null) },
        )
        LocalToolSheet.ECOSYSTEM_CONFIG -> EcosystemConfigSheet(
            settingsViewModel = settingsVm,
            onDismiss = { onSheetChange(null) },
        )
        LocalToolSheet.LOCAL_AUTH -> {
            authEvent?.let { ev ->
                AuthBottomSheet(
                    authEvent = ev,
                    onOpenBrowser = { url -> openUrlInBrowser(url) },
                    onSubmitCode = { code -> streamManager.submitAuthCode(code) },
                    onDismiss = {
                        streamManager.dismissAuth()
                        vm.refreshLocalAccountProfile(forceNetwork = true)
                        vm.refreshModels(force = false)
                        onSheetChange(null)
                    },
                    onRegenerateLink = {
                        scope.launch { streamManager.triggerAuthProbe() }
                    },
                )
            }
        }
        null -> Unit
    }

    // Live Voice full-screen overlay or floating dock pill.
    if (liveVoiceState.isActive && !liveVoiceState.isMinimized) {
        LiveVoiceOverlay(
            state = liveVoiceState,
            onToggleMute = { chatVm.toggleLiveVoiceMute() },
            onInterrupt = { chatVm.interruptLiveVoice() },
            onSelectRoute = { route -> chatVm.selectLiveVoiceRoute(route) },
            onToggleHandsFreeDuplex = { chatVm.toggleLiveVoiceHandsFree() },
            onToggleNarrateTools = { chatVm.toggleLiveVoiceNarrateTools() },
            onRetryStart = { launchLiveVoice() },
            onMinimize = { chatVm.minimizeLiveVoice() },
            onEndSession = { chatVm.stopLiveVoice() },
            onRequestOverlayPermission = {
                runCatching {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(intent)
                }
            },
        )
    } else if (liveVoiceState.isActive && liveVoiceState.isMinimized) {
        Box(Modifier.fillMaxSize().padding(top = 96.dp, end = 16.dp)) {
            MinimizedVoiceFloatingPill(
                state = liveVoiceState,
                onExpand = { chatVm.expandLiveVoice() },
                onToggleMute = { chatVm.toggleLiveVoiceMute() },
                onEndSession = { chatVm.stopLiveVoice() },
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

/** A tool opened inside a sheet returns to its caller, including setup → terminal. */
@Composable
internal fun LocalToolPages(
    vm: WorkspaceViewModel,
    close: () -> Unit,
    fallback: (String) -> Unit,
    root: @Composable ((String) -> Unit) -> Unit,
) {
    var stack by remember { mutableStateOf(emptyList<LocalToolScreen>()) }
    val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    BackHandler(enabled = stack.isNotEmpty()) { stack = stack.dropLast(1) }
    AnimatedContent(
        targetState = stack,
        transitionSpec = { pageMotion(targetState.size < initialState.size) },
        label = "localPages",
    ) { path ->
        val current = path.lastOrNull()
        fun navigate(next: LocalToolScreen?) {
            if (path != stack) return
            stack = when {
                next == null -> path.dropLast(1)
                next in path -> path.take(path.indexOf(next) + 1)
                else -> path + next
            }
        }
        pages.SaveableStateProvider(current?.name ?: "root") {
            if (current == null) {
                // AnimatedContent stacks siblings. Keep the header above its scrollable list.
                androidx.compose.foundation.layout.Column {
                    root { tool ->
                        val screen = when (tool) {
                            "engines" -> LocalToolScreen.MULTI_ENGINE
                            "logs" -> LocalToolScreen.SESSION_LOGS
                            else -> LocalToolScreen.entries.find { it.name.equals(tool, ignoreCase = true) }
                        }
                        if (screen == null) fallback(tool) else navigate(screen)
                    }
                }
            } else {
                LocalToolPage(vm, current, ::navigate, { fallback("local_auth") }, { vm.draft += it }, close)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalToolPage(
    vm: WorkspaceViewModel,
    screen: LocalToolScreen,
    onScreenChange: (LocalToolScreen?) -> Unit,
    onSheetChange: (LocalToolSheet?) -> Unit,
    onInsertIntoComposer: (String) -> Unit,
    dismissToChat: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val chatVm: ChatViewModel = viewModel()
    val terminalVm: TerminalViewModel = viewModel()
    val workspacesVm: WorkspacesViewModel = viewModel()
    val settingsVm: SettingsViewModel = viewModel()
    val setupVm: SetupViewModel = viewModel()
    val todoVm: TodoViewModel = viewModel()
    val diagnosticsVm: DiagnosticsViewModel = viewModel()

    val streamManager = remember(context) { StreamJsonManager.getInstance(context.applicationContext) }
    val activeWorkspace by vm.appSettings.activeWorkspace.collectAsState()
    val currentWorkspace = vm.currentFolder?.takeIf { vm.isLocalSelected && it.isNotBlank() } ?: activeWorkspace
    val codexInstallState by chatVm.codexInstallState.collectAsState()
    val openCodeInstallState by chatVm.openCodeInstallState.collectAsState()
    val codexModel by vm.appSettings.codexModel.collectAsState()
    val openCodeModel by vm.appSettings.openCodeModel.collectAsState()

    var codexAuthPreview by remember { mutableStateOf<String?>(null) }
    var openCodeAuthEntries by remember { mutableStateOf<List<com.androidworkspace.runtime.OpenCodeAuthEntry>>(emptyList()) }

    LaunchedEffect(screen) {
        when (screen) {
            LocalToolScreen.WORKSPACES -> workspacesVm.refresh()
            LocalToolScreen.CODEX_LOGIN -> {
                codexAuthPreview = withContext(Dispatchers.IO) {
                    runCatching { CodexAuthManager(context).getMaskedPreview() }.getOrNull()
                }
            }
            LocalToolScreen.OPENCODE_LOGIN -> {
                openCodeAuthEntries = withContext(Dispatchers.IO) {
                    runCatching { OpenCodeAuthManager(context).listEntries() }.getOrDefault(emptyList())
                }
            }
            else -> Unit
        }
    }

    when (screen) {
        LocalToolScreen.SESSION_LOGS -> ChatLoggerSheet(onDismiss = { onScreenChange(null) }, embedded = true)
        LocalToolScreen.TERMINAL -> GlassScreenShell(
            title = stringResource(R.string.tool_terminal),
            subtitle = "Alpine Linux (PRoot)",
            onBack = { onScreenChange(null) },
            showHeader = false,
        ) {
            RawTerminalScreen(
                viewModel = terminalVm,
                onBack = { onScreenChange(null) },
                embeddedInGlassShell = true,
                onSaveErrorToTodo = { title, notes ->
                    todoVm.addTodo(
                        title = title,
                        notes = notes,
                        priority = TodoPriority.HIGH,
                        category = TodoCategory.BUGFIX,
                    )
                    vm.toast(AppLocalization.tr(context, "Saved error to To-Do", "Erro salvo nas Tarefas"))
                },
            )
        }
        LocalToolScreen.WORKSPACES -> GlassScreenShell(
            title = stringResource(R.string.tool_workspaces),
            subtitle = currentWorkspace.substringAfterLast('/'),
            onBack = { onScreenChange(null) },
            showHeader = false,
        ) {
            WorkspacesScreen(
                workspacesViewModel = workspacesVm,
                onOpenDrawer = { onScreenChange(null) },
                embeddedInGlassShell = true,
                onResumeConversation = { convId ->
                    vm.enableLocalMode(selectNow = true)
                    vm.openChat(convId)
                    dismissToChat()
                },
                onStartNewChat = {
                    vm.enableLocalMode(selectNow = true)
                    vm.newChat(vm.appSettings.activeWorkspace.value)
                    dismissToChat()
                },
                onMentionInChat = { mention ->
                    onInsertIntoComposer("$mention ")
                    dismissToChat()
                },
                onOpenInTerminal = { path ->
                    terminalVm.openInDirectory(path)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
            )
        }
        LocalToolScreen.TODO -> GlassScreenShell(
            title = stringResource(R.string.tool_todo),
            subtitle = t("Tasks & AI Runner", "Tarefas e Executor IA"),
            onBack = { onScreenChange(null) },
            showHeader = false,
        ) {
            TodoScreen(
                todoViewModel = todoVm,
                onOpenDrawer = { onScreenChange(null) },
                embeddedInGlassShell = true,
                onExecuteWithAi = { item ->
                    val prompt = buildString {
                        append(AppLocalization.tr(context, "Task: ", "Tarefa: ")).append(item.title)
                        if (item.notes.isNotBlank()) {
                            append(AppLocalization.tr(context, "\n\nDetails:\n", "\n\nDetalhes:\n")).append(item.notes)
                        }
                    }
                    dismissToChat()
                    vm.sendTaskFromTodo(prompt)
                },
            )
        }
        LocalToolScreen.LOCAL_SETUP -> GlassScreenShell(
            title = stringResource(R.string.local_setup),
            subtitle = t("Micro Linux • Engine • Auth", "Micro Linux • Motor • Login"),
            onBack = { onScreenChange(null) },
        ) {
            LocalRuntimeSetupScreen(
                viewModel = setupVm,
                embeddedInGlassShell = true,
                allowReconfigure = true,
                preferEngineSelect = true,
                onSetupComplete = {
                    vm.appSettings.setSetupCompleted(true)
                    settingsVm.refreshInstallStatus()
                    settingsVm.refreshOpenCodeStatus()
                    vm.enableLocalMode(selectNow = true)
                    vm.refreshLocalState()
                    vm.refreshLocalAccountProfile(forceNetwork = true)
                    vm.refreshModels(force = true)
                    onScreenChange(null)
                },
                onOpenTerminal = { onScreenChange(LocalToolScreen.TERMINAL) },
                onOpenAlpineCommand = { cmd ->
                    terminalVm.launchAlpineCommand(cmd)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
            )
        }
        LocalToolScreen.MULTI_ENGINE -> GlassScreenShell(
            title = stringResource(R.string.tool_engines),
            subtitle = "Antigravity • Codex • OpenCode",
            onBack = { onScreenChange(null) },
        ) {
            MultiEngineScreen(
                settingsViewModel = settingsVm,
                selectEngine = vm::selectLocalEngine,
                embeddedInGlassShell = true,
                onBack = {
                    vm.refreshLocalState()
                    onScreenChange(null)
                },
                onOpenAgyaAuth = {
                    scope.launch {
                        streamManager.triggerAuthProbe()
                        onSheetChange(LocalToolSheet.LOCAL_AUTH)
                    }
                },
                onOpenAlpineCommand = { cmd ->
                    terminalVm.launchAlpineCommand(cmd)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
                onStartOpenCodeBrowserSignIn = {
                    terminalVm.launchAlpineCommand(AlpineQuickCommand.OPENCODE_AUTH_LOGIN)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
                onStartCodexBrowserSignIn = {
                    terminalVm.launchAlpineCommand(AlpineQuickCommand.CODEX_LOGIN)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
                onSwitchToChatWithPill = { msg ->
                    vm.refreshLocalState()
                    vm.toast(msg)
                    dismissToChat()
                },
            )
        }
        LocalToolScreen.DIAGNOSTICS -> GlassScreenShell(
            title = stringResource(R.string.tool_diagnostics),
            subtitle = t("PRoot • Binaries • Environment", "PRoot • Binários • Ambiente"),
            onBack = { onScreenChange(null) },
            actions = {
                GlassHeaderAction(
                    icon = Icons.Default.Refresh,
                    contentDescription = t("Refresh Diagnostics", "Atualizar diagnóstico"),
                    onClick = { diagnosticsVm.refreshDiagnostics() },
                )
            },
        ) {
            DiagnosticsScreen(
                viewModel = diagnosticsVm,
                embeddedInGlassShell = true,
                onBack = { onScreenChange(null) },
            )
        }
        LocalToolScreen.CODEX_LOGIN -> GlassScreenShell(
            title = t("Codex Sign In", "Entrar no Codex"),
            onBack = { onScreenChange(LocalToolScreen.MULTI_ENGINE) },
            actions = {
                GlassHeaderAction(
                    icon = Icons.Default.Refresh,
                    contentDescription = t("Refresh auth status", "Atualizar status de login"),
                    onClick = {
                        scope.launch {
                            codexAuthPreview = withContext(Dispatchers.IO) {
                                runCatching { CodexAuthManager(context).getMaskedPreview() }.getOrNull()
                            }
                        }
                    },
                )
            },
        ) {
            CodexLoginScreen(
                codexInstallState = codexInstallState,
                authPreview = codexAuthPreview,
                codexModel = codexModel,
                embeddedInGlassShell = true,
                onBack = { onScreenChange(LocalToolScreen.MULTI_ENGINE) },
                onRefresh = {
                    scope.launch {
                        codexAuthPreview = withContext(Dispatchers.IO) {
                            runCatching { CodexAuthManager(context).getMaskedPreview() }.getOrNull()
                        }
                    }
                },
                onInstallCodex = { settingsVm.installCodex() },
                onStartBrowserSignIn = {
                    terminalVm.launchAlpineCommand(AlpineQuickCommand.CODEX_LOGIN)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
                onSaveApiKey = { key, onResult ->
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { CodexAuthManager(context).saveApiKey(key) }.map { }
                        }
                        onResult(res)
                    }
                },
                onClearAuth = { onResult ->
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { CodexAuthManager(context).clearAuth() }.map { }
                        }
                        onResult(res)
                    }
                },
                onApiKeyVerified = {
                    vm.refreshLocalState()
                    dismissToChat()
                },
            )
        }
        LocalToolScreen.FULL_LOCAL_SETTINGS -> GlassScreenShell(
            title = stringResource(R.string.local_runtime),
            subtitle = t("Storage • Updates • Runtime", "Armazenamento • Atualizações • Runtime"),
            onBack = { onScreenChange(null) },
        ) {
            com.androidworkspace.ui.settings.SettingsScreen(
                settingsViewModel = settingsVm,
                embeddedInGlassShell = true,
                onOpenAuth = {
                    scope.launch {
                        streamManager.triggerAuthProbe()
                        onSheetChange(LocalToolSheet.LOCAL_AUTH)
                    }
                },
                onOpenAlpineCommand = { cmd ->
                    terminalVm.launchAlpineCommand(cmd)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
                onOpenEngineHub = { onScreenChange(LocalToolScreen.MULTI_ENGINE) },
                onOpenTerminal = { onScreenChange(LocalToolScreen.TERMINAL) },
            )
        }
        LocalToolScreen.OPENCODE_LOGIN -> GlassScreenShell(
            title = t("OpenCode Sign In", "Entrar no OpenCode"),
            onBack = { onScreenChange(LocalToolScreen.MULTI_ENGINE) },
            actions = {
                GlassHeaderAction(
                    icon = Icons.Default.Refresh,
                    contentDescription = t("Refresh auth status", "Atualizar status de login"),
                    onClick = {
                        scope.launch {
                            openCodeAuthEntries = withContext(Dispatchers.IO) {
                                runCatching { OpenCodeAuthManager(context).listEntries() }.getOrDefault(emptyList())
                            }
                        }
                    },
                )
            },
        ) {
            OpenCodeLoginScreen(
                openCodeInstallState = openCodeInstallState,
                authEntries = openCodeAuthEntries,
                openCodeModel = openCodeModel,
                embeddedInGlassShell = true,
                onBack = { onScreenChange(LocalToolScreen.MULTI_ENGINE) },
                onRefresh = {
                    scope.launch {
                        openCodeAuthEntries = withContext(Dispatchers.IO) {
                            runCatching { OpenCodeAuthManager(context).listEntries() }.getOrDefault(emptyList())
                        }
                    }
                },
                onInstallOpenCode = { settingsVm.installOpenCode() },
                onSaveApiKey = { providerId, apiKey, onResult ->
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { OpenCodeAuthManager(context).saveApiKey(providerId, apiKey) }.map { }
                        }
                        onResult(res)
                    }
                },
                onRemoveProvider = { providerId, onResult ->
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { OpenCodeAuthManager(context).removeProvider(providerId) }.map { }
                        }
                        onResult(res)
                    }
                },
                onClearAllProviders = { onResult ->
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { OpenCodeAuthManager(context).clearAll() }.map { }
                        }
                        onResult(res)
                    }
                },
                onOpenTerminalAuth = {
                    terminalVm.launchAlpineCommand(AlpineQuickCommand.OPENCODE_AUTH_LOGIN)
                    onScreenChange(LocalToolScreen.TERMINAL)
                },
            )
        }
    }
}
