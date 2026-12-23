package com.androidworkspace.ui.chat

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.androidworkspace.model.SwarmSession
import com.androidworkspace.model.SwarmWorkerState
import com.androidworkspace.ui.i18n.t
import com.androidworkspace.ui.theme.LocalReducedMotion
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * Floating Liquid Glass status pill indicating active background swarm / multi-agent tasks,
 * featuring live radar pulsing and direct one-tap opening to the Swarm Board sheet.
 */
@Composable
fun SwarmActivityPill(
    swarmSession: SwarmSession,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalAppColors.current
    val hasSwarmContent = swarmSession.isActive ||
        swarmSession.activeWorkerCount > 0 ||
        swarmSession.workers.isNotEmpty() ||
        swarmSession.board.isNotEmpty()

    AnimatedVisibility(
        visible = hasSwarmContent,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val activeCount = swarmSession.activeWorkerCount
        val waitingCount = swarmSession.workers.count { it.state == SwarmWorkerState.WAITING }
        val completedCount = swarmSession.workers.count { it.state == SwarmWorkerState.COMPLETED }
        val failedCount = swarmSession.workers.count { it.state == SwarmWorkerState.FAILED }
        val stoppedCount = swarmSession.workers.count {
            it.state == SwarmWorkerState.STOPPED || it.state == SwarmWorkerState.KILLED
        }
        val boardCount = swarmSession.board.size

        val baseLabel = when {
            activeCount > 0 -> if (activeCount == 1) t("Swarm: 1 agent active", "Enxame: 1 agente ativo") else t("Swarm: $activeCount agents active", "Enxame: $activeCount agentes ativos")
            waitingCount > 0 -> if (waitingCount == 1) t("Swarm: 1 agent waiting", "Enxame: 1 agente aguardando") else t("Swarm: $waitingCount agents waiting", "Enxame: $waitingCount agentes aguardando")
            failedCount > 0 && completedCount == 0 -> if (failedCount == 1) t("Swarm: 1 agent failed", "Enxame: 1 agente falhou") else t("Swarm: $failedCount agents failed", "Enxame: $failedCount agentes falharam")
            completedCount > 0 -> {
                if (failedCount > 0) t("Swarm: $completedCount done, $failedCount failed", "Enxame: $completedCount ok, $failedCount erro")
                else if (completedCount == 1) t("Swarm: 1 agent finished", "Enxame: 1 agente concluído")
                else t("Swarm: $completedCount agents finished", "Enxame: $completedCount agentes concluídos")
            }
            stoppedCount > 0 -> if (stoppedCount == 1) t("Swarm: 1 agent stopped", "Enxame: 1 agente parado") else t("Swarm: $stoppedCount agents stopped", "Enxame: $stoppedCount agentes parados")
            boardCount > 0 -> if (boardCount == 1) t("Swarm Board: 1 post", "Quadro: 1 postagem") else t("Swarm Board: $boardCount posts", "Quadro: $boardCount postagens")
            else -> t("Swarm ready", "Enxame pronto")
        }

        val fullLabel = if (boardCount > 0 && swarmSession.workers.isNotEmpty()) {
            "$baseLabel • $boardCount"
        } else {
            baseLabel
        }

        val dotColor = when {
            activeCount > 0 -> c.connectedGreen
            failedCount > 0 -> c.errorRed
            waitingCount > 0 -> c.warningAmber
            else -> c.onSurfaceMuted
        }
        val pillShape = RoundedCornerShape(20.dp)
        val borderTint = if (failedCount > 0 && activeCount == 0) c.errorRed.copy(alpha = 0.45f) else glassBorderColor()

        val openSwarmDesc = "$fullLabel. ${t("Open team roster and shared board.", "Abrir equipe e quadro compartilhado.")}"

        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .defaultMinSize(minHeight = 36.dp)
                .clip(pillShape)
                .glass(pillShape)
                .background(if (c.isDark) c.surfaceContainerHigh.copy(alpha = 0.50f) else c.surface.copy(alpha = 0.72f), pillShape)
                .border(0.75.dp, borderTint, pillShape)
                .plainClickable(onClick = onClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = openSwarmDesc
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (activeCount > 0 && !LocalReducedMotion.current) {
                val infiniteTransition = rememberInfiniteTransition(label = "swarm_pill_pulse")
                val pulseAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(800, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulse_alpha"
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer { alpha = pulseAlpha }
                        .background(dotColor, CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(dotColor, CircleShape)
                )
            }

            Icon(
                imageVector = Icons.Default.Groups,
                contentDescription = null,
                tint = if (failedCount > 0 && activeCount == 0) c.errorRed else c.primary,
                modifier = Modifier.size(15.dp)
            )

            Text(
                text = fullLabel,
                style = AppType.sans(12f, FontWeight.SemiBold, c.onSurface),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = c.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

