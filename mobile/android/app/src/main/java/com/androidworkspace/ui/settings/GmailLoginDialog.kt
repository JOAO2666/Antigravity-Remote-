package com.androidworkspace.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.runtime.GmailOAuthClient
import com.androidworkspace.runtime.GmailOAuthClient.Companion.ValidationError
import com.androidworkspace.ui.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

@Composable
internal fun GmailLoginDialog(onDismiss: () -> Unit, onConnect: (GmailOAuthClient?) -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val colors = LocalAppColors.current
    var modify by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        loading = true
        errorMessage = null
        val allowChanges = modify
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content") { "Unsupported URI scheme" }
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalArgumentException("Unable to read selected file")
                    stream.use { GmailOAuthClient.read(it, allowChanges) }
                }
            }
            loading = false
            result.onSuccess { client ->
                onConnect(client)
            }.onFailure { err ->
                errorMessage = when ((err as? GmailOAuthClient.Companion.InvalidClientException)?.reason) {
                    ValidationError.WEB_CLIENT_NOT_DESKTOP -> context.let {
                        com.androidworkspace.ui.i18n.AppLocalization.tr(
                            it,
                            "This file is a Web OAuth client. Create a Desktop app OAuth client in Google Cloud and import that JSON.",
                            "Esse arquivo é um cliente OAuth Web. Crie um cliente OAuth do tipo App para computador no Google Cloud e importe o JSON dele.",
                        )
                    }
                    ValidationError.INVALID_JSON -> com.androidworkspace.ui.i18n.AppLocalization.tr(
                        context,
                        "The selected file is not a valid JSON file.",
                        "O arquivo selecionado não é um JSON válido.",
                    )
                    ValidationError.MISSING_CLIENT_ID, ValidationError.MISSING_CLIENT_SECRET -> com.androidworkspace.ui.i18n.AppLocalization.tr(
                        context,
                        "Missing client_id or client_secret inside the Desktop OAuth JSON.",
                        "Falta client_id ou client_secret no JSON do cliente OAuth para computador.",
                    )
                    ValidationError.INVALID_CLIENT_ID_FORMAT, ValidationError.INVALID_CLIENT_SECRET_FORMAT -> com.androidworkspace.ui.i18n.AppLocalization.tr(
                        context,
                        "The OAuth credentials format is invalid. Download a fresh Desktop OAuth JSON from Google Cloud.",
                        "O formato das credenciais OAuth é inválido. Baixe novamente o JSON do cliente para computador no Google Cloud.",
                    )
                    ValidationError.EMPTY_OR_TOO_LARGE -> com.androidworkspace.ui.i18n.AppLocalization.tr(
                        context,
                        "File is empty or too large. Select the small Google Cloud OAuth JSON file.",
                        "Arquivo vazio ou grande demais. Selecione o JSON OAuth baixado do Google Cloud.",
                    )
                    else -> com.androidworkspace.ui.i18n.AppLocalization.tr(
                        context,
                        "Select the JSON for a Desktop OAuth client.",
                        "Selecione o JSON de um cliente OAuth para computador.",
                    )
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colors.surfaceContainerHigh,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurfaceVariant,
        title = {
            Text(
                t("Connect Gmail", "Conectar Gmail"),
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    t(
                        "Google currently blocks the built-in default Gmail client with 403 restricted_client (unregistered Gmail scopes). To connect safely with your account:",
                        "O Google bloqueia atualmente o cliente padrão integrado do Gmail com erro 403 restricted_client (escopos não registrados). Para conectar com segurança:",
                    ),
                    fontSize = 13.5.sp,
                    color = colors.onSurfaceVariant,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.onSurface.copy(alpha = if (colors.isDark) 0.06f else 0.04f))
                        .border(0.75.dp, glassBorderColor(), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        t("1. Enable the Gmail API in Google Cloud.", "1. Ative a Gmail API no seu projeto do Google Cloud."),
                        fontSize = 12.5.sp,
                        color = colors.onSurface,
                    )
                    Text(
                        t("2. Configure OAuth consent and add your Gmail as a test user.", "2. Configure a tela de consentimento e adicione seu e-mail em Usuários de teste."),
                        fontSize = 12.5.sp,
                        color = colors.onSurface,
                    )
                    Text(
                        t("3. Create a Desktop app OAuth client, download its JSON, and import it here (used only for this login).", "3. Crie um cliente OAuth para computador, baixe o JSON e importe abaixo (usado só neste login, nunca salvo no app)."),
                        fontSize = 12.5.sp,
                        color = colors.onSurface,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    GlassPillButton(
                        text = t("Open Google Cloud", "Abrir Google Cloud"),
                        onClick = { runCatching { links.openUri("https://console.cloud.google.com/auth/clients") } },
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .toggleable(value = modify, enabled = !loading) { modify = it }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = modify,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = colors.connectedGreen),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        t(
                            "Allow sending, drafts and edits (default: read-only)",
                            "Permitir enviar, rascunhar e alterar (padrão: só leitura)",
                        ),
                        fontSize = 13.sp,
                        color = colors.onSurface,
                    )
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        fontSize = 12.5.sp,
                        color = colors.errorRed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.errorRed.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                TextButton(enabled = !loading, onClick = { onConnect(null) }) {
                    Text(
                        t(
                            "Try default client anyway",
                            "Tentar cliente padrão mesmo assim",
                        ),
                        fontSize = 12.5.sp,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        },
        confirmButton = {
            GlassPillButton(
                text = if (loading) t("Reading...", "Lendo...") else t("Import JSON", "Importar JSON"),
                filled = true,
                enabled = !loading,
                tint = colors.connectedGreen,
                onClick = {
                    val launchRes = runCatching { picker.launch("*/*") }
                    if (launchRes.isFailure) {
                        errorMessage = com.androidworkspace.ui.i18n.AppLocalization.tr(
                            context,
                            "Unable to open file picker.",
                            "Não foi possível abrir o seletor de arquivos.",
                        )
                    }
                },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t("Cancel", "Cancelar"), color = colors.onSurface)
            }
        },
    )
}
