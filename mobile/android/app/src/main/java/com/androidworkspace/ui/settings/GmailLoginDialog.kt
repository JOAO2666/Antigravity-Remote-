package com.androidworkspace.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.androidworkspace.runtime.GmailOAuthClient
import com.androidworkspace.ui.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

@Composable
internal fun GmailLoginDialog(onDismiss: () -> Unit, onConnect: (GmailOAuthClient?) -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val colors = LocalAppColors.current
    var modify by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        loading = true
        val allowChanges = modify
        scope.launch {
            val client = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content")
                    context.contentResolver.openInputStream(uri)?.use { GmailOAuthClient.read(it, allowChanges) }
                }.getOrNull()
            }
            loading = false
            invalid = client == null
            if (client != null) onConnect(client)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerHigh,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurfaceVariant,
        title = { Text(t("Connect Gmail", "Conectar Gmail")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t(
                    "If Google blocks the default client (403 restricted_client), enable the Gmail API in your Google Cloud project, configure consent and add your account as a test user. Create a Desktop OAuth client and import its JSON.",
                    "Se o Google bloquear o cliente padrão (403 restricted_client), ative a API Gmail no seu projeto do Google Cloud, configure o consentimento e inclua sua conta nos usuários de teste. Crie um cliente OAuth para computador e importe o JSON."
                ))
                TextButton(onClick = { runCatching { links.openUri("https://console.cloud.google.com/auth/clients") } }) {
                    Text(t("Open Google Cloud", "Abrir Google Cloud"), color = colors.connectedGreen)
                }
                Text(t("Your client requests read-only access by default.", "Seu cliente pede apenas leitura por padrão."))
                Row(Modifier.fillMaxWidth().toggleable(value = modify, enabled = !loading) { modify = it },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(modify, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = colors.connectedGreen))
                    Spacer(Modifier.width(10.dp))
                    Text(t("Also allow sending and changing messages", "Permitir também enviar e alterar mensagens"))
                }
                if (invalid) Text(t("Select the JSON for a Desktop OAuth client.", "Selecione o JSON de um cliente OAuth para computador."), color = colors.errorRed)
                TextButton(enabled = !loading, onClick = { onConnect(null) }) {
                    Text(t("Use default client with its own permissions", "Usar cliente padrão com as permissões dele"), color = colors.onSurface)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !loading, onClick = {
                invalid = runCatching { picker.launch("*/*") }.isFailure
            }) { Text(t("Import JSON", "Importar JSON"), color = colors.connectedGreen) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel", "Cancelar"), color = colors.onSurface) } },
    )
}
