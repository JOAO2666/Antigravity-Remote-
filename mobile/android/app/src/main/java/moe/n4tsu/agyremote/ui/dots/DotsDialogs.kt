package moe.n4tsu.agyremote.ui.dots

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.androidworkspace.ui.i18n.AppLocalization
import moe.n4tsu.agyremote.dots.DotProfile
import moe.n4tsu.agyremote.dots.DotRepository
import moe.n4tsu.agyremote.dots.DotScheduleKind
import moe.n4tsu.agyremote.dots.DotVoicePreset
import moe.n4tsu.agyremote.ui.components.AppToggle
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.sheets.SheetColors
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import java.util.Locale

@Composable
internal fun DotEditNameDialog(
    currentName: String,
    hasCustomName: Boolean,
    accountName: String?,
    isPt: Boolean,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalAppColors.current
    var draft by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SheetColors.background,
        title = {
            Text(
                if (isPt) "Editar nome do Dot" else "Edit Dot name",
                style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    placeholder = { Text(accountName ?: "Ultron") },
                    supportingText = {
                        Text(
                            if (isPt) {
                                "Altera apenas o nome do seu Dot, sem mexer na conta Google/Antigravity."
                            } else {
                                "Changes only your Dot name without affecting your Google/Antigravity account."
                            },
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft.trim().ifBlank { null }); onDismiss() }) {
                Text(if (isPt) "Salvar" else "Save", color = c.connectedGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasCustomName) {
                    TextButton(onClick = { onSave(null); onDismiss() }) {
                        Text(if (isPt) "Usar conta" else "Use account", color = c.onSurfaceVariant)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(if (isPt) "Cancelar" else "Cancel", color = c.onSurface)
                }
            }
        },
    )
}

@Composable
internal fun DotVoicePickerDialog(
    currentVoiceId: String,
    dotName: String,
    isPt: Boolean,
    onSelect: (DotVoicePreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    var selectedId by remember(currentVoiceId) { mutableStateOf(currentVoiceId) }
    var ttsReady by remember { mutableStateOf(false) }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching {
                    instance?.language = if (isPt) Locale.forLanguageTag("pt-BR") else Locale.US
                }
                ttsReady = true
            }
        }
        instance
    }

    DisposableEffect(tts) {
        onDispose { runCatching { tts.stop(); tts.shutdown() } }
    }

    fun preview(preset: DotVoicePreset) {
        if (!ttsReady) return
        runCatching {
            tts.setSpeechRate(preset.rate)
            tts.setPitch(preset.pitch)
            val line = if (isPt) "Olá, eu sou $dotName. Estou pronto para ajudar." else "Hello, I am $dotName. I am ready to help."
            tts.speak(line, TextToSpeech.QUEUE_FLUSH, null, "dot_voice_preview")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SheetColors.background,
        title = {
            Text(
                if (isPt) "Alterar voz do Dot" else "Change Dot voice",
                style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DotVoicePreset.entries.forEach { preset ->
                    val active = preset.id == selectedId
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) c.connectedGreen.copy(alpha = 0.14f) else c.onSurface.copy(alpha = 0.05f))
                            .border(
                                0.75.dp,
                                if (active) c.connectedGreen.copy(alpha = 0.55f) else glassBorderColor(),
                                RoundedCornerShape(14.dp),
                            )
                            .plainClickable {
                                selectedId = preset.id
                                preview(preset)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Outlined.GraphicEq,
                            null,
                            tint = if (active) c.connectedGreen else c.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (isPt) preset.labelPt else preset.labelEn,
                                style = AppType.sans(14.5f, FontWeight.Medium, c.onSurface),
                            )
                            Text(
                                "${preset.rate}x · pitch ${preset.pitch}",
                                style = AppType.mono(11f, color = c.onSurfaceMuted),
                            )
                        }
                        if (active) {
                            Icon(Icons.Outlined.Check, null, tint = c.connectedGreen, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSelect(DotVoicePreset.fromId(selectedId))
                onDismiss()
            }) {
                Text(if (isPt) "Aplicar" else "Apply", color = c.connectedGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isPt) "Cancelar" else "Cancel", color = c.onSurfaceVariant)
            }
        },
    )
}

@Composable
internal fun DotIdentityQuickDialog(
    profile: DotProfile,
    accountName: String?,
    accountAvatarPath: String?,
    effectiveName: String,
    effectiveAvatarPath: String?,
    isPt: Boolean,
    onPickAvatar: () -> Unit,
    onEditName: () -> Unit,
    onEditVoice: () -> Unit,
    onSaveInterval: (Long, Boolean, Boolean) -> Unit,
    onResetToAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalAppColors.current
    var bgEnabled by remember(profile.backgroundEnabled) { mutableStateOf(profile.backgroundEnabled) }
    var autoApprove by remember(profile.autoApproveLowRisk) { mutableStateOf(profile.autoApproveLowRisk) }
    var interval by remember(profile.backgroundIntervalMinutes) { mutableLongStateOf(profile.backgroundIntervalMinutes) }
    val intervals = listOf(15L, 30L, 60L, 180L, 360L)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SheetColors.background,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DotAvatar(
                    avatarPath = effectiveAvatarPath,
                    displayName = effectiveName,
                    size = 44.dp,
                    revealKey = "identity-dialog",
                )
                Column {
                    Text(effectiveName, style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface))
                    Text(
                        if (isPt) "Independente da conta Google" else "Separate from Google account",
                        style = AppType.sans(12f, color = c.onSurfaceVariant),
                    )
                }
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPillButton(
                        text = if (isPt) "Avatar" else "Avatar",
                        icon = Icons.Outlined.Person,
                        onClick = { onDismiss(); onPickAvatar() },
                        modifier = Modifier.weight(1f),
                    )
                    GlassPillButton(
                        text = if (isPt) "Nome" else "Name",
                        onClick = { onDismiss(); onEditName() },
                        modifier = Modifier.weight(1f),
                    )
                }
                GlassPillButton(
                    text = if (isPt) "Alterar voz" else "Change voice",
                    icon = Icons.Outlined.GraphicEq,
                    onClick = { onDismiss(); onEditVoice() },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isPt) "Trabalho 24h em segundo plano" else "24h background execution",
                            style = AppType.sans(13.5f, FontWeight.Medium, c.onSurface),
                        )
                        Text(
                            if (isPt) "Executa tarefas agendadas mesmo com o app fechado" else "Runs scheduled tasks even when closed",
                            style = AppType.sans(11.5f, color = c.onSurfaceVariant),
                        )
                    }
                    AppToggle(checked = bgEnabled, onCheckedChange = { bgEnabled = it })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isPt) "Aprovar baixo risco" else "Auto-approve low risk",
                            style = AppType.sans(13.5f, FontWeight.Medium, c.onSurface),
                        )
                        Text(
                            if (isPt) "Permite rodar no modo Auto sem travar" else "Lets background runs use Auto mode",
                            style = AppType.sans(11.5f, color = c.onSurfaceVariant),
                        )
                    }
                    AppToggle(checked = autoApprove, onCheckedChange = { autoApprove = it })
                }
                Text(
                    if (isPt) "Frequência de checagem" else "Check frequency",
                    style = AppType.sans(12.5f, FontWeight.Medium, c.onSurfaceVariant),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    intervals.forEach { min ->
                        val label = if (min >= 60) "${min / 60}h" else "${min}m"
                        val active = interval == min
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (active) c.connectedGreen.copy(alpha = 0.22f) else c.onSurface.copy(alpha = 0.06f))
                                .border(0.75.dp, if (active) c.connectedGreen else glassBorderColor(), CircleShape)
                                .plainClickable { interval = min }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = AppType.mono(11.5f, FontWeight.SemiBold, if (active) c.connectedGreen else c.onSurface))
                        }
                    }
                }
                if (!profile.customName.isNullOrBlank() || !profile.customAvatarPath.isNullOrBlank()) {
                    GlassPillButton(
                        text = if (isPt) "Restaurar da conta Google" else "Restore from Google account",
                        icon = Icons.Outlined.Restore,
                        onClick = { onResetToAccount(); onDismiss() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!accountName.isNullOrBlank() || !accountAvatarPath.isNullOrBlank()) {
                    Text(
                        if (isPt) "Sua conta principal (${accountName ?: "Google"}) permanece intacta."
                        else "Your main account (${accountName ?: "Google"}) stays untouched.",
                        style = AppType.sans(11f, color = c.onSurfaceMuted),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSaveInterval(interval, bgEnabled, autoApprove); onDismiss() }) {
                Text(if (isPt) "Salvar" else "Save", color = c.connectedGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isPt) "Fechar" else "Close", color = c.onSurfaceVariant)
            }
        },
    )
}

@Composable
internal fun DotNewTaskDialog(
    initialObjective: String = "",
    isPt: Boolean,
    onCreate: (title: String, objective: String, kind: DotScheduleKind, intervalMin: Long, dailyHour: Int, runNow: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalAppColors.current
    var title by remember { mutableStateOf("") }
    var objective by remember(initialObjective) { mutableStateOf(initialObjective) }
    var kind by remember { mutableStateOf(DotScheduleKind.INTERVAL) }
    var intervalMin by remember { mutableLongStateOf(60L) }
    var dailyHour by remember { mutableIntStateOf(9) }
    var runNow by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SheetColors.background,
        title = {
            Text(
                if (isPt) "Nova tarefa contínua" else "New continuous task",
                style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface),
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(if (isPt) "Título curto" else "Short title") },
                    placeholder = { Text(if (isPt) "Ex: Resumo diário do projeto" else "Ex: Daily project summary") },
                )
                OutlinedTextField(
                    value = objective,
                    onValueChange = { objective = it },
                    minLines = 2,
                    maxLines = 4,
                    label = { Text(if (isPt) "Objetivo do Dot" else "Dot objective") },
                    placeholder = { Text(if (isPt) "Descreva o que o Dot deve acompanhar em segundo plano…" else "Describe what the Dot should work on…") },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        DotScheduleKind.ONCE to (if (isPt) "Uma vez" else "Once"),
                        DotScheduleKind.INTERVAL to (if (isPt) "Repetir" else "Repeat"),
                        DotScheduleKind.DAILY to (if (isPt) "Diário" else "Daily"),
                    ).forEach { (k, label) ->
                        val active = kind == k
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (active) c.connectedGreen.copy(alpha = 0.22f) else c.onSurface.copy(alpha = 0.06f))
                                .border(0.75.dp, if (active) c.connectedGreen else glassBorderColor(), CircleShape)
                                .plainClickable { kind = k }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = AppType.sans(12f, FontWeight.Medium, if (active) c.connectedGreen else c.onSurface))
                        }
                    }
                }
                if (kind == DotScheduleKind.INTERVAL) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15L, 30L, 60L, 180L).forEach { min ->
                            val label = if (min >= 60) "${min / 60}h" else "${min}m"
                            val active = intervalMin == min
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (active) c.connectedGreen.copy(alpha = 0.2f) else c.onSurface.copy(alpha = 0.05f))
                                    .border(0.75.dp, if (active) c.connectedGreen else glassBorderColor(), CircleShape)
                                    .plainClickable { intervalMin = min }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(label, style = AppType.mono(11.5f, FontWeight.SemiBold, if (active) c.connectedGreen else c.onSurface))
                            }
                        }
                    }
                }
                if (kind == DotScheduleKind.DAILY) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(8, 9, 12, 18, 21).forEach { hr ->
                            val active = dailyHour == hr
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (active) c.connectedGreen.copy(alpha = 0.2f) else c.onSurface.copy(alpha = 0.05f))
                                    .border(0.75.dp, if (active) c.connectedGreen else glassBorderColor(), CircleShape)
                                    .plainClickable { dailyHour = hr }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${hr}h", style = AppType.mono(11.5f, FontWeight.SemiBold, if (active) c.connectedGreen else c.onSurface))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isPt) "Executar também agora" else "Run immediately as well",
                        style = AppType.sans(13.5f, color = c.onSurface),
                        modifier = Modifier.weight(1f),
                    )
                    AppToggle(checked = runNow, onCheckedChange = { runNow = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() || objective.isNotBlank(),
                onClick = {
                    val t = title.trim().ifBlank { objective.trim().take(36) }
                    val o = objective.trim().ifBlank { t }
                    onCreate(t, o, kind, intervalMin, dailyHour, runNow)
                    onDismiss()
                },
            ) {
                Text(if (isPt) "Agendar" else "Schedule", color = c.connectedGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isPt) "Cancelar" else "Cancel", color = c.onSurfaceVariant)
            }
        },
    )
}

@Composable
internal fun DotDocumentEditorDialog(
    title: String,
    subtitle: String,
    initialText: String,
    isPt: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalAppColors.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SheetColors.background,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = AppType.sans(17f, FontWeight.Bold, c.onSurface))
                Text(subtitle, style = AppType.sans(11.5f, color = c.warningAmber))
            }
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 6,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        if (isPt) "Adicione instruções ou memórias persistentes…" else "Add persistent instructions or memories…",
                    )
                },
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text); onDismiss() }) {
                Text(if (isPt) "Salvar" else "Save", color = c.connectedGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isPt) "Fechar" else "Close", color = c.onSurfaceVariant)
            }
        },
    )
}
