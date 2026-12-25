package moe.n4tsu.agyremote

import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import com.androidworkspace.service.AgySessionService
import com.androidworkspace.service.voice.LiveVoiceRuntimeBridge
import com.androidworkspace.ui.chat.MathJaxEngineHost
import com.androidworkspace.widget.WidgetDeepLinkRouter
import moe.n4tsu.agyremote.state.Texts
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.setup.SetupScreen
import moe.n4tsu.agyremote.ui.theme.AppTheme
import moe.n4tsu.agyremote.ui.theme.ThemeSetting
import moe.n4tsu.agyremote.ui.workspace.WorkspaceScreen

class MainActivity : ComponentActivity() {
    private val vm: WorkspaceViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.confirmNotifications(it) }

    override fun attachBaseContext(base: Context) {
        // Keep the original phone layout on tiny displays. Set Android's logical
        // density once so dialogs, touch coordinates and the IME use the same scale.
        val cfg = base.resources.configuration
        val adjusted = phoneLayoutConfiguration(cfg)
        super.attachBaseContext(if (adjusted == null) base else base.createConfigurationContext(adjusted))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm.localizeStatusWords(this)
        handleIncomingIntent(intent)
        if (vm.devices.any { it.isLocal }) {
            runCatching { AgySessionService.startService(this) }
        }
        moe.n4tsu.agyremote.ui.chat.ChatLinks.onLink = vm::handleChatLink
        setContent {
            val dark = when (vm.theme) { ThemeSetting.SYSTEM -> isSystemInDarkTheme(); ThemeSetting.DARK -> true; ThemeSetting.LIGHT -> false }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            LaunchedEffect(vm.currentChatId) {
                moe.n4tsu.agyremote.push.PushState.visibleSessionId = vm.currentChatId
                vm.currentChatId?.let { moe.n4tsu.agyremote.push.Notifications.cancel(this@MainActivity, it) }
            }
            LaunchedEffect(vm.notificationPermissionRequest) {
                if (vm.notificationPermissionRequest) {
                    if (android.os.Build.VERSION.SDK_INT >= 33) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) else vm.confirmNotifications(true)
                }
            }
            AppTheme(
                setting = vm.theme,
                paletteId = vm.themePalette,
                languageCode = vm.appLanguage,
            ) {
                MathJaxEngineHost()
                Crossfade(vm.showsSetup, label = "root") { setup ->
                    if (setup) SetupScreen(vm) else WorkspaceScreen(vm)
                }
                moe.n4tsu.agyremote.ui.sheets.SecurityDialogs(vm)
                if (vm.showsSetup && vm.showRelayAlert) {
                    val c = this@MainActivity
                    AlertDialog(
                        onDismissRequest = { vm.answerRelayConsent(false) },
                        title = { Text(Texts.relayTitle(c)) },
                        text = { Text(Texts.relayMessage(c)) },
                        confirmButton = { TextButton({ vm.answerRelayConsent(true) }) { Text(Texts.relayAllow(c)) } },
                        dismissButton = { TextButton({ vm.answerRelayConsent(false) }) { Text(Texts.relayNotNow(c)) } },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        moe.n4tsu.agyremote.push.PushState.foreground = true
        vm.onForeground()
    }

    override fun onStop() {
        super.onStop()
        moe.n4tsu.agyremote.push.PushState.foreground = false
        vm.onBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(LiveVoiceRuntimeBridge.EXTRA_EXPAND_LIVE_VOICE, false)) {
            intent.removeExtra(LiveVoiceRuntimeBridge.EXTRA_EXPAND_LIVE_VOICE)
            LiveVoiceRuntimeBridge.requestExpand(this)
        }
        WidgetDeepLinkRouter.enqueueFromIntent(intent)
        intent.getStringExtra("sessionId")?.takeIf { it.isNotEmpty() }?.let {
            vm.handleLink(android.net.Uri.parse("agy-rem://session/$it"))
            return
        }
        val data = intent.data ?: return
        if (data.scheme == "agy-rem") {
            vm.handleLink(data)
        }
    }
}

internal fun phoneLayoutConfiguration(cfg: Configuration): Configuration? {
    val width = cfg.screenWidthDp
    val height = cfg.screenHeightDp
    if (width <= 0 || height <= 0 || cfg.densityDpi <= 0) return null
    if (width >= 320 && (height >= 460 || width > 480)) return null
    val scale = minOf(width / 360f, height / 460f)
    val density = (cfg.densityDpi * scale).toInt().coerceAtLeast(1)
    val ratio = cfg.densityDpi.toFloat() / density
    return Configuration().apply {
        densityDpi = density
        screenWidthDp = (width * ratio).toInt()
        screenHeightDp = (height * ratio).toInt()
        smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
    }
}
