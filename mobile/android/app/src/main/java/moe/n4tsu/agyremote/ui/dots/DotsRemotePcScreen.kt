package moe.n4tsu.agyremote.ui.dots

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.androidworkspace.ui.i18n.AppLocalization
import kotlinx.coroutines.launch
import moe.n4tsu.agyremote.dots.DotRepository
import moe.n4tsu.agyremote.state.DeviceStatus
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.components.GlassHeaderAction
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.GlassScreenShell
import moe.n4tsu.agyremote.ui.components.GlassSectionCard
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.sheets.transportLabel
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * Liquid Glass control panel for a paired remote computer when using Dots in PC mode.
 * Shows live P2P telemetry, remote session controls, quick command dispatch, and an
 * optional external VNC/RDP/web desktop address launcher for full interactive screen control.
 */
@Composable
fun DotsRemotePcScreen(
    vm: WorkspaceViewModel,
    repo: DotRepository,
    onOpenChat: (String) -> Unit,
    onBack: () -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPt = remember(context, vm.appLanguage) { AppLocalization.isPortuguese(context) }
    val device = vm.selectedDevice
    val deviceId = device?.id.orEmpty()
    val savedUrl = repo.profile.value.remoteDesktopUrls[deviceId].orEmpty()
    var urlDraft by remember(deviceId, savedUrl) { mutableStateOf(savedUrl) }
    var commandDraft by remember { mutableStateOf("") }
    var dispatchBusy by remember { mutableStateOf(false) }

    val online = vm.status == DeviceStatus.CONNECTED
    val dotColor = when (vm.status) {
        DeviceStatus.CONNECTED -> c.connectedGreen
        DeviceStatus.STANDBY -> c.warningAmber
        DeviceStatus.OFFLINE -> c.onSurfaceMuted
    }
    val remoteChats = vm.chats.filter { it.host == deviceId }.take(6)

    GlassScreenShell(
        title = device?.name ?: if (isPt) "Tela do PC" else "PC Screen",
        subtitle = if (online) {
            "${transportLabel(vm.transportName)} · ${vm.latencyMs}ms"
        } else {
            if (isPt) "Offline" else "Offline"
        },
        onBack = onBack,
        actions = {
            GlassHeaderAction(
                icon = Icons.Outlined.Refresh,
                contentDescription = if (isPt) "Atualizar" else "Refresh",
                onClick = { vm.refreshActiveConnector() },
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(dotColor.copy(alpha = 0.14f))
                                .border(0.75.dp, dotColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.DesktopWindows, null, tint = dotColor, modifier = Modifier.size(22.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                device?.name.orEmpty(),
                                style = AppType.sans(16f, FontWeight.SemiBold, c.onSurface),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(
                                    device?.hardwareModel?.ifBlank { null },
                                    vm.info?.os?.ifBlank { null },
                                    vm.info?.agyVersion?.ifBlank { null }?.let { "AGY $it" },
                                ).joinToString(" · ").ifBlank {
                                    if (isPt) "Conector P2P pareado" else "Paired P2P connector"
                                },
                                style = AppType.sans(12.5f, color = c.onSurfaceVariant),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(Modifier.size(10.dp).background(dotColor, CircleShape))
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPillButton(
                            text = if (isPt) "Sincronizar" else "Sync",
                            icon = Icons.Outlined.Refresh,
                            onClick = { vm.refreshActiveConnector() },
                            modifier = Modifier.weight(1f),
                        )
                        if (vm.isRunning) {
                            GlassPillButton(
                                text = if (isPt) "Parar turno" else "Stop turn",
                                icon = Icons.Outlined.Stop,
                                filled = true,
                                tint = c.errorRed,
                                onClick = { vm.stop() },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Quick remote prompt / command via the paired AGY connector
            GlassSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isPt) "Enviar comando ao PC" else "Send command to PC",
                        style = AppType.sans(14.5f, FontWeight.SemiBold, c.onSurface),
                    )
                    OutlinedTextField(
                        value = commandDraft,
                        onValueChange = { commandDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                if (isPt) "Ex: verificar status do git e buildar o projeto" else "Ex: check git status and build project",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 3,
                    )
                    GlassPillButton(
                        text = if (dispatchBusy) (if (isPt) "Enviando…" else "Sending…") else (if (isPt) "Executar no PC" else "Run on PC"),
                        icon = Icons.Outlined.Send,
                        filled = true,
                        enabled = online && commandDraft.isNotBlank() && !dispatchBusy,
                        onClick = {
                            val text = commandDraft.trim()
                            if (text.isBlank()) return@GlassPillButton
                            dispatchBusy = true
                            scope.launch {
                                vm.draft = text
                                vm.send()
                                commandDraft = ""
                                dispatchBusy = false
                                vm.currentChatId?.let(onOpenChat) ?: onBack()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // External interactive screen streaming launcher (VNC / RDP / Moonlight / Web desktop)
            GlassSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isPt) "Controle visual da tela (VNC / RDP)" else "Visual screen control (VNC / RDP)",
                        style = AppType.sans(14.5f, FontWeight.SemiBold, c.onSurface),
                    )
                    Text(
                        if (isPt) {
                            "O agy-connector controla chats, arquivos e comandos via P2P. Para ver e mover o mouse na tela do PC em tempo real, configure o endereço VNC, RDP ou área de trabalho remota."
                        } else {
                            "agy-connector controls chats, files, and commands over P2P. To view and control the live PC screen, configure a VNC, RDP, or web remote desktop address."
                        },
                        style = AppType.sans(12.5f, color = c.onSurfaceVariant),
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("vnc://192.168.0.10:5900") },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPillButton(
                            text = if (isPt) "Salvar endereço" else "Save address",
                            onClick = {
                                if (deviceId.isNotBlank()) {
                                    repo.setRemoteDesktopUrl(deviceId, urlDraft.trim().ifBlank { null })
                                    vm.toast(if (isPt) "Endereço salvo" else "Address saved")
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        GlassPillButton(
                            text = if (isPt) "Abrir tela" else "Open screen",
                            icon = Icons.Outlined.OpenInNew,
                            filled = true,
                            enabled = urlDraft.trim().isNotBlank(),
                            onClick = {
                                val target = urlDraft.trim()
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    vm.toast(
                                        if (isPt) "Instale um app VNC/RDP compatível para abrir $target"
                                        else "Install a compatible VNC/RDP app to open $target",
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (remoteChats.isNotEmpty()) {
                GlassSectionCard {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(
                            if (isPt) "Sessões recentes no PC" else "Recent PC sessions",
                            style = AppType.sans(14f, FontWeight.SemiBold, c.onSurface),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        remoteChats.forEachIndexed { idx, chat ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .plainClickable { onOpenChat(chat.id) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Outlined.ChatBubbleOutline, null, tint = c.connectedGreen, modifier = Modifier.size(18.dp))
                                Text(
                                    chat.title.ifBlank { if (isPt) "Conversa sem título" else "Untitled chat" },
                                    style = AppType.sans(14.5f, color = c.onSurface),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (idx < remoteChats.lastIndex) {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.5.dp).background(glassBorderColor()))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
