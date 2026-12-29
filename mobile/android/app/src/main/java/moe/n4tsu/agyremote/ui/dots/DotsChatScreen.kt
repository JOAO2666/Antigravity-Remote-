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
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.androidworkspace.runtime.AccountProfileResolver
import com.androidworkspace.service.voice.LiveVoiceRuntimeBridge
import com.androidworkspace.ui.i18n.AppLocalization
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.dots.DotActivityKind
import moe.n4tsu.agyremote.dots.DotApprovalEntry
import moe.n4tsu.agyremote.dots.DotApprovalStatus
import moe.n4tsu.agyremote.dots.DotBackgroundWorker
import moe.n4tsu.agyremote.dots.DotEngineRunner
import moe.n4tsu.agyremote.dots.DotMemoryCurator
import moe.n4tsu.agyremote.dots.DotMessage
import moe.n4tsu.agyremote.dots.DotRepository
import moe.n4tsu.agyremote.net.Attachment
import moe.n4tsu.agyremote.net.FileHit
import moe.n4tsu.agyremote.state.DeviceStatus
import moe.n4tsu.agyremote.state.Haptics
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.chat.HomePrompts
import moe.n4tsu.agyremote.ui.chat.MarkdownView
import moe.n4tsu.agyremote.ui.chat.ModePill
import moe.n4tsu.agyremote.ui.chat.durationText
import moe.n4tsu.agyremote.ui.components.AppMenu
import moe.n4tsu.agyremote.ui.components.AppMenuAlign
import moe.n4tsu.agyremote.ui.components.AppMenuHost
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.LocalGlassBackdrop
import moe.n4tsu.agyremote.ui.components.Melt
import moe.n4tsu.agyremote.ui.components.ProvideGlass
import moe.n4tsu.agyremote.ui.components.barEdgeFade
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.glassSource
import moe.n4tsu.agyremote.ui.components.liquidSquish
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.components.readNormalizedAvatarBytes
import moe.n4tsu.agyremote.ui.components.reportEdge
import moe.n4tsu.agyremote.ui.sheets.AddSheet
import moe.n4tsu.agyremote.ui.sheets.ModelPickerSheet
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.theme.Metrics
import moe.n4tsu.agyremote.ui.theme.Motion
import moe.n4tsu.agyremote.ui.workspace.ComposerState
import moe.n4tsu.agyremote.ui.workspace.DraftAttachment
import moe.n4tsu.agyremote.ui.workspace.FileSuggestions
import moe.n4tsu.agyremote.ui.workspace.SlashBar
import moe.n4tsu.agyremote.ui.workspace.atQuery
import moe.n4tsu.agyremote.ui.workspace.compactTitle
import moe.n4tsu.agyremote.ui.workspace.defaultModes
import moe.n4tsu.agyremote.ui.workspace.readableWidth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Full-screen continuous personal Dot experience:
 * - Right-to-left slide transition on open and when tapping the Dot photo/Hub
 * - Normal AGY chat aurora curtains + green `AuroraRibbons` light curves + `HeaderGlow` thinking motion
 *   that moves while thinking and stops completely once the response is delivered
 * - Liquid Glass Model & Effort Selector in the header
 * - Full normal chat `+` (`AddSheet`) resources, attachments, `@` file context, `/` slash commands,
 *   Mode pill, dictation, and Live Voice in the bottom composer
 * - Automatic on-device `MEMORY.md` & `SOUL.md` curation via [DotMemoryCurator]
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DotsChatScreen(
    vm: WorkspaceViewModel,
    onClose: () -> Unit,
    onOpenTool: (String) -> Unit,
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
    val liveVoiceState by LiveVoiceRuntimeBridge.voiceState.collectAsState()

    val accountName = vm.userDisplayName?.takeIf { AccountProfileResolver.isValidAccountDisplayName(it) }
    val accountAvatarPath by vm.appSettings.userAvatarPath.collectAsState()
    val effectiveName = remember(profile.customName, accountName) { repo.effectiveName(accountName) }
    val effectiveAvatarPath = remember(profile.customAvatarPath, accountAvatarPath) { repo.effectiveAvatarPath(accountAvatarPath) }

    // Standalone composer state + FIFO message queue for Dots (independent of main chat draft)
    val dotsComposer = remember { ComposerState() }
    val dotsQueue = remember { androidx.compose.runtime.mutableStateListOf<QueuedDotPrompt>() }
    var dotStopRequested by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val keyboardUp = imeBottom > 0.dp

    var showHub by remember { mutableStateOf(false) }
    var showRemotePc by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showLongPressMenu by remember { mutableStateOf(false) }
    var showEditName by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showNewTask by remember { mutableStateOf(false) }
    var showIdentityDialog by remember { mutableStateOf(false) }
    var revealTick by remember { mutableIntStateOf(1) }
    var hubRevealTick by remember { mutableIntStateOf(100) }

    val listState = rememberLazyListState()

    fun openHubWithAnimation() {
        hubRevealTick++
        showHub = true
    }

    // Trigger Muse-style avatar reveal + ensure Google profile is refreshed when Dots opens.
    LaunchedEffect(Unit) {
        revealTick++
        val missingAvatar = !com.androidworkspace.runtime.AccountProfileResolver.hasValidCachedAvatar(accountAvatarPath)
        if (vm.isLocalSelected && (accountName.isNullOrBlank() || missingAvatar)) {
            vm.refreshLocalAccountProfile(forceNetwork = true)
        }
        DotBackgroundWorker.schedulePeriodic(
            context = context,
            intervalMinutes = profile.backgroundIntervalMinutes,
            enabled = profile.backgroundEnabled && tasks.any { it.enabled },
        )
    }

    val nearTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex <= 2 && hasOlder }
    }
    LaunchedEffect(nearTop) {
        if (nearTop) repo.loadOlderMessages()
    }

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
                readNormalizedAvatarBytes(context, uri)?.let { bytes -> repo.saveCustomAvatarBytes(bytes) }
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

    fun handleLocalSlashIfApplicable(trimmed: String): Boolean {
        val cmd = trimmed.split(Regex("\\s+")).firstOrNull()?.lowercase(Locale.ROOT) ?: return false
        return when (cmd) {
            "/schedule" -> { showNewTask = true; true }
            "/diff" -> { onOpenTool("diff"); true }
            "/search" -> { onOpenTool("code_search"); true }
            "/artifacts" -> { onOpenTool("artifacts"); true }
            "/swarm" -> { onOpenTool("swarm"); true }
            "/voice" -> { onOpenTool("voice"); true }
            "/terminal" -> { onOpenTool("terminal"); true }
            "/todo" -> { onOpenTool("todo"); true }
            "/logs" -> { onOpenTool("logs"); true }
            else -> false
        }
    }

    fun sendPrompt(overrideText: String? = null, overrideAttachments: List<Attachment>? = null) {
        val rawDraft = overrideText ?: dotsComposer.value.text
        val text = rawDraft.trim()
        val attachmentsSnap = overrideAttachments ?: if (overrideText == null) dotsComposer.attachments.toList() else emptyList()
        if (text.isEmpty() && attachmentsSnap.isEmpty()) return

        if (overrideText == null && attachmentsSnap.isEmpty() && handleLocalSlashIfApplicable(text)) {
            dotsComposer.value = TextFieldValue("")
            return
        }

        if (isThinking) {
            val queued = moe.n4tsu.agyremote.state.ChatPromptQueue.enqueue(
                dotsQueue,
                QueuedDotPrompt(UUID.randomUUID().toString(), text, attachmentsSnap),
            )
            if (queued) {
                if (overrideText == null) {
                    dotsComposer.value = TextFieldValue("")
                    dotsComposer.attachments.clear()
                }
                Haptics.light(context)
                vm.toast(if (isPt) "Na fila (${dotsQueue.size})" else "Queued (${dotsQueue.size})")
            } else {
                vm.toast(
                    if (isPt) "Fila cheia (máx. ${moe.n4tsu.agyremote.state.ChatPromptQueue.MAX_SIZE})"
                    else "Queue full (max ${moe.n4tsu.agyremote.state.ChatPromptQueue.MAX_SIZE})",
                )
            }
            return
        }

        if (overrideText == null) {
            dotsComposer.value = TextFieldValue("")
            dotsComposer.attachments.clear()
        }
        dotStopRequested = false
        Haptics.light(context)

        val displayUserText = text.ifEmpty {
            if (isPt) "Analise o anexo enviado." else "Analyze the attached file."
        }
        val attachmentLabels = attachmentsSnap.map { a -> a.path?.substringAfterLast('/') ?: a.name }
        val userMsg = DotMessage(
            fromUser = true,
            text = displayUserText,
            source = "chat",
            status = "done",
            attachmentNames = attachmentLabels,
        )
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
                userPrompt = displayUserText,
                accountDisplayName = accountName,
                isPortuguese = isPt,
                isBackgroundTask = false,
            )
            val result = DotEngineRunner.runTurn(
                context = context,
                prompt = fullPrompt,
                attachments = attachmentsSnap,
                isBackground = false,
                onPartialText = { partial ->
                    repo.upsertMessage(
                        thinkingMsg.copy(
                            text = DotMemoryCurator.stripCurationTags(partial),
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

            val rawReply = when {
                result.text.isNotBlank() -> result.text
                !result.error.isNullOrBlank() -> result.error
                else -> if (isPt) "Concluído." else "Done."
            }
            val curation = withContext(Dispatchers.IO) {
                if (result.ok) {
                    DotMemoryCurator.observeTurn(
                        repo = repo,
                        userText = displayUserText,
                        assistantText = rawReply,
                        source = "dots_chat",
                    )
                } else null
            }
            val finalText = curation?.cleanAssistantText?.ifBlank { rawReply } ?: DotMemoryCurator.stripCurationTags(rawReply)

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
                title = displayUserText.take(60),
                summary = finalText.lineSequence().firstOrNull { it.isNotBlank() }?.take(140) ?: finalText.take(140),
                kind = DotActivityKind.CHAT,
            )
            if (curation?.soulUpdated == true) {
                vm.toast(if (isPt) "$effectiveName atualizou seu SOUL.md" else "$effectiveName updated SOUL.md")
            }

            val next = moe.n4tsu.agyremote.state.ChatPromptQueue.dequeueIfReady(
                queue = dotsQueue,
                isBusy = DotEngineRunner.isThinking.value,
                wasStoppedByUser = dotStopRequested,
                isSameContext = true,
            )
            if (next != null) {
                sendPrompt(overrideText = next.text, overrideAttachments = next.attachments)
            }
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

    val dotsHaze = remember { HazeState() }
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var composerHeight by remember { mutableIntStateOf(0) }
    var composerTop by remember { mutableFloatStateOf(0f) }

    ProvideGlass(dotsHaze) {
        AppMenuHost(Modifier.fillMaxSize(), base = c.surface) {
            Box(Modifier.fillMaxSize()) {
                // Recorded backdrop layer: aurora curtains + scrolling messages.
                Box(
                    Modifier
                        .fillMaxSize()
                        .hazeSource(dotsHaze)
                        .glassSource()
                        .background(c.surface),
                ) {
                    // Prevent controls inside the recorded layer from sampling themselves.
                    CompositionLocalProvider(LocalGlassBackdrop provides null) {
                        DotsBackdrop(
                            isThinking = isThinking,
                            keyboardUp = keyboardUp,
                            keyboardHeight = imeBottom,
                            typingTick = dotsComposer.typingTick,
                            hasMessages = messages.isNotEmpty(),
                            swellKey = revealTick,
                            modifier = Modifier.fillMaxSize(),
                        )

                        if (messages.isNotEmpty()) {
                            val composerDp = with(density) { composerHeight.toDp() }
                            val headerEdge = with(density) { (statusTop + Metrics.HEADER_HEIGHT.dp + 12.dp).toPx() }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .align(Alignment.TopCenter)
                                    .readableWidth()
                                    .barEdgeFade(headerEdge, composerTop.takeIf { it > 0f }),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = statusTop + Metrics.HEADER_HEIGHT.dp + 22.dp,
                                    bottom = composerDp + 18.dp,
                                ),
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

                        // Subtle header fade over scrolling messages (matching main chat).
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(statusTop + Metrics.HEADER_HEIGHT.dp + 26.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0f to c.surface,
                                        0.55f to c.surface.copy(alpha = 0.85f),
                                        1f to c.surface.copy(alpha = 0f),
                                    ),
                                ),
                        )
                    }
                }

                // Home greeting & Liquid Glass starter pills sit OUTSIDE the recorded layer so they refract the live aurora.
                if (messages.isEmpty()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .readableWidth()
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(
                                top = statusTop + Metrics.HEADER_HEIGHT.dp + 12.dp,
                                bottom = with(density) { composerHeight.toDp() } + 8.dp,
                            )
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
                            onClick = ::openHubWithAnimation,
                            onLongClick = { showLongPressMenu = true },
                        )
                        Spacer(Modifier.height(14.dp))
                        val greetName = effectiveName.ifBlank {
                            HomePrompts.formatShortDisplayName(accountName) ?: "Ultron"
                        }
                        Text(greetName, style = AppType.sans(25f, FontWeight.Bold, c.onSurface), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        if (!keyboardUp) {
                            Text(
                                if (isPt) {
                                    "Seu agente contínuo — aprende com você e segue trabalhando em segundo plano."
                                } else {
                                    "Your always-on agent — learns with you and keeps working in the background."
                                },
                                style = AppType.sans(14f, color = c.onSurfaceVariant),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 310.dp),
                            )
                            Spacer(Modifier.height(20.dp))
                            val starters = if (isPt) {
                                listOf(
                                    "Agendar um objetivo 24h" to { showNewTask = true },
                                    "Resumir o status do meu projeto" to { sendPrompt("Faça um resumo rápido do status atual deste projeto.") },
                                    "Personalidade e memória" to ::openHubWithAnimation,
                                )
                            } else {
                                listOf(
                                    "Schedule a 24h goal" to { showNewTask = true },
                                    "Summarize my project status" to { sendPrompt("Give me a quick summary of this project's current status.") },
                                    "Personality & memory" to ::openHubWithAnimation,
                                )
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                starters.forEach { (label, action) ->
                                    GlassPillButton(text = label, onClick = action)
                                }
                            }
                        }
                    }
                }

                // Floating Header with real Liquid Glass capsules (balanced weights so Ultron never clips to "...")
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassCircleButton(
                        size = Metrics.HEADER_BUTTON.dp,
                        onClick = onClose,
                        contentDescription = if (isPt) "Voltar" else "Back",
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(20.dp), tint = c.onSurface)
                    }

                    // Dot Identity Capsule (tap -> right-to-left Hub + photo animation; hold -> quick edit)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Row(
                            Modifier
                                .glass(CircleShape)
                                .combinedClickable(
                                    onClick = ::openHubWithAnimation,
                                    onLongClick = {
                                        Haptics.light(context)
                                        showLongPressMenu = true
                                    },
                                )
                                .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            DotAvatar(
                                avatarPath = effectiveAvatarPath,
                                displayName = effectiveName,
                                size = 32.dp,
                                isThinking = isThinking,
                                revealKey = revealTick,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                Text(
                                    effectiveName,
                                    style = AppType.sans(14f, FontWeight.SemiBold, c.onSurface),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = when {
                                    isThinking && liveStatus.isNotBlank() -> liveStatus
                                    isThinking -> if (isPt) "Pensando…" else "Thinking…"
                                    tasks.any { it.enabled } -> if (isPt) "24h · ${tasks.count { it.enabled }} ativa" else "24h · ${tasks.count { it.enabled }} on"
                                    else -> if (isPt) "Ativo" else "Online"
                                }
                                Text(
                                    sub,
                                    style = AppType.sans(
                                        10.5f,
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
                            align = AppMenuAlign.START,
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

                    // Compact Model Selector Pill so identity capsule stays readable even for long model names
                    val modelLabel = vm.selectedModel?.compactTitle ?: (if (isPt) "Modelo" else "Model")
                    Row(
                        Modifier
                            .height(Metrics.HEADER_BUTTON.dp)
                            .glass(CircleShape)
                            .plainClickable {
                                Haptics.light(context)
                                showModelSheet = true
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (vm.status == DeviceStatus.CONNECTED) {
                            Box(Modifier.size(6.dp).background(c.connectedGreen, CircleShape))
                        }
                        Text(
                            text = modelLabel,
                            style = AppType.sans(12f, FontWeight.Medium, c.onSurface),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 86.dp),
                        )
                        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(14.dp), tint = c.onSurfaceVariant)
                    }

                    GlassCircleButton(
                        size = Metrics.HEADER_BUTTON.dp,
                        onClick = ::openHubWithAnimation,
                        contentDescription = if (isPt) "Abrir painel do Dot" else "Open Dot hub",
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, null, Modifier.size(20.dp), tint = c.onSurface)
                    }
                }

                // Floating Bottom Composer with real Liquid Glass refracting the luminous aurora curves & messages
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .readableWidth()
                        .imePadding()
                        .navigationBarsPadding()
                        .onSizeChanged { composerHeight = it.height }
                        .reportEdge(bottom = false) { composerTop = it },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DotsFullComposer(
                        vm = vm,
                        state = dotsComposer,
                        queuedPrompts = dotsQueue,
                        isEmptyChat = messages.isEmpty(),
                        isThinking = isThinking,
                        isPt = isPt,
                        liveVoiceActive = liveVoiceState.isActive,
                        placeholder = if (isPt) "Perguntar ao $effectiveName" else "Ask $effectiveName",
                        onPlus = { showAddSheet = true },
                        onSend = { sendPrompt() },
                        onStop = {
                            dotStopRequested = true
                            DotEngineRunner.stopActiveTurn(context)
                        },
                        onRemoveQueued = { id -> dotsQueue.removeAll { it.id == id } },
                        onClearQueue = { dotsQueue.clear() },
                        onLiveVoice = { onOpenTool("voice") },
                    )
                }
            }
        }
    }

    // Full-screen Muse-style 5-tab Dot Hub overlay — RIGHT-TO-LEFT animation + photo reveal!
    AnimatedVisibility(
        visible = showHub,
        enter = slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220)),
        exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
    ) {
        DotsHubSheet(
            vm = vm,
            repo = repo,
            isThinking = isThinking,
            revealKey = hubRevealTick,
            onClose = { showHub = false },
            onOpenTerminal = { onOpenTool("terminal") },
            onOpenRemotePc = { showRemotePc = true },
            onOpenPlugins = { onOpenTool("plugins") },
            onAnswerPendingApproval = ::answerPendingApproval,
        )
    }

    // Paired PC control panel overlay — RIGHT-TO-LEFT animation
    AnimatedVisibility(
        visible = showRemotePc,
        enter = slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220)),
        exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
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

    if (showAddSheet) {
        AddSheet(
            vm = vm,
            composer = dotsComposer,
            onOpenTool = onOpenTool,
            onScheduleDotTask = { showNewTask = true },
            onDismiss = { showAddSheet = false },
        )
    }

    if (showModelSheet) {
        ModelPickerSheet(
            vm = vm,
            onSignIn = { vm.requestLocalSignIn() },
            onDismiss = { showModelSheet = false },
        )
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
            initialObjective = dotsComposer.value.text,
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
                dotsComposer.value = TextFieldValue("")
                vm.toast(if (isPt) "Objetivo 24h criado" else "24h goal created")
            },
            onDismiss = { showNewTask = false },
        )
    }
}

private data class QueuedDotPrompt(
    val id: String,
    val text: String,
    val attachments: List<Attachment>,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DotMessageBubble(msg: DotMessage, dotName: String, isPt: Boolean) {
    val c = LocalAppColors.current
    var showThought by remember(msg.id) { mutableStateOf(false) }
    val timeText = remember(msg.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
    }

    if (msg.fromUser) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            moe.n4tsu.agyremote.ui.chat.UserMessageGlassBubble(
                modifier = Modifier.widthIn(max = 296.dp),
            ) {
                if (msg.attachmentNames.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        msg.attachmentNames.forEach { name ->
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = if (c.isDark) 0.28f else 0.08f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Outlined.AttachFile, null, Modifier.size(12.dp), tint = Brand.mint)
                                Text(name, style = AppType.mono(11f, color = moe.n4tsu.agyremote.ui.chat.userBubbleTextColor()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Text(
                    msg.text,
                    style = AppType.body.copy(
                        color = moe.n4tsu.agyremote.ui.chat.userBubbleTextColor(),
                        lineHeight = 22.5.sp,
                    ),
                )
                Text(
                    timeText,
                    style = AppType.sans(10.5f, color = moe.n4tsu.agyremote.ui.chat.userBubbleTextColor().copy(alpha = 0.65f)),
                    modifier = Modifier.align(Alignment.End),
                )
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
private fun DotsFullComposer(
    vm: WorkspaceViewModel,
    state: ComposerState,
    queuedPrompts: List<QueuedDotPrompt>,
    isEmptyChat: Boolean,
    isThinking: Boolean,
    isPt: Boolean,
    liveVoiceActive: Boolean,
    placeholder: String,
    onPlus: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRemoveQueued: (String) -> Unit,
    onClearQueue: () -> Unit,
    onLiveVoice: () -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val draftText = state.value.text
    val canSubmit = draftText.isNotBlank() || state.attachments.isNotEmpty()
    val margin = (if (state.focused || canSubmit) Metrics.COMPOSER_MARGIN_FOCUSED else Metrics.COMPOSER_MARGIN_IDLE).dp

    // Live `@` file search just like normal chat
    val query = atQuery(draftText)
    var files by remember { mutableStateOf<List<FileHit>>(emptyList()) }
    LaunchedEffect(query) {
        if (query == null) {
            files = emptyList()
            return@LaunchedEffect
        }
        delay(150)
        files = vm.searchFiles(query).take(6)
    }

    // Live `/` slash commands matching current draft
    val matchingCommands = remember(draftText, vm.commands) {
        val t = draftText.trim()
        if (!t.startsWith("/") || t.contains(' ')) emptyList()
        else {
            val q = t.drop(1).lowercase(Locale.ROOT)
            val all = vm.commands
            if (q.isEmpty()) all.take(8)
            else all.filter { it.name.lowercase(Locale.ROOT).contains(q) || it.description.orEmpty().lowercase(Locale.ROOT).contains(q) }
        }
    }

    val modesVisible = !isThinking && matchingCommands.isEmpty() && (isEmptyChat || state.focused)

    var listening by remember { mutableStateOf(false) }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(recognizer) {
        onDispose { runCatching { recognizer?.destroy() } }
    }

    fun startDictation() {
        val r = recognizer ?: return
        val base = state.value.text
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
                    val next = base + sep + spoken
                    state.value = TextFieldValue(next, TextRange(next.length))
                    state.typingTick++
                }
                listening = false
            }
            override fun onPartialResults(partial: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        runCatching {
            r.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
            )
        }.onFailure { listening = false }
    }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startDictation()
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = Metrics.COMPOSER_BOTTOM.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Melt(query != null && files.isNotEmpty()) {
            FileSuggestions(files, Modifier.padding(horizontal = margin)) { f ->
                val next = draftText.dropLastWhile { !it.isWhitespace() } + "@" + f.path + " "
                state.value = TextFieldValue(next, TextRange(next.length))
                state.typingTick++
                if (state.attachments.none { it.path == f.path }) {
                    state.attachments.add(Attachment("file", f.path.substringAfterLast('/'), path = f.path))
                }
                files = emptyList()
            }
        }

        AnimatedVisibility(
            matchingCommands.isNotEmpty(),
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            SlashBar(matchingCommands.map { it.name to it.description }) { name ->
                var rest = draftText
                if (rest.startsWith("/")) rest = rest.dropWhile { !it.isWhitespace() }.trimStart(' ')
                val next = "/$name $rest"
                state.value = TextFieldValue(next, TextRange(next.length))
                state.typingTick++
            }
        }

        AnimatedVisibility(
            modesVisible,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            ModePill(vm.modes.ifEmpty { defaultModes() }, vm.currentModeId, { id -> vm.selectMode(id) })
        }

        // Stacked follow-up queue chips
        AnimatedVisibility(queuedPrompts.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = margin),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                queuedPrompts.forEachIndexed { idx, q ->
                    Row(
                        Modifier
                            .glass(CircleShape)
                            .border(0.75.dp, c.connectedGreen.copy(alpha = 0.42f), CircleShape)
                            .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(18.dp)
                                .background(c.connectedGreen.copy(alpha = if (c.isDark) 0.28f else 0.20f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${idx + 1}",
                                style = AppType.mono(10f, FontWeight.Bold, c.connectedGreen),
                                maxLines = 1,
                            )
                        }
                        Text(
                            moe.n4tsu.agyremote.state.ChatPromptQueue.compactDisplayLabel(
                                q.text,
                                if (isPt) "Anexo" else "Attachment",
                            ),
                            style = AppType.sans(12f, FontWeight.Medium, c.onSurface),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 170.dp),
                        )
                        Icon(
                            androidx.compose.material.icons.Icons.Filled.Close,
                            contentDescription = if (isPt) "Remover" else "Remove",
                            modifier = Modifier.size(16.dp).plainClickable {
                                Haptics.light(context)
                                onRemoveQueued(q.id)
                            },
                            tint = c.onSurfaceVariant,
                        )
                    }
                }
                if (queuedPrompts.size >= 2) {
                    Row(
                        Modifier
                            .glass(CircleShape)
                            .plainClickable {
                                Haptics.light(context)
                                onClearQueue()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (isPt) "Limpar" else "Clear",
                            style = AppType.sans(11.5f, FontWeight.Medium, c.onSurfaceVariant),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Composer Liquid Glass Plate (identical modifier chain to main chat Composer.kt)
        Column(
            Modifier
                .padding(horizontal = margin)
                .widthIn(max = Metrics.COMPOSER_MAX_WIDTH.dp)
                .fillMaxWidth()
                .heightIn(min = Metrics.COMPOSER_HEIGHT.dp)
                .glass(RoundedCornerShape((Metrics.COMPOSER_HEIGHT / 2).dp))
                .animateContentSize(Motion.inputMorph()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.attachments.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    state.attachments.forEach { a ->
                        key(a.id) {
                            DraftAttachment(a) {
                                Haptics.light(context)
                                state.attachments.removeAll { it.id == a.id }
                            }
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 14.dp,
                        end = 10.dp,
                        top = if (state.attachments.isEmpty()) 9.dp else 2.dp,
                        bottom = 9.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(34.dp, 38.dp)
                        .liquidSquish()
                        .plainClickable {
                            Haptics.light(context)
                            onPlus()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Add, if (isPt) "Adicionar ao AGY" else "Add to AGY", Modifier.size(24.dp), tint = c.onSurface.copy(alpha = 0.92f))
                }

                Box(Modifier.weight(1f).heightIn(min = 38.dp), contentAlignment = Alignment.CenterStart) {
                    if (draftText.isEmpty()) {
                        Text(placeholder, style = AppType.body.copy(color = c.onSurfaceVariant.copy(alpha = 0.88f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = state.value,
                        onValueChange = { v ->
                            if (v.text != state.value.text) state.typingTick++
                            state.value = v
                        },
                        textStyle = AppType.body.copy(color = c.onSurface),
                        cursorBrush = SolidColor(c.connectedGreen),
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .focusRequester(state.focusRequester)
                            .onFocusChanged { state.focused = it.isFocused },
                    )
                }

                // Compact stop button appears next to Send while thinking so users can stack follow-up questions.
                AnimatedVisibility(
                    isThinking && canSubmit,
                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                    exit = fadeOut() + scaleOut(targetScale = 0.85f),
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .liquidSquish()
                            .background(c.stopButtonFill, CircleShape)
                            .plainClickable {
                                Haptics.light(context)
                                onStop()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(10.dp).background(c.onSurface, RoundedCornerShape(2.5.dp)))
                    }
                }

                if (recognizer != null && (!isThinking || listening)) {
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

                val queueMode = isThinking && canSubmit
                val fill = when {
                    queueMode -> c.connectedGreen
                    isThinking -> c.stopButtonFill
                    canSubmit -> c.accentFill
                    liveVoiceActive -> Brand.mint
                    else -> c.accentFill
                }
                Box(
                    Modifier
                        .size(38.dp)
                        .liquidSquish()
                        .background(fill, CircleShape)
                        .plainClickable {
                            if (listening) {
                                runCatching { recognizer?.stopListening() }
                                listening = false
                            }
                            Haptics.light(context)
                            when {
                                queueMode -> onSend()
                                isThinking -> onStop()
                                canSubmit -> onSend()
                                else -> onLiveVoice()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        queueMode -> Icon(
                            Icons.Filled.ArrowUpward,
                            if (isPt) "Enfileirar" else "Queue",
                            Modifier.size(18.dp),
                            tint = Color(0xFF042614),
                        )
                        isThinking -> Box(Modifier.size(11.dp).background(c.onSurface, RoundedCornerShape(2.5.dp)))
                        canSubmit -> Icon(Icons.Filled.ArrowUpward, if (isPt) "Enviar" else "Send", Modifier.size(18.dp), tint = c.onAccentFill)
                        else -> Icon(
                            Icons.Rounded.GraphicEq,
                            if (isPt) "Voz ao Vivo" else "Live Voice",
                            Modifier.size(20.dp),
                            tint = if (liveVoiceActive) Color(0xFF062620) else c.onAccentFill,
                        )
                    }
                }
            }
        }
    }
}
