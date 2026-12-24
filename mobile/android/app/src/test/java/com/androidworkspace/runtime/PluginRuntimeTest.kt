package com.androidworkspace.runtime

import android.app.Application
import android.os.Build
import com.androidworkspace.service.AppSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.n4tsu.agyremote.AndroidTestRuntime
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/** Android API behavior and the real pre-fork checks. No network, account or native execution. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 34, 35], application = Application::class, qualifiers = "pt-rBR")
class PluginRuntimeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val plugins get() = MarketplacePluginCatalog.entries.filter { it.requiresAuth }
    private val proot get() = ProotRunner.getProotBinary(app)
    private val loader get() = ProotRunner.getProotLoader(app)

    @Before fun setup() {
        AndroidTestRuntime.resetServices(app)
        AppSettings.getInstance(app).setAppLanguage("pt-BR")
        File(app.filesDir, "home").mkdirs()
        RandomAccessFile(File(app.applicationInfo.nativeLibraryDir, "libagy_engine.so"), "rw").use {
            it.setLength(1_048_576L)
        }
    }

    @Test fun deniedExecutionIsRetryableForEachPluginBeforeAnyInstallOrDownload() = runBlocking {
        val auth = PluginAuthPtyManager(app)
        assertEquals(20, plugins.size)
        proot.writeText("unavailable")
        proot.setExecutable(false, false)
        for (entry in plugins) {
            auth.startConnect(this, entry, isAlreadyInstalled = false) { fail("Unexpected install") }
            val error = withTimeout(3_000L) { auth.phase.first { it is PluginAuthPhase.Error } } as PluginAuthPhase.Error
            assertEquals(entry.id, error.pluginId)
            assertTrue("${entry.id} on API ${Build.VERSION.SDK_INT}: ${error.message}", error.message.contains("Repare o ambiente"))
            assertFalse(error.message.contains("--help"))
            assertTrue(error.canRetry)
            auth.resetToIdle()
            assertTrue(auth.phase.value is PluginAuthPhase.Idle)
        }
    }

    @Test fun authorizedCommandsUseTheNativePRootAndItsLoader() {
        val auth = PluginAuthPtyManager(app)
        proot.writeText("fixture")
        assertTrue(proot.setExecutable(true, true))
        assertThrows(IllegalStateException::class.java) { auth.checkRuntime() }
        loader.writeText("fixture")
        assertEquals(loader.absolutePath, ProotRunner.getProotEngineEnvironment(app)["PROOT_LOADER"])
        for (entry in plugins) {
            val cli = when (entry.authMode) {
                PluginAuthMode.GITHUB_DEVICE_FLOW -> "gh"
                PluginAuthMode.AGY_PLUGIN_OAUTH -> entry.id
                else -> "agy"
            }
            val target = File(app.filesDir, "home/.local/bin/$cli").absolutePath
            val command = ProotRunner.buildProotEngineCommand(app, "", "", target, listOf("auth", "login"))
            auth.checkRuntime(command)
            assertEquals(proot.absolutePath, command.first())
            assertEquals(target, command[command.lastIndex - 2])
            assertThrows(IllegalStateException::class.java) { auth.checkRuntime(listOf(target)) }
        }
    }
}
