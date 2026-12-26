package com.androidworkspace.ui.chat

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.model.SwarmBoardMessage
import com.androidworkspace.model.SwarmSession
import com.androidworkspace.model.SwarmWorker
import com.androidworkspace.model.SwarmWorkerState
import com.androidworkspace.ui.i18n.t
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.GlassToolModalSheet
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.glassCardColor
import moe.n4tsu.agyremote.ui.components.liquidSquish
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * AGY Liquid Glass modal bottom sheet displaying the collaborative native swarm:
 * Team Roster with real-time worker states, goal overview, and shared message board timeline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwarmOverviewSheet(
    swarmSession: SwarmSession,
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    onSteerAgent: ((String, String) -> Unit)? = null,
    onCancelAgent: ((String) -> Unit)? = null,
    initialTabIndex: Int = 0,
    isGenerating: Boolean = false,
    isOffline: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalAppColors.current
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(initialTabIndex.coerceIn(0, 1)) }
    var lastAppliedInitialTab by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(initialTabIndex) {
        if (lastAppliedInitialTab != initialTabIndex) {
            lastAppliedInitialTab = initialTabIndex
            selectedTabIndex = if (initialTabIndex == 0 && swarmSession.workers.isEmpty() && swarmSession.board.isNotEmpty()) {
                1
            } else {
                initialTabIndex.coerceIn(0, 1)
            }
        }
    }

    val scope = rememberCoroutineScope()
    val dismissSheet: () -> Unit = {
        scope.launch {
            try {
                sheetState.hide()
            } finally {
                onDismissRequest()
            }
        }
    }

    val hasWorkingWorkers = remember(swarmSession.workers) {
        swarmSession.workers.any { it.state == SwarmWorkerState.WORKING }
    }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(hasWorkingWorkers) {
        if (hasWorkingWorkers) {
            nowMillis = System.currentTimeMillis()
            while (true) {
                delay(5_000L)
                nowMillis = System.currentTimeMillis()
            }
        }
    }

    val workerKeys = remember(swarmSession.workers) {
        val counts = mutableMapOf<String, Int>()
        swarmSession.workers.map { worker ->
            val base = worker.name.lowercase()
            val occ = counts.getOrDefault(base, 0)
            counts[base] = occ + 1
            if (occ == 0) base else "${base}_$occ"
        }
    }

    val boardKeys = remember(swarmSession.board) {
        val counts = mutableMapOf<String, Int>()
        swarmSession.board.map { post ->
            val base = "${post.sender.lowercase()}_${post.isThinking}_${post.text.trim().hashCode()}"
            val occ = counts.getOrDefault(base, 0)
            counts[base] = occ + 1
            "${base}_$occ"
        }
    }

    val tabTitles = listOf(
        t("Team (${swarmSession.workers.size})", "Equipe (${swarmSession.workers.size})"),
        t("Board (${swarmSession.board.size})", "Quadro (${swarmSession.board.size})"),
    )
    val boardListState = rememberLazyListState()

    // Keep Shared Board scrolled to latest updates when viewing near the bottom
    LaunchedEffect(swarmSession.board.size, selectedTabIndex) {
        if (selectedTabIndex == 1 && swarmSession.board.isNotEmpty()) {
            val layoutInfo = boardListState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (layoutInfo.totalItemsCount == 0 || lastVisible >= layoutInfo.totalItemsCount - 3) {
                boardListState.animateScrollToItem(swarmSession.board.size - 1)
            }
        }
    }

    GlassToolModalSheet(
        onDismiss = onDismissRequest,
        sheetState = sheetState,
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .windowInsetsPadding(
                    WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                        .only(WindowInsetsSides.Horizontal)
                )
                .imePadding()
                .padding(horizontal = 16.dp)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        event.isCtrlPressed &&
                        event.key == Key.O
                    ) {
                        dismissSheet()
                        true
                    } else {
                        false
                    }
                }
        ) {
            // Sheet Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val iconShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(iconShape)
                            .background(
                                Brush.linearGradient(
                                    if (c.isDark) listOf(Color(0xFF0E2A1E), Color(0xFF081912))
                                    else listOf(Color(0xFFE6F8EF), Color(0xFFD2F3E4))
                                )
                            )
                            .border(
                                0.85.dp,
                                Brush.linearGradient(
                                    listOf(
                                        c.connectedGreen.copy(alpha = 0.5f),
                                        glassBorderColor(),
                                    )
                                ),
                                iconShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_agya_logo),
                            contentDescription = "AGY",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        val cleanTitle = swarmSession.title
                            .replace("Android Workspace", "AGY")
                            .trim()
                            .ifEmpty { t("AGY Swarm", "Enxame do AGY") }
                        Text(
                            text = cleanTitle,
                            style = AppType.sans(17f, FontWeight.Bold, c.onSurface),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val activeCount = swarmSession.activeWorkerCount
                        val statusLabel = when {
                            activeCount > 0 -> t(
                                "$activeCount active agent${if (activeCount == 1) "" else "s"}",
                                "$activeCount agente${if (activeCount == 1) "" else "s"} ativo${if (activeCount == 1) "" else "s"}"
                            )
                            swarmSession.workers.isNotEmpty() -> t(
                                "${swarmSession.workers.size} agent${if (swarmSession.workers.size == 1) "" else "s"} ready",
                                "${swarmSession.workers.size} agente${if (swarmSession.workers.size == 1) "" else "s"} pronto${if (swarmSession.workers.size == 1) "" else "s"}"
                            )
                            else -> t("Multi-agent orchestration", "Orquestração multiagente")
                        }
                        Text(
                            text = statusLabel,
                            style = AppType.sans(
                                12f,
                                weight = if (activeCount > 0) FontWeight.Medium else FontWeight.Normal,
                                color = if (activeCount > 0) c.connectedGreen else c.onSurfaceVariant
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                GlassCircleButton(
                    size = 38.dp,
                    onClick = dismissSheet,
                    contentDescription = t("Close sheet", "Fechar painel"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = c.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Swarm Goal Card (Liquid Glass)
            if (swarmSession.goalLine.isNotBlank()) {
                val goalShape = RoundedCornerShape(18.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(goalShape)
                        .background(glassCardColor(if (c.isDark) 0.56f else 0.72f), goalShape)
                        .border(
                            0.75.dp,
                            Brush.linearGradient(
                                listOf(
                                    c.connectedGreen.copy(alpha = 0.42f),
                                    glassBorderColor(),
                                )
                            ),
                            goalShape
                        )
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = t("OBJECTIVE", "OBJETIVO"),
                        style = AppType.mono(10.5f, FontWeight.Bold, c.connectedGreen),
                        letterSpacing = 0.6.sp,
                    )
                    Text(
                        text = swarmSession.goalLine,
                        style = AppType.sans(13f, color = c.onSurface),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // AGY Green Capsule Pill Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(c.onSurface.copy(alpha = if (c.isDark) 0.08f else 0.06f), CircleShape)
                    .border(0.75.dp, glassBorderColor(), CircleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabTitles.forEachIndexed { index, title ->
                    val isSelected = selectedTabIndex == index
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .liquidSquish()
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    Brush.linearGradient(
                                        if (c.isDark) listOf(c.connectedGreen.copy(alpha = 0.28f), Color(0xFF0E3929).copy(alpha = 0.85f))
                                        else listOf(Color(0xFFD1FAE5), Color(0xFFCCFBF1))
                                    )
                                } else {
                                    SolidColor(Color.Transparent)
                                },
                                CircleShape,
                            )
                            .border(
                                0.75.dp,
                                if (isSelected) c.connectedGreen.copy(alpha = 0.5f) else Color.Transparent,
                                CircleShape,
                            )
                            .plainClickable(role = Role.Tab) { selectedTabIndex = index }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            style = AppType.sans(
                                13.5f,
                                if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                if (isSelected) (if (c.isDark) Brand.mint else Color(0xFF065F46)) else c.onSurfaceVariant,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Animated Tab Content
            val swarmReducedMotion = LocalReducedMotion.current
            val subtleFadeSpec = AgyMotion.subtleFadeSpec()
            val tabSlideSpec = AgyMotion.spatialDefaultSpec<IntOffset>(swarmReducedMotion)
            AnimatedContent(
                targetState = selectedTabIndex,
                transitionSpec = {
                    if (swarmReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else if (targetState > initialState) {
                        (slideInHorizontally(animationSpec = tabSlideSpec) { width -> width } + fadeIn(animationSpec = subtleFadeSpec))
                            .togetherWith(slideOutHorizontally(animationSpec = tabSlideSpec) { width -> -width } + fadeOut(animationSpec = subtleFadeSpec))
                    } else {
                        (slideInHorizontally(animationSpec = tabSlideSpec) { width -> -width } + fadeIn(animationSpec = subtleFadeSpec))
                            .togetherWith(slideOutHorizontally(animationSpec = tabSlideSpec) { width -> width } + fadeOut(animationSpec = subtleFadeSpec))
                    }
                },
                label = "swarm_tab_transition",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { tabIndex ->
                when (tabIndex) {
                    0 -> {
                        if (swarmSession.workers.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val emptyShape = RoundedCornerShape(18.dp)
                                    Box(
                                        modifier = Modifier
                                            .size(58.dp)
                                            .clip(emptyShape)
                                            .background(glassCardColor(if (c.isDark) 0.6f else 0.78f), emptyShape)
                                            .border(0.75.dp, c.connectedGreen.copy(alpha = 0.35f), emptyShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.ic_agya_logo),
                                            contentDescription = "AGY",
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                    Text(
                                        text = t("No active swarm workers yet", "Nenhum agente ativo ainda"),
                                        style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface)
                                    )
                                    Text(
                                        text = t(
                                            "Use /teamwork or /swarm to recruit a team of autonomous agents for parallel tasks.",
                                            "Use /teamwork ou /swarm para recrutar uma equipe de agentes autônomos em tarefas paralelas."
                                        ),
                                        style = AppType.sans(13f, color = c.onSurfaceVariant),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(
                                    items = swarmSession.workers,
                                    key = { index, _ -> workerKeys[index] }
                                ) { _, worker ->
                                    SwarmWorkerCard(
                                        worker = worker,
                                        onSteerAgent = onSteerAgent,
                                        onCancelAgent = onCancelAgent,
                                        nowMillis = nowMillis,
                                        isGenerating = isGenerating,
                                        isOffline = isOffline
                                    )
                                }
                            }
                        }
                    }
                    1 -> {
                        if (swarmSession.board.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Forum,
                                        contentDescription = null,
                                        tint = c.connectedGreen.copy(alpha = 0.55f),
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Text(
                                        text = t("Shared board is empty", "O quadro compartilhado está vazio"),
                                        style = AppType.sans(15f, FontWeight.SemiBold, c.onSurface)
                                    )
                                    Text(
                                        text = t(
                                            "Collaborative messages and briefs posted by swarm agents will appear here in real time.",
                                            "Mensagens e instruções compartilhadas entre os agentes aparecerão aqui em tempo real."
                                        ),
                                        style = AppType.sans(13f, color = c.onSurfaceVariant),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = boardListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(
                                    items = swarmSession.board,
                                    key = { index, _ -> boardKeys[index] }
                                ) { _, post ->
                                    SwarmBoardPostCard(post = post)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SwarmWorkerCard(
    worker: SwarmWorker,
    onSteerAgent: ((String, String) -> Unit)? = null,
    onCancelAgent: ((String) -> Unit)? = null,
    nowMillis: Long = System.currentTimeMillis(),
    isGenerating: Boolean = false,
    isOffline: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    var lastSteerTimestamp by remember(worker.name) { mutableLongStateOf(0L) }
    var lastCancelTimestamp by remember(worker.name) { mutableLongStateOf(0L) }
    var showSteerInput by rememberSaveable(worker.name) { mutableStateOf(false) }
    var steerInstruction by rememberSaveable(worker.name) { mutableStateOf("") }
    var showCancelConfirm by remember(worker.name) { mutableStateOf(false) }

    val isSubagentWorker = worker.isSubagent
    val canControl = worker.state == SwarmWorkerState.WORKING || worker.state == SwarmWorkerState.WAITING
    val dispatchBlocked = isOffline || isGenerating || isSubagentWorker || worker.name.isBlank()

    val cancelRequestedMsg = t("Cancel requested for @${worker.name}", "Cancelamento solicitado para @${worker.name}")
    val pingSentMsg = t("Ping sent to @${worker.name}", "Aviso enviado para @${worker.name}")
    val instructionSentMsg = t("Instruction sent to @${worker.name}", "Instrução enviada para @${worker.name}")
    val expandedStateLabel = t("Expanded", "Expandido")
    val collapsedStateLabel = t("Collapsed", "Recolhido")

    if (showCancelConfirm && onCancelAgent != null) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            containerColor = if (c.isDark) c.surfaceContainerHigh else c.surface,
            title = { Text(t("Cancel @${worker.name}?", "Cancelar @${worker.name}?"), style = AppType.sans(18f, FontWeight.SemiBold, c.onSurface)) },
            text = {
                Text(
                    t(
                        "This will stop @${worker.name} from continuing its current task. You can re-assign work later if needed.",
                        "Isso interromperá a tarefa atual de @${worker.name}. Você poderá atribuir novas tarefas depois."
                    ),
                    style = AppType.sans(14f, color = c.onSurfaceVariant),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelConfirm = false
                        val now = System.currentTimeMillis()
                        if (!dispatchBlocked && now - lastCancelTimestamp > 3000L) {
                            lastCancelTimestamp = now
                            onCancelAgent(worker.name)
                            Toast.makeText(
                                context,
                                cancelRequestedMsg,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(t("Cancel agent", "Cancelar agente"), color = c.errorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) {
                    Text(t("Keep running", "Continuar"), color = c.connectedGreen)
                }
            }
        )
    }

    val cardShape = RoundedCornerShape(20.dp)
    val rimBrush = Brush.linearGradient(
        if (worker.state == SwarmWorkerState.FAILED) {
            listOf(c.errorRed.copy(alpha = 0.55f), c.errorRed.copy(alpha = 0.22f))
        } else {
            listOf(Color.White.copy(alpha = if (c.isDark) 0.16f else 0.7f), glassBorderColor())
        }
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(AgyMotion.cardMorphIntSize())
            .clip(cardShape)
            .background(glassCardColor(if (c.isDark) 0.54f else 0.74f), cardShape)
            .border(0.75.dp, rimBrush, cardShape)
            .padding(14.dp)
    ) {
        // Header Row: Avatar, Name, Role, Model & State Chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(c.connectedGreen.copy(alpha = if (c.isDark) 0.18f else 0.14f))
                        .border(0.65.dp, c.connectedGreen.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = resolveAgentAvatar(worker.name, worker.role),
                        contentDescription = null,
                        tint = if (c.isDark) Brand.mint else Color(0xFF047857),
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "@${worker.name}",
                        style = AppType.sans(14f, FontWeight.Bold, c.onSurface),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (worker.state == SwarmWorkerState.KILLED) TextDecoration.LineThrough else TextDecoration.None
                    )

                    val showDistinctRole = worker.role.isNotBlank() && !worker.role.equals(worker.name, ignoreCase = true)
                    val metaLine = buildString {
                        if (showDistinctRole) append(worker.role)
                        if (worker.model.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(worker.model)
                        }
                    }
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = AppType.sans(11.5f, color = c.onSurfaceVariant),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            SwarmStateChip(state = worker.state)
        }

        // Stalled Worker Detection Alert
        val isStalled = worker.state == SwarmWorkerState.WORKING && (nowMillis - worker.lastUpdated > 60_000L)
        if (isStalled) {
            val alertShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(alertShape)
                    .background(c.warningAmber.copy(alpha = if (c.isDark) 0.16f else 0.14f), alertShape)
                    .border(0.6.dp, c.warningAmber.copy(alpha = 0.4f), alertShape)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = c.warningAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = t("Worker stalled (>60s inactivity)", "Agente parado (>60s sem atividade)"),
                        style = AppType.sans(11.5f, FontWeight.SemiBold, c.warningAmber),
                        maxLines = 2,
                    )
                }
                if (onSteerAgent != null) {
                    GlassPillButton(
                        text = t("Ping", "Avisar"),
                        enabled = !dispatchBlocked,
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (!dispatchBlocked && now - lastSteerTimestamp > 3000L) {
                                lastSteerTimestamp = now
                                onSteerAgent(worker.name, "Please report your current progress immediately.")
                                Toast.makeText(
                                    context,
                                    pingSentMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                    )
                }
            }
        }

        // Direct Steer & Cancel controls
        if (canControl && (onSteerAgent != null || onCancelAgent != null)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onSteerAgent != null) {
                        GlassPillButton(
                            text = if (showSteerInput) t("Hide", "Ocultar") else t("Steer", "Orientar"),
                            enabled = !dispatchBlocked,
                            onClick = { showSteerInput = !showSteerInput },
                        )
                    }
                    if (onCancelAgent != null) {
                        TextButton(
                            onClick = {
                                val now = System.currentTimeMillis()
                                if (!dispatchBlocked && now - lastCancelTimestamp > 3000L) {
                                    showCancelConfirm = true
                                }
                            },
                            enabled = !dispatchBlocked,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = t("Cancel", "Cancelar"),
                                style = AppType.sans(
                                    13f,
                                    FontWeight.SemiBold,
                                    if (dispatchBlocked) c.onSurfaceVariant.copy(alpha = 0.5f) else c.errorRed,
                                ),
                            )
                        }
                    }
                }

                if (isOffline) {
                    Text(
                        text = t("Offline — reconnect to steer or cancel agents", "Offline — reconecte para orientar ou cancelar agentes"),
                        style = AppType.sans(11.5f, color = c.errorRed),
                    )
                } else if (isGenerating) {
                    Text(
                        text = t("Wait for current response to finish before steering or cancelling", "Aguarde a resposta atual terminar para orientar ou cancelar"),
                        style = AppType.sans(11.5f, color = c.onSurfaceVariant),
                    )
                } else if (isSubagentWorker) {
                    Text(
                        text = t("Subagent worker — steer and cancel require a native /swarm roster member", "Subagente — orientar e cancelar requer um membro nativo de /swarm"),
                        style = AppType.sans(11.5f, color = c.onSurfaceVariant),
                    )
                }

                AnimatedVisibility(visible = showSteerInput && !isSubagentWorker && onSteerAgent != null) {
                    val sendSteerInstruction: () -> Unit = {
                        val now = System.currentTimeMillis()
                        if (!dispatchBlocked && now - lastSteerTimestamp > 3000L) {
                            lastSteerTimestamp = now
                            val msg = steerInstruction.trim()
                                .ifBlank { "Please report your current progress immediately." }
                            onSteerAgent?.invoke(worker.name, msg)
                            steerInstruction = ""
                            showSteerInput = false
                            Toast.makeText(
                                context,
                                instructionSentMsg,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.onSurface.copy(alpha = if (c.isDark) 0.08f else 0.05f))
                                .border(0.65.dp, glassBorderColor(), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (steerInstruction.isEmpty()) {
                                Text(
                                    text = t("Optional instruction (default: ping)", "Instrução opcional (padrão: status)"),
                                    style = AppType.sans(12.5f, color = c.onSurfaceMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = steerInstruction,
                                onValueChange = { steerInstruction = it },
                                singleLine = true,
                                enabled = !dispatchBlocked,
                                textStyle = AppType.sans(13f, color = c.onSurface),
                                cursorBrush = SolidColor(c.connectedGreen),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { sendSteerInstruction() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        GlassPillButton(
                            text = t("Send", "Enviar"),
                            filled = true,
                            enabled = !dispatchBlocked,
                            onClick = sendSteerInstruction,
                        )
                    }
                }
            }
        }

        // Ongoing Task & Live Progress
        val currentTask = worker.currentTask.ifBlank { worker.brief }
        if (currentTask.isNotBlank()) {
            val taskShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(taskShape)
                    .background(c.onSurface.copy(alpha = if (c.isDark) 0.06f else 0.04f), taskShape)
                    .border(0.55.dp, glassBorderColor(), taskShape)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = t("ONGOING TASK", "TAREFA EM ANDAMENTO"),
                    style = AppType.mono(10f, FontWeight.Bold, c.connectedGreen),
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = currentTask,
                    style = AppType.sans(12.5f, color = c.onSurface),
                )
            }
        }

        // Expandable Thinking Process Accordion
        if (worker.thinking.isNotBlank()) {
            var isThinkingExpanded by rememberSaveable(worker.name) { mutableStateOf(false) }
            val thinkShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(thinkShape)
                    .background(c.connectedGreen.copy(alpha = if (c.isDark) 0.08f else 0.06f), thinkShape)
                    .border(0.6.dp, c.connectedGreen.copy(alpha = 0.25f), thinkShape)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            role = Role.Button,
                            onClick = { isThinkingExpanded = !isThinkingExpanded }
                        )
                        .semantics {
                            stateDescription = if (isThinkingExpanded) expandedStateLabel else collapsedStateLabel
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            tint = c.connectedGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = t("Thinking Process", "Raciocínio"),
                            style = AppType.sans(12f, FontWeight.SemiBold, c.connectedGreen),
                        )
                    }
                    Icon(
                        imageVector = if (isThinkingExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isThinkingExpanded) t("Collapse", "Recolher") else t("Expand", "Expandir"),
                        tint = c.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                AnimatedVisibility(
                    visible = isThinkingExpanded,
                    enter = expandVertically(AgyMotion.cardMorphIntSize()) + fadeIn(AgyMotion.subtleFadeSpec()),
                    exit = shrinkVertically(AgyMotion.cardMorphIntSize()) + fadeOut(AgyMotion.subtleFadeSpec())
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            MarkdownContent(
                                content = worker.thinking,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SwarmStateChip(
    state: SwarmWorkerState,
    modifier: Modifier = Modifier
) {
    val c = LocalAppColors.current
    val (label, bgColor, textColor) = when (state) {
        SwarmWorkerState.WORKING -> Triple(
            t("working", "ativo"),
            c.connectedGreen.copy(alpha = if (c.isDark) 0.22f else 0.16f),
            if (c.isDark) Brand.mint else Color(0xFF047857),
        )
        SwarmWorkerState.COMPLETED -> Triple(
            t("completed", "concluído"),
            c.connectedGreen.copy(alpha = if (c.isDark) 0.15f else 0.12f),
            c.connectedGreen,
        )
        SwarmWorkerState.FAILED -> Triple(
            t("failed", "falhou"),
            c.errorRed.copy(alpha = if (c.isDark) 0.22f else 0.14f),
            c.errorRed,
        )
        SwarmWorkerState.WAITING -> Triple(
            t("waiting", "aguardando"),
            c.warningAmber.copy(alpha = if (c.isDark) 0.22f else 0.14f),
            c.warningAmber,
        )
        SwarmWorkerState.STOPPED -> Triple(
            t("stopped", "parado"),
            c.onSurface.copy(alpha = if (c.isDark) 0.12f else 0.08f),
            c.onSurfaceVariant,
        )
        SwarmWorkerState.KILLED -> Triple(
            t("killed", "encerrado"),
            c.errorRed.copy(alpha = if (c.isDark) 0.14f else 0.10f),
            c.errorRed,
        )
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bgColor, CircleShape)
            .border(0.6.dp, textColor.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when (state) {
            SwarmWorkerState.WORKING -> {
                if (!LocalReducedMotion.current) {
                    val infiniteTransition = rememberInfiniteTransition(label = "worker_pulse")
                    val pulseAlpha by infiniteTransition.animateFloat(
                        initialValue = 0.3f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(600, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulse_alpha"
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .graphicsLayer { alpha = pulseAlpha }
                            .background(textColor, CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(textColor, CircleShape)
                    )
                }
            }
            SwarmWorkerState.COMPLETED -> Icon(Icons.Default.Check, null, tint = textColor, modifier = Modifier.size(11.dp))
            SwarmWorkerState.WAITING -> Icon(Icons.Default.Schedule, null, tint = textColor, modifier = Modifier.size(11.dp))
            SwarmWorkerState.FAILED -> Icon(Icons.Default.Error, null, tint = textColor, modifier = Modifier.size(11.dp))
            SwarmWorkerState.STOPPED -> Icon(Icons.Default.Stop, null, tint = textColor, modifier = Modifier.size(11.dp))
            SwarmWorkerState.KILLED -> Icon(Icons.Default.Close, null, tint = textColor, modifier = Modifier.size(11.dp))
        }
        Text(
            text = label,
            style = AppType.sans(10.5f, FontWeight.Bold, textColor),
            maxLines = 1,
        )
    }
}

@Composable
fun SwarmBoardPostCard(
    post: SwarmBoardMessage,
    modifier: Modifier = Modifier
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(18.dp)
    val bg = if (post.isError) {
        c.errorRed.copy(alpha = if (c.isDark) 0.16f else 0.10f)
    } else {
        glassCardColor(if (c.isDark) 0.54f else 0.74f)
    }
    val border = if (post.isError) c.errorRed.copy(alpha = 0.45f) else glassBorderColor()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(AgyMotion.cardMorphIntSize())
            .clip(shape)
            .background(bg, shape)
            .border(0.75.dp, border, shape)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.connectedGreen.copy(alpha = if (c.isDark) 0.2f else 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "#${post.seq}",
                        style = AppType.mono(10f, FontWeight.Bold, if (c.isDark) Brand.mint else Color(0xFF047857)),
                    )
                }

                Text(
                    text = "@${post.sender}",
                    style = AppType.sans(12.5f, FontWeight.Bold, if (post.isError) c.errorRed else c.onSurface),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (post.isThinking) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.connectedGreen.copy(alpha = if (c.isDark) 0.16f else 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            tint = c.connectedGreen,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = t("THOUGHT", "PENSAMENTO"),
                            style = AppType.mono(9.5f, FontWeight.Bold, c.connectedGreen),
                        )
                    }
                }
            }

            if (!post.targetMention.isNullOrBlank()) {
                Text(
                    text = "→ @${post.targetMention}",
                    style = AppType.sans(
                        11f,
                        FontWeight.Medium,
                        if (post.isError) c.errorRed else c.connectedGreen,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 140.dp)
                        .padding(start = 8.dp)
                )
            }
        }

        if (post.isThinking) {
            MarkdownContent(
                content = post.text,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        } else {
            Text(
                text = post.text,
                style = AppType.sans(12.5f, color = if (post.isError) c.errorRed else c.onSurface),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
