package moe.n4tsu.agyremote.ui.dots

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.ui.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.dots.DotActivityItem
import moe.n4tsu.agyremote.dots.DotActivityKind
import moe.n4tsu.agyremote.dots.DotApprovalEntry
import moe.n4tsu.agyremote.dots.DotApprovalStatus
import moe.n4tsu.agyremote.dots.DotBackgroundWorker
import moe.n4tsu.agyremote.dots.DotProfile
import moe.n4tsu.agyremote.dots.DotRepository
import moe.n4tsu.agyremote.dots.DotScheduleKind
import moe.n4tsu.agyremote.dots.DotTask
import moe.n4tsu.agyremote.dots.DotTaskStatus
import moe.n4tsu.agyremote.state.DeviceStatus
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.components.AppMenu
import moe.n4tsu.agyremote.ui.components.AppMenuAlign
import moe.n4tsu.agyremote.ui.components.AppMenuHost
import moe.n4tsu.agyremote.ui.components.AppToggle
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.GlassSectionCard
import moe.n4tsu.agyremote.ui.components.ProvideGlass
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.glassSource
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.components.readNormalizedAvatarBytes
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.workspace.compactTitle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Meta Muse-inspired 5-tab Dot control center styled in AGY's cohesive Liquid Glass aesthetic:
 * 0. Tarefas & Atividades (Hoje / Ontem / Anteriores)
 * 1. Histórico de aprovações
 * 2. Terminal local (or Tela do PC when paired with a PC)
 * 3. Identidade (IDENTITY.md, SOUL.md & MEMORY.md full-screen pages)
 * 4. Email & Canal
 */
@Composable
fun DotsHubSheet(
    vm: WorkspaceViewModel,
    repo: DotRepository,
    isThinking: Boolean,
    revealKey: Int,
    onClose: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenRemotePc: () -> Unit,
    onOpenPlugins: () -> Unit,
    onAnswerPendingApproval: (DotApprovalEntry, Boolean) -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPt = remember(context, vm.appLanguage) { AppLocalization.isPortuguese(context) }

    val profile by repo.profile.collectAsState()
    val tasks by repo.tasks.collectAsState()
    val activities by repo.activities.collectAsState()
    val approvals by repo.approvals.collectAsState()
    val accountName = vm.userDisplayName?.takeIf {
        com.androidworkspace.runtime.AccountProfileResolver.isValidAccountDisplayName(it)
    }
    val accountAvatarPath by vm.appSettings.userAvatarPath.collectAsState()
    val accountEmail by vm.appSettings.userAccountEmail.collectAsState()

    val effectiveName = remember(profile.customName, accountName) {
        repo.effectiveName(accountName)
    }
    val effectiveAvatarPath = remember(profile.customAvatarPath, accountAvatarPath) {
        repo.effectiveAvatarPath(accountAvatarPath)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var avatarMenuOpen by remember { mutableStateOf(false) }
    var showEditName by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showIdentityDialog by remember { mutableStateOf(false) }
    var showNewTask by remember { mutableStateOf(false) }
    var showShareAvatar by remember { mutableStateOf(false) }
    var activeDoc by remember { mutableStateOf<DotDocumentKind?>(null) }
    var lastOpenedDoc by remember { mutableStateOf(DotDocumentKind.SOUL) }

    BackHandler(enabled = activeDoc != null) {
        activeDoc = null
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                readNormalizedAvatarBytes(context, uri)?.let { bytes -> repo.saveCustomAvatarBytes(bytes) }
            }
            if (saved != null) {
                vm.toast(if (isPt) "Avatar do Dot atualizado" else "Dot avatar updated")
            } else {
                vm.toast(if (isPt) "Não foi possível carregar a imagem" else "Could not load image")
            }
        }
    }

    fun pickAvatar() {
        runCatching {
            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.onFailure {
            vm.toast(if (isPt) "Seletor de imagens indisponível" else "Image picker unavailable")
        }
    }

    fun openDocument(kind: DotDocumentKind) {
        lastOpenedDoc = kind
        activeDoc = kind
    }

    ProvideGlass(null) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().glassSource().background(c.surface))
            DotsBackdrop(
                isThinking = isThinking,
                hasMessages = true,
                swellKey = revealKey,
                modifier = Modifier.matchParentSize(),
            )

            AppMenuHost(Modifier.fillMaxSize(), base = c.surface) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Top bar (X left, Share Avatar right — matching Muse layout)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassCircleButton(
                            size = 44.dp,
                            onClick = onClose,
                            contentDescription = if (isPt) "Fechar" else "Close",
                        ) {
                            Icon(Icons.Outlined.Close, null, Modifier.size(22.dp), tint = c.onSurface)
                        }
                        GlassCircleButton(
                            size = 44.dp,
                            onClick = { showShareAvatar = true },
                            contentDescription = if (isPt) "Compartilhar meu avatar" else "Share my avatar",
                        ) {
                            Icon(Icons.Outlined.IosShare, null, Modifier.size(20.dp), tint = c.onSurface)
                        }
                    }

                    // Centered Muse-animated avatar + floating menu on tap + full editor on long-press
                    Box(contentAlignment = Alignment.Center) {
                        DotAvatar(
                            avatarPath = effectiveAvatarPath,
                            displayName = effectiveName,
                            size = 104.dp,
                            isThinking = isThinking,
                            revealKey = revealKey,
                            showEditBadge = true,
                            onClick = { avatarMenuOpen = true },
                            onLongClick = { showIdentityDialog = true },
                        )
                        AppMenu(
                            expanded = avatarMenuOpen,
                            onDismiss = { avatarMenuOpen = false },
                            align = AppMenuAlign.END,
                            width = 236.dp,
                        ) {
                            item(
                                title = if (isPt) "Mudar avatar" else "Change avatar",
                                icon = Icons.Outlined.PersonOutline,
                                onClick = ::pickAvatar,
                            )
                            item(
                                title = if (isPt) "Editar nome" else "Edit name",
                                icon = Icons.Outlined.TextFields,
                                onClick = { showEditName = true },
                            )
                            item(
                                title = if (isPt) "Alterar voz" else "Change voice",
                                icon = Icons.Outlined.GraphicEq,
                                onClick = { showVoicePicker = true },
                            )
                            item(
                                title = if (isPt) "Compartilhar avatar" else "Share avatar",
                                icon = Icons.Outlined.IosShare,
                                onClick = { showShareAvatar = true },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = effectiveName,
                        style = AppType.sans(22f, FontWeight.Bold, c.onSurface),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )

                    Spacer(Modifier.height(16.dp))

                    // 5-icon Liquid Glass Capsule Tab Bar
                    val tabIcons = listOf(
                        Icons.AutoMirrored.Outlined.FormatListBulleted to (if (isPt) "Tarefas" else "Tasks"),
                        Icons.Outlined.VerifiedUser to (if (isPt) "Aprovações" else "Approvals"),
                        Icons.Outlined.DesktopWindows to (if (vm.isLocalSelected) "Terminal" else "PC"),
                        Icons.Outlined.Fingerprint to (if (isPt) "Identidade" else "Identity"),
                        Icons.Outlined.Email to "Email",
                    )
                    Row(
                        Modifier
                            .padding(horizontal = 18.dp)
                            .fillMaxWidth()
                            .height(54.dp)
                            .glass(CircleShape)
                            .padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tabIcons.forEachIndexed { idx, (icon, desc) ->
                            val selected = selectedTab == idx
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) {
                                            if (c.isDark) Color.White.copy(alpha = 0.14f) else c.connectedGreen.copy(alpha = 0.16f)
                                        } else Color.Transparent,
                                    )
                                    .plainClickable { selectedTab = idx },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = desc,
                                    tint = if (selected) {
                                        if (c.isDark) Brand.mint else c.connectedGreen
                                    } else c.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Animated Tab Body (right-to-left when advancing tabs)
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val forward = targetState > initialState
                            (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { if (forward) it else -it } + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { if (forward) -it else it } + fadeOut(tween(150)))
                        },
                        label = "dotsHubTab",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) { tab ->
                        when (tab) {
                            0 -> TasksAndActivityTab(
                                tasks = tasks,
                                activities = activities,
                                isPt = isPt,
                                onAddTask = { showNewTask = true },
                                onRunNow = { task ->
                                    DotBackgroundWorker.enqueueRunNow(context, task.id)
                                    vm.toast(if (isPt) "Executando em segundo plano…" else "Running in background…")
                                },
                                onToggleTask = { task, enabled ->
                                    repo.updateTask(task.id) {
                                        it.copy(
                                            enabled = enabled,
                                            status = if (enabled) DotTaskStatus.SCHEDULED else DotTaskStatus.PAUSED,
                                        )
                                    }
                                    DotBackgroundWorker.schedulePeriodic(
                                        context,
                                        profile.backgroundIntervalMinutes,
                                        profile.backgroundEnabled && (enabled || tasks.any { it.id != task.id && it.enabled }),
                                    )
                                },
                                onDeleteTask = { task -> repo.deleteTask(task.id) },
                            )
                            1 -> ApprovalsHistoryTab(
                                approvals = approvals,
                                isPt = isPt,
                                onAllow = { onAnswerPendingApproval(it, true) },
                                onDeny = { onAnswerPendingApproval(it, false) },
                                onClear = { repo.clearApprovals() },
                            )
                            2 -> TerminalOrPcTab(
                                vm = vm,
                                isPt = isPt,
                                onOpenTerminal = { onClose(); onOpenTerminal() },
                                onOpenRemotePc = { onOpenRemotePc() },
                            )
                            3 -> IdentitySoulMemoryTab(
                                dotName = effectiveName,
                                soulUpdatedAt = profile.soulUpdatedAt,
                                memoryUpdatedAt = profile.memoryUpdatedAt,
                                identityUpdatedAt = profile.identityUpdatedAt,
                                isPt = isPt,
                                onOpenIdentityDoc = { openDocument(DotDocumentKind.IDENTITY) },
                                onOpenIdentitySettings = { showIdentityDialog = true },
                                onOpenSoul = { openDocument(DotDocumentKind.SOUL) },
                                onOpenMemory = { openDocument(DotDocumentKind.MEMORY) },
                            )
                            else -> EmailChannelTab(
                                dotName = effectiveName,
                                savedEmail = profile.emailAddress ?: accountEmail.orEmpty(),
                                notificationsEnabled = profile.emailNotificationsEnabled,
                                isPt = isPt,
                                onSaveEmail = { email, notify ->
                                    repo.setEmailConfig(email, notify)
                                    vm.toast(if (isPt) "Configuração de email salva" else "Email settings saved")
                                },
                                onConnectGmail = { onClose(); onOpenPlugins() },
                            )
                        }
                    }
                }
            }

            // Full-screen right-to-left Muse Markdown reader/editor for SOUL.md, MEMORY.md, and IDENTITY.md
            AnimatedVisibility(
                visible = activeDoc != null,
                enter = slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220)),
                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
            ) {
                val docKind = activeDoc ?: lastOpenedDoc
                val initial = when (docKind) {
                    DotDocumentKind.SOUL -> profile.soulText
                    DotDocumentKind.MEMORY -> profile.memoryText
                    DotDocumentKind.IDENTITY -> repo.effectiveIdentityText(accountName, isPt)
                }
                DotMarkdownDocumentScreen(
                    kind = docKind,
                    initialText = initial,
                    isPt = isPt,
                    isThinking = isThinking,
                    onSave = { updated ->
                        when (docKind) {
                            DotDocumentKind.SOUL -> {
                                repo.setSoul(updated)
                                repo.recordActivity(
                                    title = "SOUL.md",
                                    summary = if (isPt) "Personalidade do Dot atualizada" else "Dot persona updated",
                                    kind = DotActivityKind.MEMORY,
                                )
                            }
                            DotDocumentKind.MEMORY -> {
                                repo.setMemory(updated)
                                repo.recordActivity(
                                    title = "MEMORY.md",
                                    summary = if (isPt) "Memória de longo prazo atualizada" else "Long-term memory updated",
                                    kind = DotActivityKind.MEMORY,
                                )
                            }
                            DotDocumentKind.IDENTITY -> {
                                repo.setIdentity(updated)
                                repo.recordActivity(
                                    title = "IDENTITY.md",
                                    summary = if (isPt) "Identidade do Dot atualizada" else "Dot identity updated",
                                    kind = DotActivityKind.MEMORY,
                                )
                            }
                        }
                    },
                    onResetOrClear = {
                        when (docKind) {
                            DotDocumentKind.SOUL -> {
                                val def = if (isPt) DotProfile.DEFAULT_SOUL_TEXT_PT else DotProfile.DEFAULT_SOUL_TEXT_EN
                                repo.setSoul(def)
                                def
                            }
                            DotDocumentKind.MEMORY -> {
                                val def = DotProfile.DEFAULT_MEMORY_TEXT_PT
                                repo.setMemory(def)
                                def
                            }
                            DotDocumentKind.IDENTITY -> {
                                val def = DotProfile.defaultIdentityMarkdown(effectiveName, isPt)
                                repo.setIdentity(def)
                                def
                            }
                        }
                    },
                    onToast = { vm.toast(it) },
                    onBack = { activeDoc = null },
                )
            }
        }
    }

    if (showShareAvatar) {
        DotShareAvatarSheet(
            dotName = effectiveName,
            accountName = accountName,
            avatarPath = effectiveAvatarPath,
            isPt = isPt,
            onToast = { vm.toast(it) },
            onDismiss = { showShareAvatar = false },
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
            onSelect = { preset -> repo.setVoice(preset.id) },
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
            onPickAvatar = ::pickAvatar,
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
                    summary = if (isPt) "Tarefa programada para execução contínua" else "Scheduled for continuous execution",
                    kind = DotActivityKind.TASK,
                    taskId = created.id,
                )
                DotBackgroundWorker.schedulePeriodic(context, profile.backgroundIntervalMinutes, true)
                if (runNow) DotBackgroundWorker.enqueueRunNow(context, created.id)
                vm.toast(if (isPt) "Tarefa agendada no Dot" else "Task scheduled in Dot")
            },
            onDismiss = { showNewTask = false },
        )
    }
}

@Composable
private fun TasksAndActivityTab(
    tasks: List<DotTask>,
    activities: List<DotActivityItem>,
    isPt: Boolean,
    onAddTask: () -> Unit,
    onRunNow: (DotTask) -> Unit,
    onToggleTask: (DotTask, Boolean) -> Unit,
    onDeleteTask: (DotTask) -> Unit,
) {
    val c = LocalAppColors.current
    var scheduledExpanded by remember { mutableStateOf(true) }
    var todayExpanded by remember { mutableStateOf(true) }
    var yesterdayExpanded by remember { mutableStateOf(true) }
    val grouped = remember(activities) { DotRepository.groupActivities(activities) }
    val scheduledCount = tasks.count { it.enabled }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .plainClickable { scheduledExpanded = !scheduledExpanded }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isPt) {
                    if (scheduledCount == 1) "1 tarefa programada" else "$scheduledCount tarefas programadas"
                } else {
                    if (scheduledCount == 1) "1 scheduled task" else "$scheduledCount scheduled tasks"
                },
                style = AppType.sans(16.5f, FontWeight.SemiBold, c.onSurface),
            )
            Icon(
                if (scheduledExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                null,
                tint = c.onSurfaceVariant,
            )
        }

        AnimatedVisibility(scheduledExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tasks.forEach { task ->
                    GlassSectionCard(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    Icons.Outlined.Schedule,
                                    null,
                                    tint = if (task.status == DotTaskStatus.RUNNING) c.connectedGreen else c.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(task.title, style = AppType.sans(14.5f, FontWeight.SemiBold, c.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val cadence = when (task.scheduleKind) {
                                        DotScheduleKind.ONCE -> if (isPt) "Execução única" else "One-time"
                                        DotScheduleKind.INTERVAL -> if (isPt) "A cada ${if (task.intervalMinutes >= 60) "${task.intervalMinutes / 60}h" else "${task.intervalMinutes} min"}" else "Every ${task.intervalMinutes}m"
                                        DotScheduleKind.DAILY -> if (isPt) "Diário às ${task.dailyHour.toString().padStart(2, '0')}h" else "Daily at ${task.dailyHour}:00"
                                    }
                                    Text(cadence, style = AppType.sans(12f, color = c.onSurfaceVariant))
                                }
                                AppToggle(checked = task.enabled, onCheckedChange = { onToggleTask(task, it) })
                            }
                            if (!task.lastSummary.isNullOrBlank()) {
                                Text(task.lastSummary, style = AppType.sans(12.5f, color = c.onSurfaceVariant), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassPillButton(
                                    text = if (isPt) "Executar" else "Run",
                                    icon = Icons.Outlined.PlayArrow,
                                    onClick = { onRunNow(task) },
                                )
                                GlassPillButton(
                                    text = if (isPt) "Remover" else "Remove",
                                    icon = Icons.Outlined.Delete,
                                    onClick = { onDeleteTask(task) },
                                )
                            }
                        }
                    }
                }
                GlassPillButton(
                    text = if (isPt) "Nova tarefa 24h" else "New 24h task",
                    icon = Icons.Outlined.Add,
                    filled = true,
                    onClick = onAddTask,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (grouped.today.isNotEmpty()) {
            SectionCollapsibleHeader(if (isPt) "Hoje" else "Today", todayExpanded) { todayExpanded = !todayExpanded }
            AnimatedVisibility(todayExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    grouped.today.forEach { ActivityRow(it) }
                }
            }
        }

        if (grouped.yesterday.isNotEmpty()) {
            SectionCollapsibleHeader(if (isPt) "Ontem" else "Yesterday", yesterdayExpanded) { yesterdayExpanded = !yesterdayExpanded }
            AnimatedVisibility(yesterdayExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    grouped.yesterday.forEach { ActivityRow(it) }
                }
            }
        }

        if (grouped.earlier.isNotEmpty()) {
            Text(
                if (isPt) "Anteriores" else "Earlier",
                style = AppType.sans(15.5f, FontWeight.SemiBold, c.onSurfaceVariant),
                modifier = Modifier.padding(top = 6.dp),
            )
            grouped.earlier.take(15).forEach { ActivityRow(it) }
        }

        if (activities.isEmpty() && tasks.isEmpty()) {
            GlassSectionCard {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (isPt) "Nenhuma atividade ainda" else "No activity yet",
                        style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface),
                    )
                    Text(
                        if (isPt) "Converse com o Dot ou agende uma tarefa contínua 24h." else "Chat with your Dot or schedule a continuous 24h task.",
                        style = AppType.sans(13f, color = c.onSurfaceVariant),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCollapsibleHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    val c = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .plainClickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = AppType.sans(16.5f, FontWeight.Bold, c.onSurface))
        Icon(
            if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
            null,
            tint = c.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActivityRow(item: DotActivityItem) {
    val c = LocalAppColors.current
    val icon = when (item.kind) {
        DotActivityKind.TASK -> Icons.Outlined.Schedule
        DotActivityKind.APPROVAL -> Icons.Outlined.VerifiedUser
        DotActivityKind.MEMORY -> Icons.Outlined.Fingerprint
        DotActivityKind.CHAT -> Icons.Outlined.Hub
        DotActivityKind.SYSTEM -> Icons.Outlined.DesktopWindows
    }
    val timeText = remember(item.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.timestampMs))
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(c.connectedGreen.copy(alpha = 0.16f))
                .border(0.75.dp, glassBorderColor(), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (c.isDark) Brand.mint else c.connectedGreen, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title, style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.summary.isNotBlank()) {
                Text(item.summary, style = AppType.sans(13.5f, color = c.onSurfaceVariant), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(timeText, style = AppType.sans(12f, color = c.onSurfaceMuted))
        }
    }
}

@Composable
private fun ApprovalsHistoryTab(
    approvals: List<DotApprovalEntry>,
    isPt: Boolean,
    onAllow: (DotApprovalEntry) -> Unit,
    onDeny: (DotApprovalEntry) -> Unit,
    onClear: () -> Unit,
) {
    val c = LocalAppColors.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (isPt) "Histórico de aprovações" else "Approval history",
                style = AppType.sans(17f, FontWeight.Bold, c.onSurface),
            )
            if (approvals.isNotEmpty()) {
                Text(
                    if (isPt) "Limpar" else "Clear",
                    style = AppType.sans(13f, FontWeight.Medium, c.onSurfaceVariant),
                    modifier = Modifier.plainClickable(onClick = onClear),
                )
            }
        }

        if (approvals.isEmpty()) {
            GlassSectionCard {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.VerifiedUser, null, tint = c.connectedGreen, modifier = Modifier.size(32.dp))
                    Text(
                        if (isPt) "Nenhuma aprovação registrada" else "No approvals recorded yet",
                        style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface),
                    )
                    Text(
                        if (isPt) "As permissões do Dot, terminal, navegador e PC aparecerão aqui." else "Permissions for Dot, terminal, browser, and PC appear here.",
                        style = AppType.sans(13f, color = c.onSurfaceVariant),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Column
        }

        approvals.forEach { entry ->
            val icon = when (entry.source.lowercase()) {
                "gmail", "email" -> Icons.Outlined.Email
                "terminal" -> Icons.Outlined.Terminal
                "remote" -> Icons.Outlined.DesktopWindows
                else -> Icons.Outlined.VerifiedUser
            }
            val statusLabel = when (entry.status) {
                DotApprovalStatus.PENDING -> if (isPt) "Aguardando aprovação" else "Waiting approval"
                DotApprovalStatus.ALLOWED_ONCE -> if (isPt) "Permitido uma vez" else "Allowed once"
                DotApprovalStatus.ALWAYS_ALLOWED -> if (isPt) "Sempre permitido" else "Always allowed"
                DotApprovalStatus.DENIED -> if (isPt) "Negado" else "Denied"
            }
            val rel = remember(entry.timestampMs) {
                android.text.format.DateUtils.getRelativeTimeSpanString(entry.timestampMs).toString()
            }
            GlassSectionCard(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.onSurface.copy(alpha = 0.08f))
                                .border(0.75.dp, glassBorderColor(), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, null, tint = c.connectedGreen, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.title, style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (entry.detail.isNotBlank()) {
                                Text(entry.detail, style = AppType.sans(13f, color = c.onSurfaceVariant), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                "$statusLabel · $rel",
                                style = AppType.sans(
                                    12f,
                                    color = if (entry.status == DotApprovalStatus.DENIED) c.errorRed else c.onSurfaceMuted,
                                ),
                            )
                        }
                    }
                    if (entry.status == DotApprovalStatus.PENDING) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPillButton(
                                text = if (isPt) "Negar" else "Deny",
                                onClick = { onDeny(entry) },
                                modifier = Modifier.weight(1f),
                            )
                            GlassPillButton(
                                text = if (isPt) "Permitir" else "Allow",
                                filled = true,
                                onClick = { onAllow(entry) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalOrPcTab(
    vm: WorkspaceViewModel,
    isPt: Boolean,
    onOpenTerminal: () -> Unit,
    onOpenRemotePc: () -> Unit,
) {
    val c = LocalAppColors.current
    val isLocal = vm.isLocalSelected
    val device = vm.selectedDevice
    val online = vm.status == DeviceStatus.CONNECTED

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        if (isLocal) {
                            listOf(Color(0xFF0A1412), Color(0xFF0F2420))
                        } else {
                            listOf(Color(0xFF0C1824), Color(0xFF102A2E))
                        },
                    ),
                )
                .border(0.75.dp, glassBorderColor(), RoundedCornerShape(24.dp))
                .plainClickable(onClick = if (isLocal) onOpenTerminal else onOpenRemotePc),
        ) {
            Row(
                Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp)),
            ) {
                Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(Color(0xFFFF5F57), CircleShape))
                        Box(Modifier.size(8.dp).background(Color(0xFFFEBC2E), CircleShape))
                        Box(Modifier.size(8.dp).background(Color(0xFF28C840), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isLocal) "alpine@agy:~" else (device?.name ?: "PC"),
                            style = AppType.mono(11f, color = Color.White.copy(alpha = 0.65f)),
                            maxLines = 1,
                        )
                    }
                    if (isLocal) {
                        Text(
                            "$ agy status\n● runtime: ${if (vm.isLocalRuntimeReady) "PRoot ready" else "setup needed"}\n● engine: ${vm.appSettings.selectedEngine.value.displayName}\n● cwd: ${vm.folderName ?: "~"}",
                            style = AppType.mono(12f, color = Brand.mint),
                            lineHeight = 18.sp,
                        )
                    } else {
                        Text(
                            "● ${device?.name ?: "PC"}\n● status: ${if (online) "online (${vm.latencyMs}ms)" else "offline"}\n● model: ${vm.selectedModel?.compactTitle ?: "—"}\n● mode: P2P remote control",
                            style = AppType.mono(12f, color = Color(0xFF7DD3FC)),
                            lineHeight = 18.sp,
                        )
                    }
                }
            }

            GlassPillButton(
                text = if (isLocal) {
                    if (isPt) "Abrir terminal" else "Open terminal"
                } else {
                    if (isPt) "Abrir tela do PC" else "Open PC screen"
                },
                icon = Icons.Outlined.NorthEast,
                filled = true,
                onClick = if (isLocal) onOpenTerminal else onOpenRemotePc,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp),
            )
        }

        GlassSectionCard {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (isLocal) {
                        if (isPt) "Modo local ativo" else "Local mode active"
                    } else {
                        if (isPt) "Modo pareado com PC" else "Paired PC mode"
                    },
                    style = AppType.sans(14.5f, FontWeight.SemiBold, c.onSurface),
                )
                Text(
                    if (isLocal) {
                        if (isPt) "Como o AGY está rodando no próprio celular, este atalho abre o Terminal Linux (PRoot) direto."
                        else "Since AGY is running on this phone, this shortcut opens the local Linux Terminal directly."
                    } else {
                        if (isPt) "Controle o PC pareado via P2P ou abra sua tela remota (VNC/RDP)."
                        else "Control the paired PC over P2P or launch its remote desktop screen (VNC/RDP)."
                    },
                    style = AppType.sans(12.5f, color = c.onSurfaceVariant),
                )
            }
        }
    }
}

@Composable
private fun IdentitySoulMemoryTab(
    dotName: String,
    soulUpdatedAt: Long,
    memoryUpdatedAt: Long,
    identityUpdatedAt: Long,
    isPt: Boolean,
    onOpenIdentityDoc: () -> Unit,
    onOpenIdentitySettings: () -> Unit,
    onOpenSoul: () -> Unit,
    onOpenMemory: () -> Unit,
) {
    val c = LocalAppColors.current
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(dotName, style = AppType.sans(17f, FontWeight.Bold, c.onSurface))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPillButton(
                text = if (isPt) "Editar IDENTITY.md" else "Edit IDENTITY.md",
                icon = Icons.Outlined.Edit,
                onClick = onOpenIdentityDoc,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
            GlassPillButton(
                text = if (isPt) "Avatar & 24h" else "Avatar & 24h",
                icon = Icons.Outlined.Tune,
                onClick = onOpenIdentitySettings,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IdentityGradientCard(
                title = "SOUL",
                caption = if (isPt) "ACESSE COM\nCUIDADO" else "ACCESS WITH\nCARE",
                dateText = fmt.format(Date(soulUpdatedAt)),
                icon = Icons.Outlined.FavoriteBorder,
                colors = listOf(Color(0xFF7D7B61), Color(0xFF424A3E)),
                onClick = onOpenSoul,
                modifier = Modifier.weight(1f),
            )
            IdentityGradientCard(
                title = "MEMORY",
                caption = if (isPt) "ACESSE COM\nCUIDADO" else "ACCESS WITH\nCARE",
                dateText = fmt.format(Date(memoryUpdatedAt)),
                icon = Icons.Outlined.CloudQueue,
                colors = listOf(Color(0xFF0F766E), Color(0xFF1E1B4B)),
                onClick = onOpenMemory,
                modifier = Modifier.weight(1f),
            )
        }

        IdentityGradientCard(
            title = "IDENTITY",
            caption = if (isPt) "CARTÃO DE IDENTIDADE · NOME, VIBE E EMOJI" else "IDENTITY CARD · NAME, VIBE & EMOJI",
            dateText = fmt.format(Date(identityUpdatedAt)),
            icon = Icons.Outlined.Badge,
            colors = listOf(Color(0xFF134E3A), Color(0xFF0B241E)),
            onClick = onOpenIdentityDoc,
            heightDp = 118,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun IdentityGradientCard(
    title: String,
    caption: String,
    dateText: String,
    icon: ImageVector,
    colors: List<Color>,
    onClick: () -> Unit,
    heightDp: Int = 176,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .height(heightDp.dp)
            .clip(shape)
            .background(Brush.linearGradient(colors), shape)
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), shape)
            .plainClickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = AppType.sans(18f, FontWeight.Bold, Color.White))
            Text(caption, style = AppType.mono(11.5f, color = Color.White.copy(alpha = 0.85f)), lineHeight = 15.5.sp)
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(dateText, style = AppType.mono(11.5f, color = Color.White.copy(alpha = 0.88f)))
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun EmailChannelTab(
    dotName: String,
    savedEmail: String,
    notificationsEnabled: Boolean,
    isPt: Boolean,
    onSaveEmail: (String, Boolean) -> Unit,
    onConnectGmail: () -> Unit,
) {
    val c = LocalAppColors.current
    var emailDraft by remember(savedEmail) { mutableStateOf(savedEmail) }
    var notify by remember(notificationsEnabled) { mutableStateOf(notificationsEnabled) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 24.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(c.connectedGreen.copy(alpha = 0.16f))
                .border(0.75.dp, c.connectedGreen.copy(alpha = 0.35f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.MarkEmailRead, null, tint = c.connectedGreen, modifier = Modifier.size(32.dp))
        }
        Text(
            if (isPt) "Forneça um endereço de email para o Dot" else "Set an email address for your Dot",
            style = AppType.sans(20f, FontWeight.Bold, c.onSurface),
            textAlign = TextAlign.Center,
        )
        Text(
            if (savedEmail.isBlank()) {
                if (isPt) "$dotName ainda não tem um endereço de email vinculado" else "$dotName doesn't have a linked email yet"
            } else {
                savedEmail
            },
            style = AppType.sans(13.5f, color = c.onSurfaceVariant),
            textAlign = TextAlign.Center,
        )
        OutlinedTextField(
            value = emailDraft,
            onValueChange = { emailDraft = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("voce@gmail.com") },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isPt) "Notificações de resumo 24h" else "24h summary notifications",
                style = AppType.sans(13.5f, color = c.onSurface),
                modifier = Modifier.weight(1f),
            )
            AppToggle(checked = notify, onCheckedChange = { notify = it })
        }
        GlassPillButton(
            text = if (isPt) "Salvar email" else "Save email",
            filled = true,
            onClick = { onSaveEmail(emailDraft.trim(), notify) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        )
        GlassPillButton(
            text = if (isPt) "Configurar plugin do Gmail" else "Configure Gmail plugin",
            onClick = onConnectGmail,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
        )
    }
}
