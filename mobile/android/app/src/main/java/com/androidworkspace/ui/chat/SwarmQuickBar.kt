package com.androidworkspace.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.androidworkspace.ui.i18n.t
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.liquidSquish
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * Quick-command horizontal toolbar above prompt input for Teamwork, Swarm,
 * Workflow, and Multi-Agent slash commands, styled in AGY Liquid Glass.
 */
@Composable
fun SwarmQuickBar(
    onCommandClick: (String) -> Unit,
    onOpenSwarmBoard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SwarmChip(
            icon = Icons.Rounded.Forum,
            label = t("Swarm Board", "Painel do Enxame"),
            description = t("Open Swarm Board", "Abrir painel do enxame"),
            isPrimary = true,
            onClick = onOpenSwarmBoard
        )

        SwarmChip(icon = Icons.Rounded.Hub, label = "/teamwork", onClick = { onCommandClick("/teamwork ") })
        SwarmChip(icon = Icons.Rounded.FastForward, label = "/teamwork (auto)", onClick = { onCommandClick("/teamwork [skip-interview] ") })
        SwarmChip(icon = Icons.Rounded.Groups, label = "/swarm", onClick = { onCommandClick("/swarm ") })
        SwarmChip(icon = Icons.Rounded.AccountTree, label = "/workflow", onClick = { onCommandClick("/workflow ") })
        SwarmChip(icon = Icons.Rounded.Architecture, label = "/plan", onClick = { onCommandClick("/plan ") })
        SwarmChip(icon = Icons.Rounded.Bolt, label = "/boost", onClick = { onCommandClick("/boost ") })
    }
}

@Composable
private fun SwarmChip(
    icon: ImageVector,
    label: String,
    description: String = "$label command",
    isPrimary: Boolean = false,
    onClick: () -> Unit
) {
    val c = LocalAppColors.current
    val bg = if (isPrimary) {
        c.connectedGreen.copy(alpha = if (c.isDark) 0.22f else 0.16f)
    } else {
        c.onSurface.copy(alpha = if (c.isDark) 0.08f else 0.05f)
    }
    val border = if (isPrimary) c.connectedGreen.copy(alpha = 0.45f) else glassBorderColor()
    val fg = if (isPrimary) {
        if (c.isDark) Brand.mint else c.connectedGreen
    } else {
        c.onSurface
    }
    val iconTint = if (isPrimary) fg else c.connectedGreen
    val alpha by animateFloatAsState(1f, label = "swarmChipAlpha")

    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .liquidSquish()
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(0.75.dp, border, CircleShape)
            .plainClickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint.copy(alpha = alpha),
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = AppType.sans(12f, if (isPrimary) FontWeight.Bold else FontWeight.Medium, fg),
            maxLines = 1
        )
    }
}

