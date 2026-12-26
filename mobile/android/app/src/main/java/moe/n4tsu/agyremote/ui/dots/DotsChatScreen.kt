package moe.n4tsu.agyremote.ui.dots

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.androidworkspace.ui.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.dots.DotActivityKind
import moe.n4tsu.agyremote.dots.DotApprovalEntry
import moe.n4tsu.agyremote.dots.DotApprovalStatus
import moe.n4tsu.agyremote.dots.DotBackgroundWorker
import moe.n4tsu.agyremote.dots.DotEngineRunner
import moe.n4tsu.agyremote.dots.DotMessage
import moe.n4tsu.agyremote.dots.DotRepository
import moe.n4tsu.agyremote.state.Haptics
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.chat.HomePrompts
import moe.n4tsu.agyremote.ui.chat.MarkdownView
import moe.n4tsu.agyremote.ui.chat.durationText
import moe.n4tsu.agyremote.ui.components.AppMenu
import moe.n4tsu.agyremote.ui.components.AppMenuAlign
import moe.n4tsu.agyremote.ui.components.AppMenuHost
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.ProvideGlass
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.glassSource
import moe.n4tsu.agyremote.ui.components.liquidSquish
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.theme.Metrics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Full-screen continuous personal Dot experience:
 * - Infinite scrollable conversation persisted in JSONL
 * - Fluid AGSL aurora background that animates while thinking and freezes when idle
 * - Muse-style avatar reveal animation on open
 * - Tap avatar → opens 5-tab Muse-style Hub
 * - Long-press avatar → quick edit menu (avatar, name, voice, restore account) without altering Google account
 * - Same Liquid Glass bottom composer bar as the main chat
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DotsChatScreen(
    vm: WorkspaceViewModel,
    onClose: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenChat: (String) -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { DotRepository.getInstance(context) }
    val isPt = remember(context, vm.appLanguage) { AppLocalization.isPortuguese(context) }

    val profile by repo.profile.collectAsState()
    val messages by repo.visibleMessages.collectAsState()
    val hasOlder by repo.hasOlderMessages.collectAsState()
    val isThinking by DotEngineRunner.isThinking.collectAsState()
    val liveStatus by DotEngineRunner.statusText.collectAsState()
    val tasks by repo.tasks.collectAsState()

    val accountName = vm.userDisplayName
    val accountAvatarPath by vm.appSettings.userAvatarPath.collectAsState()
    val effectiveName = remember(profile.customName, accountName) { repo.effectiveName(accountName) }
    val effectiveAvatarPath = remember(profile.customAvatarPath, accountAvatarPath) { repo.effectiveAvatarPath(accountAvatarPath) }

    var draft by remember { mutableStateOf("") }
    var showHub by remember { mutableStateOf(false) }
    var showRemotePc by remember { mutableStateOf(false) }
    var showLongPressMenu by remember { mutableStateOf(false) }
    var showEditName by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showNewTask by remember { mutableStateOf(false) }
    var showIdentityDialog by remember { mutableStateOf(false) }
    var revealTick by remember { mutableIntStateOf(1) }

    val listState = rememberLazyListState()

    // Trigger Muse-style avatar reveal each time Dots opens.
    LaunchedEffect(Unit) {
        revealTick++
        DotBackgroundWorker.schedulePeriodic(
            context = context,
            intervalMinutes = profile.backgroundIntervalMinutes,
            enabled = profile.backgroundEnabled && tasks.any { it.enabled },
        )
    }

    // Infinite scroll: load older messages automatically near top.
    val nearTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex <= 2 && hasOlder }
    }
    LaunchedEffect(nearTop) {
        if (nearTop) repo.loadOlderMessages()
    }

    // Keep latest reply visible when new messages stream in.
    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= layout.totalItemsCount - 3) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }

    BackHandler {
        when {
            showRemotePc -> showRemotePc = false
            showHub -> showHub = false
            else -> onClose()
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?.let { bytes -> repo.saveCustomAvatarBytes(bytes) }
                }.getOrNull()
            }
            vm.toast(
                if (saved != null) {
                    if (isPt) "Foto do Dot atualizada" else "Dot photo updated"
                } else {
                    if (isPt) "Erro ao carregar imagem" else "Failed to load image"
                },
            )
        }
    }

    fun sendPrompt(overrideText: String? = null) {
        val text = (overrideText ?: draft).trim()
        if (text.isEmpty() || isThinking) return
        if (overrideText == null) draft = ""
        Haptics.light(context)

        val userMsg = DotMessage(fromUser = true, text = text, source = "chat", status = "done")
        repo.appendMessage(userMsg)

        val replyId = UUID.randomUUID().toString()
        val thinkingMsg = DotMessage(
            id = replyId,
            fromUser = false,
            text = "",
            source = "chat",
            status = "thinking",
        )
        repo.appendMessage(thinkingMsg)

        scope.launch {
            val fullPrompt = repo.buildPromptWithContext(
                userPrompt = text,
                accountDisplayName = accountName,
                isPortuguese = isPt,
                isBackgroundTask = false,
            )
            val result = DotEngineRunner.runTurn(
                context = context,
                prompt = fullPrompt,
                isBackground = false,
                onPartialText = { partial ->
                    repo.upsertMessage(
                        thinkingMsg.copy(
                            text = partial,
                            status = "thinking",
                        ),
                    )
                },
                onPartialThinking = { thought ->
                    repo.upsertMessage(
                        thinkingMsg.copy(
                            thinking = thought,
                            status = "thinking",
                        ),
                    )
                },
            )

            val finalText = when {
                result.text.isNotBlank() -> result.text
                !result.error.isNullOrBlank() -> result.error
                else -> if (isPt) "Concluído." else "Done."
            }
            repo.upsertMessage(
                thinkingMsg.copy(
                    text = finalText,
                    thinking = result.thinking,
                    status = if (result.ok) "done" else "error",
                    seconds = result.seconds,
                    tokens = result.tokens,
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            repo.recordActivity(
                title = text.take(60),
                summary = finalText.lineSequence().firstOrNull { it.isNotBlank() }?.take(140) ?: finalText.take(140),
                kind = DotActivityKind.CHAT,
            )
        }
    }

    fun answerPendingApproval(entry: DotApprovalEntry, allow: Boolean) {
        val choice = if (allow) "allow" else "deny"
        repo.updateApprovalStatus(
            entry.id,
            if (allow) DotApprovalStatus.ALLOWED_ONCE else DotApprovalStatus.DENIED,
        )
        val pendingId = entry.pendingApprovalId
        if (!pendingId.isNullOrBlank()) {
            scope.launch(Dispatchers.IO) {
                val targetDevice = entry.hostId?.let { id -> vm.devices.firstOrNull { it.id == id } }
                    ?: vm.selectedDevice
                runCatching {
                    if (targetDevice == null || targetDevice.isLocal) {
                        moe.n4tsu.agyremote.net.ConnectorClient(
                            vm.localTransport,
                            moe.n4tsu.agyremote.state.PairedDevice.LOCAL_ENDPOINT_ID,
                        ).answer(pendingId, choice)
                    } else {
                        moe.n4tsu.agyremote.net.ConnectorClient(
                            moe.n4tsu.agyremote.net.SharedTransport.get(vm.store.secretKeyHex),
                            targetDevice.ticket,
                        ).answer(pendingId, choice)
                    }
                }
            }
        }
        vm.toast(
            if (allow) {
                if (isPt) "Permissão concedida" else "Permission granted"
            } else {
                if (isPt) "Permissão negada" else "Permission denied"
            },
        )
    }

    ProvideGlass(null) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().glassSource().background(c.surface))
            // Google/Gemini-style animated backdrop ONLY while thinking; stops when done.
            DotsBackdrop(isThinking = isThinking, modifier = Modifier.matchParentSize())

            AppMenuHost(Modifier.fillMaxSize(), base = c.surface) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .imePadding()
                        .navigationBarsPadding(),
                ) {
                    // Header
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlassCircleButton(
                            size = Metrics.HEADER_BUTTON.dp,
                            onClick = onClose,
                            contentDescription = if (isPt) "Voltar" else "Back",
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(20.dp), tint = c.onSurface)
                        }

                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .glass(CircleShape)
                                    .combinedClickable(
                                        onClick = { showHub = true },
                                        onLongClick = {
                                            Haptics.light(context)
                                            showLongPressMenu = true
                                        },
                                    )
                                    .padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DotAvatar(
                                    avatarPath = effectiveAvatarPath,
                                    displayName = effectiveName,
                                    size = 34.dp,
                                    isThinking = isThinking,
                                    revealKey = revealTick,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                    Text(
                                        effectiveName,
                                        style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = when {
                                        isThinking && liveStatus.isNotBlank() -> liveStatus
                                        isThinking -> if (isPt) "Pensando…" else "Thinking…"
                                        tasks.any { it.enabled } -> if (isPt) "24h ativo · ${tasks.count { it.enabled }} tarefa(s)" else "24h active · ${tasks.count { it.enabled }} task(s)"
                                        else -> if (isPt) "Toque para abrir · Segure para editar" else "Tap to open · Hold to edit"
                                    }
                                    Text(
                                        sub,
                                        style = AppType.sans(
                                            11f,
                                            color = if (isThinking) Brand.mint else c.onSurfaceVariant,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            AppMenu(
                                expanded = showLongPressMenu,
                                onDismiss = { showLongPressMenu = false },
                                align = AppMenuAlign.END,
                                width = 236.dp,
                            ) {
                                item(if (isPt) "Mudar avatar" else "Change avatar", Icons.Outlined.PersonOutline) {
                                    runCatching {
                                        avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                }
                                item(if (isPt) "Editar nome" else "Edit name", Icons.Outlined.TextFields) {
                                    showEditName = true
                                }
                                item(if (isPt) "Alterar voz" else "Change voice", Icons.Outlined.GraphicEq) {
                                    showVoicePicker = true
                                }
                                item(if (isPt) "Opções do Dot" else "Dot options", Icons.Outlined.Schedule) {
                                    showIdentityDialog = true
                                }
                                if (!profile.customName.isNullOrBlank() || !profile.customAvatarPath.isNullOrBlank()) {
                                    section()
                                    item(if (isPt) "Restaurar da conta Google" else "Restore from Google", Icons.Outlined.Restore) {
                                        repo.resetIdentityToAccount()
                                        vm.toast(if (isPt) "Identidade restaurada" else "Identity restored")
                                    }
                                }
                            }
                        }

                        GlassCircleButton(
                            size = Metrics.HEADER_BUTTON.dp,
                            onClick = { showHub = true },
                            contentDescription = if (isPt) "Abrir painel do Dot" else "Open Dot hub",
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, null, Modifier.size(20.dp), tint = c.onSurface)
                        }
                    }

                    // Infinite continuous conversation or empty greeting
                    if (messages.isEmpty()) {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            DotAvatar(
                                avatarPath = effectiveAvatarPath,
                                displayName = effectiveName,
                                size = 96.dp,
                                isThinking = isThinking,
                                revealKey = revealTick,
                                showEditBadge = true,
                                onClick = { showHub = true },
                                onLongClick = { showLongPressMenu = true },
                            )
                            Spacer(Modifier.height(16.dp))
                            val greet = HomePrompts.formatShortDisplayName(accountName)?.let {
                                if (isPt) "Olá, $it" else "Hello, $it"
                            } ?: effectiveName
                            Text(greet, style = AppType.sans(26f, FontWeight.Bold, c.onSurface), textAlign = TextAlign.Center)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (isPt) {
                                    "Este é o seu chat infinito com o Dot. Ele lembra suas memórias e pode continuar trabalhando em segundo plano 24h por dia."
                                } else {
                                    "This is your infinite Dot chat. It keeps persistent memory and can run background objectives 24/7."
                                },
                                style = AppType.sans(14.5f, color = c.onSurfaceVariant),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))
                            val starters = if (isPt) {
                                listOf(
                                    "Agendar um objetivo 24h" to { showNewTask = true },
                                    "Resumir o status do meu projeto" to { sendPrompt("Faça um resumo rápido do status atual deste projeto.") },
                                    "Abrir SOUL e Memória" to { showHub = true },
                                )
                            } else {
                                listOf(
                                    "Schedule a 24h goal" to { showNewTask = true },
                                    "Summarize my project status" to { sendPrompt("Give me a quick summary of this project's current status.") },
                                    "Open SOUL & Memory" to { showHub = true },
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                starters.forEach { (label, action) ->
                                    GlassPillButton(text = label, onClick = action)
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (hasOlder) {
                                item(key = "load-older") {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                        GlassPillButton(
                                            text = if (isPt) "Carregar anteriores" else "Load older",
                                            onClick = { repo.loadOlderMessages() },
                                        )
                                    }
                                }
                            }
                            items(messages, key = { it.id }) { msg ->
                                DotMessageBubble(msg = msg, dotName = effectiveName, isPt = isPt)
                            }
                        }
                    }

                    // Bottom Composer (same Liquid Glass pill bar language as normal chat)
                    DotsComposerBar(
                        draft = draft,
                        isThinking = isThinking,
                        isPt = isPt,
                        placeholder = if (isPt) "Pergunte ao $effectiveName…" else "Ask $effectiveName…",
                        onDraftChange = { draft = it },
                        onPlus = { showNewTask = true },
                        onSend = { sendPrompt() },
                        onStop = { DotEngineRunner.stopActiveTurn(context) },
                    )
                }
            }

            // Full-screen Muse-style 5-tab Dot Hub overlay
            AnimatedVisibility(
                visible = showHub,
                enter = slideInHorizontally { it / 2 } + fadeIn(),
                exit = slideOutHorizontally { it / 2 } + fadeOut(),
            ) {
                DotsHubSheet(
                    vm = vm,
                    repo = repo,
                    isThinking = isThinking,
                    revealKey = revealTick + (if (showHub) 100 else 0),
                    onClose = { showHub = false },
                    onOpenTerminal = onOpenTerminal,
                    onOpenRemotePc = { showRemotePc = true },
                    onOpenPlugins = onOpenPlugins,
                    onAnswerPendingApproval = ::answerPendingApproval,
                )
            }

            // Paired PC control panel overlay when launched from Tab 3
            AnimatedVisibility(
                visible = showRemotePc,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                DotsRemotePcScreen(
                    vm = vm,
                    repo = repo,
                    onOpenChat = { id ->
                        showRemotePc = false
                        showHub = false
                        onClose()
                        onOpenChat(id)
                    },
                    onBack = { showRemotePc = false },
                )
            }
        }
    }

    if (showEditName) {
        DotEditNameDialog(
            currentName = profile.customName.orEmpty(),
            hasCustomName = !profile.customName.isNullOrBlank(),
            accountName = accountName,
            isPt = isPt,
            onSave = { repo.setCustomName(it) },
            onDismiss = { showEditName = false },
        )
    }

    if (showVoicePicker) {
        DotVoicePickerDialog(
            currentVoiceId = profile.voiceId,
            dotName = effectiveName,
            isPt = isPt,
            onSelect = { repo.setVoice(it.id) },
            onDismiss = { showVoicePicker = false },
        )
    }

    if (showIdentityDialog) {
        DotIdentityQuickDialog(
            profile = profile,
            accountName = accountName,
            accountAvatarPath = accountAvatarPath,
            effectiveName = effectiveName,
            effectiveAvatarPath = effectiveAvatarPath,
            isPt = isPt,
            onPickAvatar = {
                runCatching {
                    avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            },
            onEditName = { showEditName = true },
            onEditVoice = { showVoicePicker = true },
            onSaveInterval = { interval, enabled, autoApprove ->
                repo.setBackgroundConfig(enabled, interval, autoApprove)
                DotBackgroundWorker.schedulePeriodic(context, interval, enabled && tasks.any { it.enabled })
            },
            onResetToAccount = {
                repo.resetIdentityToAccount()
                vm.toast(if (isPt) "Identidade restaurada da conta Google" else "Identity restored from Google account")
            },
            onDismiss = { showIdentityDialog = false },
        )
    }

    if (showNewTask) {
        DotNewTaskDialog(
            initialObjective = draft,
            isPt = isPt,
            onCreate = { title, objective, kind, intervalMin, dailyHour, runNow ->
                val created = repo.addTask(
                    title = title,
                    objective = objective,
                    scheduleKind = kind,
                    intervalMinutes = intervalMin,
                    dailyHour = dailyHour,
                    runImmediately = runNow,
                )
                repo.recordActivity(
                    title = title,
                    summary = if (isPt) "Objetivo 24h agendado" else "24h objective scheduled",
                    kind = DotActivityKind.TASK,
                    taskId = created.id,
                )
                DotBackgroundWorker.schedulePeriodic(context, profile.backgroundIntervalMinutes, true)
                if (runNow) DotBackgroundWorker.enqueueRunNow(context, created.id)
                draft = ""
                vm.toast(if (isPt) "Objetivo 24h criado" else "24h goal created")
            },
            onDismiss = { showNewTask = false },
        )
    }
}

@Composable
private fun DotMessageBubble(msg: DotMessage, dotName: String, isPt: Boolean) {
    val c = LocalAppColors.current
    var showThought by remember(msg.id) { mutableStateOf(false) }
    val timeText = remember(msg.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
    }

    if (msg.fromUser) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(
                Modifier
                    .widthIn(max = 290.dp)
                    .clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .background(
                        Brush.linearGradient(
                            if (c.isDark) listOf(Color(0xFF134E3A), Color(0xFF0E3930))
                            else listOf(Color(0xFFD1FAE5), Color(0xFFCCFBF1)),
                        ),
                    )
                    .border(0.75.dp, c.connectedGreen.copy(alpha = 0.35f), RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(msg.text, style = AppType.body.copy(color = c.onSurface))
                Text(timeText, style = AppType.sans(10.5f, color = c.onSurfaceMuted), modifier = Modifier.align(Alignment.End))
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(dotName, style = AppType.sans(12.5f, FontWeight.SemiBold, c.connectedGreen))
                if (msg.source != "chat") {
                    Text(
                        if (msg.source == "background") "24h" else (if (isPt) "Agendado" else "Scheduled"),
                        style = AppType.mono(10f, FontWeight.SemiBold, Brand.mint),
                        modifier = Modifier
                            .background(c.connectedGreen.copy(alpha = 0.16f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text(timeText, style = AppType.sans(10.5f, color = c.onSurfaceMuted))
            }

            if (!msg.thinking.isNullOrBlank()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.onSurface.copy(alpha = if (c.isDark) 0.08f else 0.05f))
                        .border(0.5.dp, glassBorderColor(), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().plainClickable { showThought = !showThought },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Psychology, null, Modifier.size(15.dp), tint = c.connectedGreen)
                            Text(if (isPt) "Raciocínio" else "Thinking", style = AppType.sans(12f, FontWeight.Medium, c.connectedGreen))
                        }
                        Icon(
                            if (showThought) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            null,
                            Modifier.size(16.dp),
                            tint = c.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(showThought) {
                        Text(
                            msg.thinking,
                            style = AppType.sans(12.5f, color = c.onSurfaceVariant),
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            if (msg.status == "thinking" && msg.text.isBlank()) {
                Text(
                    if (isPt) "Pensando…" else "Thinking…",
                    style = AppType.sans(14f, color = c.onSurfaceVariant),
                )
            } else {
                MarkdownView(text = msg.text, modifier = Modifier.fillMaxWidth())
            }

            if (msg.status == "done" && (msg.seconds != null || msg.tokens?.hasAny == true)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    msg.seconds?.let { sec ->
                        Text(durationText(sec), style = AppType.mono(11f, color = c.onSurfaceMuted))
                    }
                    msg.tokens?.takeIf { it.hasAny }?.let { tok ->
                        Text("${tok.effectiveTotal} tok", style = AppType.mono(11f, color = c.onSurfaceMuted))
                    }
                }
            }
        }
    }
}

@Composable
private fun DotsComposerBar(
    draft: String,
    isThinking: Boolean,
    isPt: Boolean,
    placeholder: String,
    onDraftChange: (String) -> Unit,
    onPlus: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }

    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(recognizer) {
        onDispose { runCatching { recognizer?.destroy() } }
    }

    fun startDictation() {
        val r = recognizer ?: return
        val base = draft
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true; Haptics.light(context) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { listening = false }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (spoken.isNotBlank()) {
                    val sep = if (base.isBlank() || base.endsWith(" ")) "" else " "
                    onDraftChange(base + sep + spoken)
                }
                listening = false
            }
            override fun onPartialResults(partial: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        runCatching {
            r.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
            )
        }.onFailure { listening = false }
    }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startDictation()
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Metrics.COMPOSER_MARGIN_IDLE.dp)
            .padding(top = 4.dp, bottom = Metrics.COMPOSER_BOTTOM.dp)
            .widthIn(max = Metrics.COMPOSER_MAX_WIDTH.dp)
            .heightIn(min = Metrics.COMPOSER_HEIGHT.dp)
            .glass(RoundedCornerShape((Metrics.COMPOSER_HEIGHT / 2).dp))
            .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(34.dp, 38.dp)
                .liquidSquish()
                .plainClickable(onClick = onPlus),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Add, if (isPt) "Agendar objetivo" else "Schedule goal", Modifier.size(24.dp), tint = c.onSurface.copy(alpha = 0.92f))
        }

        Box(Modifier.weight(1f).heightIn(min = 38.dp), contentAlignment = Alignment.CenterStart) {
            if (draft.isEmpty()) {
                Text(placeholder, style = AppType.body.copy(color = c.onSurfaceVariant.copy(alpha = 0.85f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                textStyle = AppType.body.copy(color = c.onSurface),
                cursorBrush = SolidColor(c.connectedGreen),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
        }

        if (recognizer != null && !isThinking) {
            Box(
                Modifier
                    .size(34.dp, 38.dp)
                    .liquidSquish()
                    .plainClickable {
                        if (listening) {
                            runCatching { recognizer.stopListening() }
                            listening = false
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            startDictation()
                        } else {
                            micPerm.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (listening) Icons.Filled.Mic else Icons.Outlined.MicNone,
                    if (isPt) "Ditar" else "Dictate",
                    Modifier.size(20.dp),
                    tint = if (listening) c.errorRed else c.onSurface.copy(alpha = 0.88f),
                )
            }
        }

        val canSend = draft.isNotBlank()
        val fill = when {
            isThinking -> c.stopButtonFill
            canSend -> c.accentFill
            else -> c.accentFillMuted
        }
        Box(
            Modifier
                .size(38.dp)
                .liquidSquish()
                .background(fill, CircleShape)
                .plainClickable {
                    when {
                        isThinking -> onStop()
                        canSend -> onSend()
                        else -> onPlus()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                isThinking -> Box(Modifier.size(11.dp).background(c.onSurface, RoundedCornerShape(2.5.dp)))
                canSend -> Icon(Icons.Filled.ArrowUpward, if (isPt) "Enviar" else "Send", Modifier.size(18.dp), tint = c.onAccentFill)
                else -> Icon(Icons.Outlined.GraphicEq, if (isPt) "Objetivo 24h" else "24h goal", Modifier.size(19.dp), tint = c.onAccentFill)
            }
        }
    }
}
