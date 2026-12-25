package moe.n4tsu.agyremote.ui

import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.watch.WatchSetup
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import java.io.File
import moe.n4tsu.agyremote.ui.watch.supportsWatchRuntime
import moe.n4tsu.agyremote.ui.watch.watchInset
import moe.n4tsu.agyremote.ui.workspace.cameraFile
import moe.n4tsu.agyremote.ui.workspace.cameraUri
import moe.n4tsu.agyremote.ui.workspace.readPhoto
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import moe.n4tsu.agyremote.BuildConfig
import moe.n4tsu.agyremote.MainActivity
import moe.n4tsu.agyremote.state.Haptics
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], qualifiers = "pt-rBR-w180dp-h212dp-night-xhdpi")
class WatchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun await(condition: () -> Boolean) {
        compose.waitUntil(6000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    private fun capture(name: String) {
        val dir = System.getenv("AGY_SCREENSHOT_DIR")?.let(::File) ?: return
        dir.mkdirs()
        compose.waitForIdle()
        val window = compose.activity.window
        val view = window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var code: Int? = null
        PixelCopy.request(window, bitmap, { code = it }, Handler(Looper.getMainLooper()))
        await { code != null }
        assertEquals(PixelCopy.SUCCESS, code)
        File(dir, "watch-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun tap(label: String) {
        compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
    }

    private fun demo() {
        tap(if (compose.activity.resources.configuration.isScreenRound) "Demo" else "Demonstração")
        await { compose.onAllNodesWithContentDescription("Menu").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun icon(label: String) {
        compose.onNodeWithContentDescription(label).performClick()
        compose.waitForIdle()
    }

    @Test fun cpuAndSafeArea() {
        assertTrue(BuildConfig.WATCH)
        val both = listOf("arm64-v8a", "armeabi-v7a")
        assertFalse(supportsWatchRuntime(false, both))
        assertFalse(supportsWatchRuntime(true, listOf("armeabi-v7a")))
        assertTrue(supportsWatchRuntime(true, both))
        assertEquals(24, watchInset(160, true))
        assertEquals(8, watchInset(180, false))
    }

    @Test fun pairingAndReturn() {
        tap("Parear PC")
        compose.onNodeWithText("Código do PC").assertIsDisplayed()
        compose.onNodeWithText("Conectar").assertIsNotEnabled()
        icon("Voltar")
        compose.onNodeWithText("AGY").assertIsDisplayed()
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun demoAndNavigationOnOreo() {
        capture("inicio")
        demo()
        capture("chat")
        icon("Menu")
        capture("menu")
        tap("Modelo")
        compose.onNodeWithText("Atualizar").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performScrollTo()
        icon("Voltar")
        tap("Histórico")
        await { compose.onAllNodesWithText("Speed up forecast refresh").fetchSemanticsNodes().isNotEmpty() }
        capture("historico")
        compose.onNodeWithText("Speed up forecast refresh").performClick()
        compose.waitForIdle()
        icon("Escrever")
        capture("escrever")
        compose.onNode(hasSetTextAction()).performTextInput("Olá")
        compose.onNodeWithText("Olá").assertIsDisplayed()
        icon("Voltar")
        compose.onNodeWithContentDescription("Menu").assertIsDisplayed()
    }

    @Test @Config(sdk = [27], qualifiers = "pt-rBR-w160dp-h160dp-round-night-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun smallRoundWatch() {
        assertTrue(compose.activity.resources.configuration.isScreenRound)
        capture("redondo")
        demo()
        val buttons = listOf("Menu", "Escrever", "Ditar").map {
            compose.onNodeWithContentDescription(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertTrue(buttons.zipWithNext().all { (a, b) -> a.right <= b.left })
        assertTrue(buttons.all { it.width >= 72f && it.height >= 86f })
        capture("redondo-chat")
        icon("Menu")
        tap("Conexões")
        capture("redondo-conexoes")
        compose.onNodeWithText("Parear PC").performScrollTo().assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Histórico").performScrollTo().assertIsDisplayed()
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun photoDownsamplingOnOreo() {
        val app = compose.activity
        val file = cameraFile(app)
        try {
            val img = Bitmap.createBitmap(2000, 1400, Bitmap.Config.ARGB_8888)
            file.outputStream().use { assertTrue(img.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
            img.recycle()
            val photo = readPhoto(app, cameraUri(app, file))
            assertTrue(photo.isSendable)
            val raw = Base64.decode(photo.json().getString("data"), Base64.DEFAULT)
            val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size)
            assertEquals(1000, decoded.width)
            assertEquals(700, decoded.height)
        } finally { file.delete() }
    }

    @Test fun setupStartsByCheckingLinux() {
        compose.runOnUiThread {
            val vm = ViewModelProvider(compose.activity)[WorkspaceViewModel::class.java]
            compose.activity.setContent { WatchSetup(vm, {}, {}) }
        }
        await { compose.onAllNodesWithText("Instalar Linux").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Instalar Linux").performScrollTo().assertIsDisplayed()
    }

    @Test fun watchCanSendAndStopDemo() {
        demo()
        icon("Escrever")
        compose.onNode(hasSetTextAction()).performTextInput("Bom dia")
        await { compose.onAllNodesWithText("Enviar").fetchSemanticsNodes().isNotEmpty() }
        tap("Enviar")
        await { compose.onAllNodesWithContentDescription("Parar").fetchSemanticsNodes().isNotEmpty() }
        icon("Parar")
        await { compose.onAllNodesWithContentDescription("Ditar").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Menu").assertIsDisplayed()
    }

    @Test fun startsOnOreo() {
        assertEquals(27, android.os.Build.VERSION.SDK_INT)
        assertEquals(27, compose.activity.applicationInfo.minSdkVersion)
        compose.onNodeWithText("AGY").assertIsDisplayed()
        Haptics.light(compose.activity)
        Haptics.success(compose.activity)
    }
}
