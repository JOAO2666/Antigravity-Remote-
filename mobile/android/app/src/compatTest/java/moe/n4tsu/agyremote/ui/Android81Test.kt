package moe.n4tsu.agyremote.ui

import android.content.res.Configuration
import com.androidworkspace.runtime.AlpineManager
import moe.n4tsu.agyremote.phoneLayoutConfiguration
import androidx.lifecycle.ViewModelProvider
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import java.io.File
import moe.n4tsu.agyremote.ui.workspace.cameraFile
import moe.n4tsu.agyremote.ui.workspace.cameraUri
import moe.n4tsu.agyremote.ui.workspace.readPhoto
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Android81Test {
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
        File(dir, "original-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }


    @Test fun originalSetupOnOreo() {
        assertEquals(27, android.os.Build.VERSION.SDK_INT)
        assertEquals(27, compose.activity.applicationInfo.minSdkVersion)
        compose.mainClock.advanceTimeBy(1200)
        capture("inicio")
        assertTrue(compose.activity.resources.configuration.screenWidthDp >= 360)
        compose.onNodeWithText("Começar").assertIsDisplayed()
        compose.onNodeWithText("Executar localmente neste celular").assertIsDisplayed()
        Haptics.light(compose.activity)
        Haptics.success(compose.activity)
    }

    @Test fun originalChatOnOreo() {
        val vm = ViewModelProvider(compose.activity)[WorkspaceViewModel::class.java]
        compose.runOnUiThread {
            vm.enableLocalMode()
            vm.completeOnboarding()
        }
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(6, java.util.concurrent.TimeUnit.SECONDS)
        compose.mainClock.advanceTimeBy(1200)
        capture("chat")
        compose.onNodeWithText("Perguntar ao AGY").assertIsDisplayed()
        compose.onNodeWithContentDescription("Menu").assertIsDisplayed()
        compose.onNodeWithContentDescription("Adicionar").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Adicionar ao AGY").assertIsDisplayed()
        compose.onNodeWithContentDescription("Terminal Linux").performScrollTo().assertIsDisplayed()
    }

    @Test fun originalPairingActionsAreReachable() {
        compose.onNodeWithText("Começar").performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Avançar").performClick()
        compose.mainClock.advanceTimeBy(1000)
        capture("parear")
        compose.onNodeWithText("Escanear código QR").assertIsDisplayed()
        compose.onNodeWithText("Ou inserir um código de pareamento").assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(900)
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test @Config(sdk = [27], qualifiers = "pt-rBR-w200dp-h200dp-night-xxhdpi")
    fun squareScreenHasTheSameLocalSetup() {
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("agy, de qualquer lugar.").assertIsDisplayed()
        compose.onNodeWithText("Executar localmente neste celular").assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(1200)
        val vm = ViewModelProvider(compose.activity)[WorkspaceViewModel::class.java]
        compose.runOnIdle {
            assertTrue(vm.isLocalSelected)
            assertFalse(vm.showsSetup)
        }
        compose.onNodeWithText("Configurar Ambiente Local").assertIsDisplayed()
    }

    @Test fun samePhoneDensityAndTinyDisplay() {
        fun display(w: Int, h: Int) = Configuration().apply {
            screenWidthDp = w
            screenHeightDp = h
            densityDpi = 320
        }
        assertNull(phoneLayoutConfiguration(display(360, 800)))
        assertNull(phoneLayoutConfiguration(display(412, 900)))
        assertNull(phoneLayoutConfiguration(display(0, 0)))
        assertNull(phoneLayoutConfiguration(display(800, 360)))
        assertNotNull(phoneLayoutConfiguration(display(360, 360)))
        val square = requireNotNull(phoneLayoutConfiguration(display(180, 180)))
        assertTrue(square.screenWidthDp >= 360)
        assertEquals(square.screenWidthDp, square.screenHeightDp)
        val abis = listOf("arm64-v8a", "armeabi-v7a")
        assertFalse(AlpineManager.canRunLocalCli(false, abis))
        assertFalse(AlpineManager.canRunLocalCli(true, listOf("armeabi-v7a")))
        assertTrue(AlpineManager.canRunLocalCli(true, abis))
    }

    @Test fun photoDownsamplingOnOreo() {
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
}
