package moe.n4tsu.agyremote.ui.sheets

import moe.n4tsu.agyremote.ui.workspace.LocalToolPages
import android.Manifest
import android.content.pm.PackageManager
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.res.vectorResource
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import moe.n4tsu.agyremote.BuildConfig
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.widthIn
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.state.DeviceStatus
import moe.n4tsu.agyremote.state.IndicatorStyle
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.workspace.compactTitle
import moe.n4tsu.agyremote.ui.components.ComputerRing
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.PanTool
import moe.n4tsu.agyremote.ui.components.ThinkingIndicator
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.components.AppToggle
import moe.n4tsu.agyremote.ui.theme.ThemeSetting
import moe.n4tsu.agyremote.ui.workspace.defaultModes
import moe.n4tsu.agyremote.ui.workspace.modeIcon

/** Settings (spec 8): computer card, grouped rows with 29 dp icon tiles, and its sub-pages. */
@Composable
fun SettingsSheet(
    vm: WorkspaceViewModel,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onOpenTool: ((String) -> Unit)? = null,
) {
    var page by remember { mutableStateOf("main") }
    AppSheet(onDismiss, large = true) {
        val hideThen = LocalHideSheetThen.current
        val main = { page = "main" }
        val signIn = { onDismiss(); vm.requestLocalSignIn() }
        val openToolAfterHide: (String) -> Unit = { t ->
            val run: () -> Unit = { onDismiss(); onOpenTool?.invoke(t) }
            hideThen?.invoke(run) ?: run()
        }
        androidx.activity.compose.BackHandler(enabled = page != "main") { page = if (page == "connectors") "computer" else "main" }
        SheetPages(page, { it == "main" }, pop = { from, to -> to == "main" || from == "connectors" && to == "computer" }) { shown -> when (shown) {
            "computer" -> ComputerPage(vm, onBack = { page = "main" }, onDone = onDismiss, onComputers = { page = "connectors" })
            "connectors" -> ComputerPickerSheet(vm, onDismiss, onScan, back = { page = "computer" })
            "model" -> ModelPickerSheet(vm, onSignIn = signIn, back = main, onDismiss = onDismiss)
            "usage" -> UsageSheet(vm, onSignIn = signIn, back = main, onDismiss = onDismiss)
            "about" -> AboutAgyPage(main)
            "appearance" -> AppearancePage(vm, onBack = { page = "main" }, onDone = onDismiss)
            "reset" -> ResetPage(vm, onBack = { page = "main" }, onDone = onDismiss)
            "licenses" -> LicensesPage(onBack = { page = "main" })
            "notifications" -> NotificationsPage(vm, onBack = main)
            "local" -> LocalToolPages(vm, onDismiss, openToolAfterHide) { open ->
                LocalRuntimePage(vm, onBack = main, onOpenTool = open)
            }
            "voice" -> VoicePage(vm, onBack = { page = "main" }, onOpenVoice = { openToolAfterHide("voice") })
            "ecosystem" -> LocalToolPages(vm, onDismiss, openToolAfterHide) { open ->
                EcosystemPages(vm, onBack = main, onTool = open, close = onDismiss)
            }
            else -> MainPage(vm, onDone = onDismiss, onModel = { page = "model" }, onUsage = { page = "usage" }, go = { page = it })
        } }
    }
    if (vm.showNotificationExplainer) {
        NotificationsExplainerSheet(remotePush = vm.firebaseReady, onDismiss = { vm.showNotificationExplainer = false }, alreadyOn = vm.notificationsEnabled, onConfirm = { vm.confirmNotificationsTapped() })
    }
}

@Composable
private fun MainPage(vm: WorkspaceViewModel, onDone: () -> Unit, onModel: () -> Unit, onUsage: () -> Unit, go: (String) -> Unit) {
    val c = LocalAppColors.current
    var confirmReset by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    SheetBar(stringResource(R.string.settings), onDone = onDone)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 28.dp).navigationBarsPadding()) {
        val d = vm.selectedDevice
        if (d != null) {
            val validAccountName = remember(vm.userDisplayName) {
                moe.n4tsu.agyremote.ui.chat.HomePrompts.formatShortDisplayName(
                    vm.userDisplayName?.takeIf { com.androidworkspace.runtime.AccountProfileResolver.isValidAccountDisplayName(it) }
                )
            }
            val accountAvatarPath by vm.appSettings.userAvatarPath.collectAsState()
            val hasAccountPhoto = remember(accountAvatarPath) {
                com.androidworkspace.runtime.AccountProfileResolver.hasValidCachedAvatar(accountAvatarPath)
            }
            val cardTitle = if (d.isLocal && !validAccountName.isNullOrBlank()) validAccountName else d.name
            Row(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().background(SheetColors.card, RoundedCornerShape(24.dp))
                    .plainClickable { go("computer") }.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val ring = when (vm.status) { DeviceStatus.CONNECTED -> c.connectedGreen; DeviceStatus.STANDBY -> c.warningAmber; DeviceStatus.OFFLINE -> c.accentRing.copy(alpha = 0.85f) }
                if (d.isLocal && hasAccountPhoto) {
                    moe.n4tsu.agyremote.ui.components.AccountAvatar(
                        avatarPath = accountAvatarPath,
                        displayName = cardTitle,
                        size = 52.dp,
                        ringColor = ring,
                        ringWidth = 2.dp,
                        ringInset = 1.5.dp,
                    )
                } else {
                    Box(Modifier.size(52.dp).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(moe.n4tsu.agyremote.ui.components.deviceIcon(d.hardwareModel), null, Modifier.size(22.dp), tint = c.onSurface)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(cardTitle, style = AppType.sans(18f, FontWeight.SemiBold, c.onSurface), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (d.isDemo) DemoBadge()
                        if (d.isLocal) LocalBadge()
                    }
                    ComputerStatusText(vm)
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = c.onSurfaceMuted)
            }
            Spacer(Modifier.height(36.dp))
        }
        Group(listOfNotNull(
            { SheetRow(stringResource(R.string.notifications), Icons.Outlined.NotificationsNone, value = stringResource(if (vm.notificationsEnabled) R.string.on else R.string.off), chevron = true, onClick = { go("notifications") }) },
            { SheetRow(stringResource(R.string.appearance), Icons.Outlined.Contrast, value = themeName(vm.theme), chevron = true, onClick = { go("appearance") }) },
            { SheetRow(stringResource(R.string.usage), Icons.Outlined.Speed, value = vm.gaugePercent?.let { "$it%" },
                chevron = true, onClick = onUsage) },
            { SheetRow(stringResource(R.string.local_runtime), Icons.Outlined.Smartphone, value = if (vm.isLocalRuntimeReady) vm.appSettings.selectedEngine.value.displayName else stringResource(R.string.local_setup_needed), chevron = true, onClick = { go("local") }) },
            { SheetRow(stringResource(R.string.voice_audio), Icons.Outlined.Mic, chevron = true, onClick = { go("voice") }) },
            { SheetRow(stringResource(R.string.ecosystem), Icons.Outlined.Extension, chevron = true, onClick = { go("ecosystem") }) },
        ))
        val modes = vm.modes
        if (vm.models.isNotEmpty() || modes.isNotEmpty()) {
        SectionHeader(stringResource(R.string.chat))
        Group(listOfNotNull(
            if (vm.models.isEmpty()) null else ({ SheetRow(stringResource(R.string.model), Icons.Outlined.Memory, value = if (vm.isLocalSelected) vm.selectedModel?.compactTitle else vm.selectedModel?.name, chevron = true, onClick = onModel) }),
            if (modes.isEmpty()) null else ({
                Box {
                    SheetRow(stringResource(R.string.mode), Icons.Outlined.Tune, value = vm.selectedMode?.name ?: modes.firstOrNull()?.name, onClick = { modeMenu = true }) {
                        Icon(Icons.Outlined.UnfoldMore, null, Modifier.padding(start = 4.dp).size(18.dp), tint = c.onSurfaceVariant)
                    }
                    Box(Modifier.matchParentSize().padding(end = 16.dp)) {
                        moe.n4tsu.agyremote.ui.components.AppMenu(modeMenu, { modeMenu = false }, alignChecks = true) {
                            modes.forEach { m -> item(m.name, checked = m.id == vm.currentModeId) { vm.selectMode(m.id) } }
                        }
                    }
                }
            }),
        ))
        vm.selectedMode?.description?.takeIf { it.isNotEmpty() }?.let { SectionFooter(it) }
        }
        SectionHeader(stringResource(R.string.about))
        Group(listOf(
            {
                SheetRow(stringResource(R.string.version), Icons.Outlined.Info,
                    value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    chevron = true, onClick = { go("about") })
            },
            { SheetRow(stringResource(R.string.license), Icons.Outlined.Description, value = "AGPL-3.0", chevron = true, onClick = { go("licenses") }) },
            {
                val links = androidx.compose.ui.platform.LocalUriHandler.current
                SheetRow(stringResource(R.string.source_code), androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_github_mark),
                    value = stringResource(R.string.github), onClick = { runCatching { links.openUri(REPO_URL) } })
            },
            {
                val links = androidx.compose.ui.platform.LocalUriHandler.current
                SheetRow(stringResource(R.string.privacy_policy), Icons.Outlined.PanTool, onClick = { runCatching { links.openUri(PRIVACY_URL) } })
            },
        ))
        Spacer(Modifier.height(36.dp))
        Group(listOf { SheetRow(stringResource(R.string.reset_app), Icons.Outlined.RestartAlt, titleColor = c.errorRed, chevron = true, onClick = { go("reset") }) })
    }

}

@Composable
private fun themeName(t: ThemeSetting) = stringResource(when (t) { ThemeSetting.SYSTEM -> R.string.system; ThemeSetting.DARK -> R.string.dark; ThemeSetting.LIGHT -> R.string.light })


/** "Online · 12 ms" in green, "Connecting…" in amber, or "Offline". */
@Composable
private fun ComputerStatusText(vm: WorkspaceViewModel) {
    val c = LocalAppColors.current
    when (vm.status) {
        DeviceStatus.CONNECTED -> Text(if (vm.isLocalSelected) stringResource(R.string.live_latency) else stringResource(R.string.online_x_ms, vm.latencyMs), style = AppType.sans(14f, color = c.connectedGreen))
        DeviceStatus.STANDBY -> Text(stringResource(R.string.connecting), style = AppType.sans(14f, color = c.warningAmber))
        DeviceStatus.OFFLINE -> Text(stringResource(R.string.offline), style = AppType.sans(14f, color = c.onSurfaceVariant))
    }
}

@Composable
private fun ComputerPage(vm: WorkspaceViewModel, onBack: () -> Unit, onDone: () -> Unit, onComputers: () -> Unit) {
    val c = LocalAppColors.current
    val d = vm.selectedDevice ?: return
    val i = vm.info
    SheetBar(d.name, onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 28.dp).navigationBarsPadding()) {
        val agy = i?.agyVersion.orEmpty()
        Group(listOfNotNull(
            { SheetRow(stringResource(R.string.name), value = d.name) },
            if (!d.isLocal) null else ({
                val engine by vm.appSettings.selectedEngine.collectAsState()
                SheetRow(stringResource(R.string.tool_engines), value = engine.displayName, chevron = true, onClick = onComputers)
            }),
            if (d.hardwareModel.isEmpty()) null else ({ SheetRow(stringResource(R.string.hardware), value = d.hardwareModel) }),
            if (agy.isEmpty()) null else ({ SheetRow(stringResource(R.string.agy), value = agy) }),
            { SheetRow(stringResource(R.string.agy_connector), value = i?.connectorVersion?.ifEmpty { null } ?: stringResource(R.string.unknown)) },
        ), inset = 20.dp)
        when {
            vm.versionIssue == moe.n4tsu.agyremote.state.VersionProblem.UPDATE_CONNECTOR -> SectionFooter(stringResource(R.string.connector_too_old_footer, moe.n4tsu.agyremote.state.MINIMUM_CONNECTOR))
            !vm.connectorUpdateNote.isNullOrEmpty() -> SectionFooter(stringResource(R.string.update_available_x_agy_connector_installs_it_aut, vm.connectorUpdateNote.orEmpty()))
        }
        SectionHeader(stringResource(R.string.connection))
        Group(listOfNotNull(
            { SheetRow(stringResource(R.string.status), value = stringResource(when (vm.status) { DeviceStatus.CONNECTED -> R.string.online; DeviceStatus.STANDBY -> R.string.connecting; DeviceStatus.OFFLINE -> R.string.offline })) },
            if (vm.transportName.isEmpty()) null else ({ SheetRow(stringResource(R.string.transport), value = transportLabel(vm.transportName)) }),
            { SheetRow(stringResource(R.string.latency), value = if (vm.isLocalSelected) stringResource(R.string.live_latency) else "${vm.latencyMs} ms") },
        ), inset = 20.dp)
        SectionHeader(stringResource(R.string.relay))
        Group(listOf {
            SheetRow(stringResource(R.string.use_relay_when_needed)) {
                AppToggle(vm.relayAllowed, { vm.setRelayAllowed(it) })
            }
        })
        SectionFooter(stringResource(R.string.when_your_phone_can_t_reach_this_computer_direct))
        Spacer(Modifier.height(28.dp))
        Group(listOf { SheetRow(stringResource(R.string.switch_or_add_computer), titleColor = c.primary, onClick = onComputers) })
    }
}

const val REPO_URL = "https://github.com/JOAO2666/Antigravity-Remote-"
const val PRIVACY_URL = "https://n4t.su/agy/privacy"

/** One entry of assets/licenses.json (tools/gen_licenses.py). */
private data class LicenseLib(
    val name: String, val version: String, val group: String, val licenseId: String,
    val licenseKeys: List<String>, val author: String?, val url: String?, val noticeKey: String?,
)

private class LicenseData(val app: LicenseLib, val libraries: List<LicenseLib>, val texts: Map<String, String>)

private fun loadLicenses(context: android.content.Context): LicenseData? = runCatching {
    val root = org.json.JSONObject(context.assets.open("licenses.json").bufferedReader().use { it.readText() })
    fun org.json.JSONObject.str(k: String) = if (isNull(k)) null else optString(k).ifEmpty { null }
    val libs = root.getJSONArray("libraries").let { a ->
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val keys = o.optJSONArray("licenseKeys")?.let { k -> (0 until k.length()).map { k.getString(it) } }.orEmpty()
            LicenseLib(o.getString("name"), o.optString("version"), o.optString("group"), o.optString("licenseId"),
                keys, o.str("author"), o.str("url"), o.str("noticeKey"))
        }
    }
    val texts = root.getJSONObject("texts").let { t -> t.keys().asSequence().associateWith { t.getString(it) } }
    val app = root.getJSONObject("app")
    val appLib = LicenseLib(app.getString("name"), moe.n4tsu.agyremote.BuildConfig.VERSION_NAME, "app", app.getString("licenseId"),
        listOf(app.getString("textKey")), null, null, null)
    LicenseData(appLib, libs, texts)
}.getOrNull()

/** Settings > License: the app, then the Android and native libraries; a row pushes its licence (iOS-style). */
@Composable
private fun LicensesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val data by androidx.compose.runtime.produceState<LicenseData?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { loadLicenses(context) }
    }
    var selected by remember { mutableStateOf<LicenseLib?>(null) }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = selected != null) { selected = null }
    // A nested stack: the list is the root, a library's page is pushed over it.
    Column(Modifier.fillMaxWidth()) {
        SheetPages(selected, { it == null }) { lib ->
            if (lib == null) LicenseList(data, query, { query = it }, onBack) { selected = it }
            else LicenseDetail(lib, data?.texts.orEmpty(), onBack = { selected = null })
        }
    }
}

@Composable
private fun LicenseList(data: LicenseData?, query: String, onQuery: (String) -> Unit, onBack: () -> Unit, onOpen: (LicenseLib) -> Unit) {
    val c = LocalAppColors.current
    SheetBar(stringResource(R.string.license), onBack = onBack)
    SearchField(query, stringResource(R.string.licenses_search), onQuery)
    if (data == null) return
    val q = query.trim()
    fun match(l: LicenseLib) = q.isEmpty() || l.name.contains(q, true) || l.licenseId.contains(q, true) || l.version.contains(q, true)
    val sections = listOf(
        "" to listOf(data.app).filter(::match),
        stringResource(R.string.licenses_android_libraries) to data.libraries.filter { it.group == "android" && match(it) },
        stringResource(R.string.licenses_native_libraries) to data.libraries.filter { it.group == "rust" && match(it) },
    ).filter { it.second.isNotEmpty() }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 28.dp)) {
        if (sections.isEmpty()) item {
            Text(stringResource(R.string.licenses_no_results), style = AppType.sans(15f, color = c.onSurfaceVariant),
                modifier = Modifier.fillMaxWidth().padding(top = 40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        sections.forEachIndexed { si, (title, libs) ->
            item(key = "h$si") { if (title.isNotEmpty()) SectionHeader(title) else if (si > 0) Spacer(Modifier.height(18.dp)) }
            // Rows are separate items (the native list is long), drawn as one inset card.
            items(libs.size, key = { "$si/${libs[it].name}/${libs[it].version}" }) { i ->
                val first = i == 0; val last = i == libs.lastIndex
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(
                    topStart = if (first) 24.dp else 0.dp, topEnd = if (first) 24.dp else 0.dp,
                    bottomStart = if (last) 24.dp else 0.dp, bottomEnd = if (last) 24.dp else 0.dp)
                Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(shape).background(SheetColors.card)) {
                    LicenseRow(libs[i]) { onOpen(libs[i]) }
                    if (!last) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp), color = c.outlineVariant, thickness = 0.5.dp)
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
private fun LicenseRow(lib: LicenseLib, onClick: () -> Unit) {
    val c = LocalAppColors.current
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).plainClickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(lib.name, style = AppType.sans(17f, color = c.onSurface), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (lib.version.isNotEmpty()) Text(lib.version, style = AppType.sans(13f, color = c.onSurfaceVariant), maxLines = 1)
        }
        Text(lib.licenseId, style = AppType.sans(15f, color = c.onSurfaceVariant), maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).widthIn(max = 170.dp))
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 4.dp).size(20.dp), tint = c.onSurfaceVariant.copy(alpha = 0.6f))
    }
}

@Composable
private fun LicenseDetail(lib: LicenseLib, texts: Map<String, String>, onBack: () -> Unit) {
    val c = LocalAppColors.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    SheetBar(lib.name, onBack = onBack)
    // The library's own notice first (copyright lines, NOTICE), then each shared licence text once.
    val blocks = buildList {
        lib.noticeKey?.let { k -> texts[k]?.let { add(null to it) } }
        lib.licenseKeys.forEach { k -> texts[k]?.let { add(k to it) } }
    }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 28.dp)) {
        item {
            Group(buildList {
                if (lib.version.isNotEmpty()) add { SheetRow(stringResource(R.string.version), value = lib.version) }
                add { SheetRow(stringResource(R.string.license), value = lib.licenseId) }
                lib.author?.let { a -> add { SheetRow(stringResource(R.string.licenses_author), value = a) } }
                lib.url?.let { u -> add { SheetRow(stringResource(R.string.licenses_source), value = u.removePrefix("https://"), titleColor = c.onSurface, onClick = { runCatching { uriHandler.openUri(u) } }) } }
            }, inset = 20.dp)
        }
        blocks.forEach { (key, text) ->
            item {
                SectionHeader(key ?: stringResource(R.string.licenses_notice))
                Text(text, style = AppType.mono(11.5f, color = c.onSurfaceVariant),
                    modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(SheetColors.card).padding(16.dp))
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
private fun ResetPage(vm: WorkspaceViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val c = LocalAppColors.current
    var asking by remember { mutableStateOf(false) }
    val context = LocalContext.current
    SheetBar(stringResource(R.string.reset), onBack = onBack)
    Column(Modifier.padding(top = 16.dp, bottom = 28.dp).navigationBarsPadding()) {
        Group(listOf { SheetRow(stringResource(R.string.reset_agy_remote), titleColor = c.errorRed, onClick = { asking = true }) })
        SectionFooter(stringResource(R.string.all_paired_computers_cached_chats_and_settings_a))
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false }, containerColor = SheetColors.background,
            title = { Text(stringResource(R.string.reset_agy_remote) + "?", color = c.onSurface, style = AppType.sans(17f, FontWeight.SemiBold)) },
            confirmButton = { TextButton({ asking = false; moe.n4tsu.agyremote.state.Haptics.attention(context); vm.resetApp(); onDone() }) { Text(stringResource(R.string.reset), color = c.errorRed, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.cancel), color = c.onSurface) } },
        )
    }
}

@Composable
private fun AppearancePage(vm: WorkspaceViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val c = LocalAppColors.current
    SheetBar(stringResource(R.string.appearance), onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp).navigationBarsPadding()) {
        SectionHeader(stringResource(R.string.theme))
        Group(ThemeSetting.entries.map { t -> { CheckRow(themeName(t), vm.theme == t) { vm.updateTheme(t) } } }, inset = 20.dp)
        SectionHeader(stringResource(R.string.palette))
        val palettes = moe.n4tsu.agyremote.ui.theme.ThemePaletteOption.entries
        val isPt = com.androidworkspace.ui.i18n.isPtBr()
        Group(palettes.map { pOpt -> { CheckRow(if (isPt) pOpt.labelPt else pOpt.labelEn, vm.themePalette == pOpt.id) { vm.updateThemePalette(pOpt.id) } } }, inset = 20.dp)
        SectionHeader(stringResource(R.string.language))
        val langs = listOf("system" to stringResource(R.string.system), "pt-BR" to "Português (Brasil)", "en" to "English")
        Group(langs.map { (code, label) -> { CheckRow(label, vm.appLanguage == code) { vm.updateAppLanguage(code) } } }, inset = 20.dp)
        SectionHeader(stringResource(R.string.thinking_indicator))
        val labels = mapOf(
            IndicatorStyle.RING to stringResource(R.string.ring), IndicatorStyle.PROMPT to stringResource(R.string.prompt),
            IndicatorStyle.BRAILLE to stringResource(R.string.braille), IndicatorStyle.INFINITY to stringResource(R.string.infinity),
            IndicatorStyle.BRACKETS to stringResource(R.string.brackets),
            IndicatorStyle.MOBIUS to stringResource(R.string.m_bius_strip), IndicatorStyle.DOTS to stringResource(R.string.dots), IndicatorStyle.RANDOM to stringResource(R.string.random),
        )
        Group(IndicatorStyle.entries.map { s ->
            {
                val context = LocalContext.current
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).plainClickable { moe.n4tsu.agyremote.state.Haptics.selection(context); vm.updateIndicator(s) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { ThinkingIndicator(s, 16.dp) }
                    Text(labels[s].orEmpty(), style = AppType.sans(17f, color = c.onSurface), modifier = Modifier.padding(start = 14.dp).weight(1f))
                    if (vm.indicatorStyle == s) Icon(Icons.Filled.Check, null, Modifier.size(17.dp), tint = c.primary)
                }
            }
        })
        SectionFooter(stringResource(R.string.random_picks_a_different_shape_each_time_the_age))

        var editingName by remember { mutableStateOf(false) }
        var nameDraft by remember { mutableStateOf(vm.userDisplayName.orEmpty()) }
        SectionHeader(com.androidworkspace.ui.i18n.t("Account", "Conta"))
        Group(listOf {
            SheetRow(
                com.androidworkspace.ui.i18n.t("Home greeting name", "Nome na tela inicial"),
                value = vm.userDisplayName?.ifBlank { null } ?: com.androidworkspace.ui.i18n.t("Auto", "Automático"),
                chevron = true,
                onClick = {
                    nameDraft = vm.userDisplayName.orEmpty()
                    editingName = true
                }
            )
        }, inset = 20.dp)
        if (editingName) {
            AlertDialog(
                onDismissRequest = { editingName = false },
                containerColor = SheetColors.background,
                title = {
                    Text(
                        com.androidworkspace.ui.i18n.t("Home greeting name", "Nome na tela inicial"),
                        color = c.onSurface,
                        style = AppType.sans(17f, FontWeight.SemiBold),
                    )
                },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        singleLine = true,
                        placeholder = {
                            Text(com.androidworkspace.ui.i18n.t("e.g. João Emanuel", "ex: João Emanuel"))
                        },
                        supportingText = {
                            Text(
                                com.androidworkspace.ui.i18n.t(
                                    "Leave blank to detect automatically from Antigravity or connected plugins.",
                                    "Deixe em branco para detectar automaticamente pelo Antigravity ou plugins conectados."
                                )
                            )
                        },
                    )
                },
                confirmButton = {
                    TextButton({
                        vm.updateUserDisplayName(nameDraft.trim().ifBlank { null })
                        editingName = false
                    }) {
                        Text(com.androidworkspace.ui.i18n.t("Save", "Salvar"), color = c.primary, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton({
                            vm.updateUserDisplayName(null)
                            editingName = false
                        }) {
                            Text(com.androidworkspace.ui.i18n.t("Auto", "Automático"), color = c.onSurfaceVariant)
                        }
                        TextButton({ editingName = false }) {
                            Text(stringResource(R.string.cancel), color = c.onSurface)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun NotificationsPage(vm: WorkspaceViewModel, onBack: () -> Unit) {
    val c = LocalAppColors.current
    val names = listOf("finished" to R.string.finished, "failed" to R.string.failed, "approval" to R.string.needs_approval, "cli_released" to R.string.agy_cli_session_released)
        .filter { vm.firebaseReady || it.first != "cli_released" }
    var kinds by remember { mutableStateOf(names.associate { (k, _) -> k to vm.notifyKind(k) }) }
    SheetBar(stringResource(R.string.notifications), onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 28.dp).navigationBarsPadding()) {
        Group(listOf {
            SheetRow(stringResource(R.string.allow_notifications)) {
                AppToggle(vm.notificationsEnabled, { on -> vm.requestNotifications(on) })
            }
        })
        if (!vm.firebaseReady) SectionFooter(stringResource(R.string.local_alerts))
        Text(stringResource(R.string.how_notifications_work), style = AppType.sans(13f, color = c.primary),
            modifier = Modifier.padding(start = 36.dp, end = 36.dp, top = 8.dp).plainClickable { vm.showNotificationExplainer = true })
        androidx.compose.animation.AnimatedVisibility(vm.notificationsEnabled,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(expandFrom = Alignment.Top),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Top)) {
            Column {
                SectionHeader(stringResource(R.string.notify_me_when))
                Group(names.map { (k, title) ->
                    {
                        SheetRow(stringResource(title)) {
                            AppToggle(kinds.getValue(k), { on -> vm.setNotificationKind(k, on); kinds = kinds + (k to on) })
                        }
                    }
                }, inset = 20.dp)
                SectionFooter(stringResource(R.string.nothing_is_shown_for_the_chat_you_have_open_appr))
            }
        }
    }
}


@Composable
private fun LocalRuntimePage(vm: WorkspaceViewModel, onBack: () -> Unit, onOpenTool: (String) -> Unit) {
    val ready = remember { vm.isLocalRuntimeReady }
    val engine by vm.appSettings.selectedEngine.collectAsState()
    val queuedMode by vm.appSettings.queuedMessagesMode.collectAsState()
    val sandboxMode by vm.appSettings.sandboxMode.collectAsState()
    val showThinking by vm.appSettings.showThinking.collectAsState()
    val customInstr by vm.appSettings.customInstructionsEnabled.collectAsState()

    SheetBar(stringResource(R.string.local_runtime), onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 28.dp).navigationBarsPadding()) {
        Group(listOf(
            { SheetRow(stringResource(R.string.local_setup), Icons.Outlined.Smartphone, value = com.androidworkspace.ui.i18n.t(if (ready) "Ready" else "Setup", if (ready) "Pronto" else "Configurar"), chevron = true, onClick = { onOpenTool("local_setup") }) },
            { SheetRow(stringResource(R.string.tool_engines), Icons.Outlined.Tune, value = engine.displayName, chevron = true, onClick = { onOpenTool("engines") }) },
            { SheetRow(stringResource(R.string.tool_terminal), Icons.Outlined.Terminal, chevron = true, onClick = { onOpenTool("terminal") }) },
            { SheetRow(stringResource(R.string.tool_workspaces), Icons.Outlined.Folder, chevron = true, onClick = { onOpenTool("workspaces") }) },
            { SheetRow(stringResource(R.string.tool_todo), Icons.Outlined.Checklist, chevron = true, onClick = { onOpenTool("todo") }) },
            { SheetRow(stringResource(R.string.tool_diagnostics), Icons.Outlined.BugReport, chevron = true, onClick = { onOpenTool("diagnostics") }) },
        ))
        SectionHeader(stringResource(R.string.chat))
        Group(listOf(
            { SheetRow(com.androidworkspace.ui.i18n.t("Sandbox Mode", "Modo Sandbox")) { AppToggle(sandboxMode, { vm.appSettings.setSandboxMode(it) }) } },
            { SheetRow(com.androidworkspace.ui.i18n.t("Show Thinking", "Mostrar Raciocínio")) { AppToggle(showThinking, { vm.appSettings.setShowThinking(it) }) } },
            { SheetRow(com.androidworkspace.ui.i18n.t("Queue While Generating", "Fila Durante Geração")) { AppToggle(queuedMode == "queue", { vm.appSettings.setQueuedMessagesMode(if (it) "queue" else "send-immediately") }) } },
            { SheetRow(com.androidworkspace.ui.i18n.t("Custom Instructions", "Instruções Personalizadas")) { AppToggle(customInstr, { vm.appSettings.setCustomInstructionsEnabled(it) }) } },
        ), inset = 20.dp)
        SectionHeader(com.androidworkspace.ui.i18n.t("Maintenance", "Manutenção"))
        val ctx = LocalContext.current
        Group(listOf(
            { SheetRow(com.androidworkspace.ui.i18n.t("Battery Optimization", "Otimização de Bateria"), Icons.Outlined.Info, chevron = true, onClick = {
                runCatching {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }) },
            { SheetRow(com.androidworkspace.ui.i18n.t("Advanced Runtime, Storage & Updates", "Runtime, Armazenamento e Atualizações"), Icons.Outlined.Tune, chevron = true, onClick = { onOpenTool("full_local_settings") }) },
            { SheetRow(com.androidworkspace.ui.i18n.t("Session Logs", "Logs da Sessão"), Icons.Outlined.Description, chevron = true, onClick = { onOpenTool("logs") }) },
        ))
    }
}

@Composable
private fun VoicePage(vm: WorkspaceViewModel, onBack: () -> Unit, onOpenVoice: () -> Unit) {
    val autoRead by vm.appSettings.voiceAutoReadAloud.collectAsState()
    val duplex by vm.appSettings.voiceHandsFreeDuplex.collectAsState()
    val narrate by vm.appSettings.voiceNarrateToolSteps.collectAsState()
    val rate by vm.appSettings.voiceTtsSpeechRate.collectAsState()
    SheetBar(stringResource(R.string.voice_audio), onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 28.dp).navigationBarsPadding()) {
        Group(listOf(
            { SheetRow(stringResource(R.string.tool_live_voice), Icons.Outlined.Mic, value = "Gemini Live", chevron = true, onClick = onOpenVoice) },
        ))
        SectionHeader(com.androidworkspace.ui.i18n.t("Streaming TTS", "Leitura por Voz (TTS)"))
        Group(listOf(
            { SheetRow(com.androidworkspace.ui.i18n.t("Auto Read-Aloud", "Ler Respostas Automaticamente")) { AppToggle(autoRead, { vm.appSettings.setVoiceAutoReadAloud(it) }) } },
            { SheetRow(com.androidworkspace.ui.i18n.t("Hands-Free Duplex", "Voz Contínua (Full-Duplex)")) { AppToggle(duplex, { vm.appSettings.setVoiceHandsFreeDuplex(it) }) } },
            { SheetRow(com.androidworkspace.ui.i18n.t("Narrate Tool Steps", "Narrar Etapas das Ferramentas")) { AppToggle(narrate, { vm.appSettings.setVoiceNarrateToolSteps(it) }) } },
            { SheetRow(com.androidworkspace.ui.i18n.t("Speech Rate", "Velocidade da Fala"), value = "%.1fx".format(rate), onClick = {
                val next = when {
                    rate < 1.0f -> 1.0f
                    rate < 1.25f -> 1.25f
                    rate < 1.5f -> 1.5f
                    else -> 0.85f
                }
                vm.appSettings.setVoiceTtsSpeechRate(next)
            }) },
        ), inset = 20.dp)
    }
}

@Composable
private fun EcosystemPages(vm: WorkspaceViewModel, onBack: () -> Unit, onTool: (String) -> Unit, close: () -> Unit) {
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val back = { page = null }
    androidx.activity.compose.BackHandler(enabled = page != null) { back() }
    val settingsVm: com.androidworkspace.ui.settings.SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    SheetPages(page, { it == null }) { target ->
        when (target) {
            "mcp" -> com.androidworkspace.ui.settings.McpServersSheet(settingsVm, { onTool("terminal") }, embedded = true, onDismiss = back)
            "plugins" -> com.androidworkspace.ui.settings.PluginsSheet(settingsVm, { onTool("terminal") }, embedded = true, onDismiss = back)
            "ecosystem_config" -> com.androidworkspace.ui.settings.EcosystemConfigSheet(settingsVm, embedded = true, onDismiss = back)
            "engines" -> {
                SheetBar(stringResource(R.string.tool_engines), onBack = back)
                val terminal: com.androidworkspace.ui.terminal.TerminalViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
                val context = androidx.compose.ui.platform.LocalContext.current
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                fun launch(cmd: com.androidworkspace.ui.terminal.AlpineQuickCommand) {
                    terminal.launchAlpineCommand(cmd)
                    onTool("terminal")
                }
                com.androidworkspace.ui.settings.MultiEngineScreen(
                    settingsViewModel = settingsVm,
                    selectEngine = vm::selectLocalEngine,
                    embeddedInGlassShell = true,
                    onBack = back,
                    onOpenAgyaAuth = {
                        scope.launch {
                            com.androidworkspace.chat.StreamJsonManager.getInstance(context.applicationContext).triggerAuthProbe()
                            onTool("local_auth")
                        }
                    },
                    onOpenAlpineCommand = ::launch,
                    onStartOpenCodeBrowserSignIn = { launch(com.androidworkspace.ui.terminal.AlpineQuickCommand.OPENCODE_AUTH_LOGIN) },
                    onStartCodexBrowserSignIn = { launch(com.androidworkspace.ui.terminal.AlpineQuickCommand.CODEX_LOGIN) },
                    onSwitchToChatWithPill = { msg ->
                        vm.refreshLocalState()
                        vm.toast(msg)
                        close()
                    }
                )
            }
            else -> EcosystemPage(onBack) { page = it }
        }
    }
}

@Composable
private fun EcosystemPage(onBack: () -> Unit, onOpenTool: (String) -> Unit) {
    SheetBar(stringResource(R.string.ecosystem), onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 28.dp).navigationBarsPadding()) {
        Group(listOf(
            { SheetRow(com.androidworkspace.ui.i18n.t("MCP Servers", "Servidores MCP"), Icons.Outlined.Extension, chevron = true, onClick = { onOpenTool("mcp") }) },
            { SheetRow(com.androidworkspace.ui.i18n.t("Marketplace Plugins", "Plugins e Marketplaces"), Icons.Outlined.Memory, chevron = true, onClick = { onOpenTool("plugins") }) },
            { SheetRow(com.androidworkspace.ui.i18n.t("Skills, Rules & Hooks", "Skills, Regras e Hooks"), Icons.Outlined.Description, chevron = true, onClick = { onOpenTool("ecosystem_config") }) },
            { SheetRow(stringResource(R.string.tool_engines), Icons.Outlined.Tune, chevron = true, onClick = { onOpenTool("engines") }) },
        ))
    }
}
