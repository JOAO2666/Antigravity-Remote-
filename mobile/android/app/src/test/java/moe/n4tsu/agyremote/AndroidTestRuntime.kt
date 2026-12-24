package moe.n4tsu.agyremote

import android.app.Application
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.service.AppSettings
import java.io.File

internal object AndroidTestRuntime {
    // Robolectric reuses a classloader between methods, but recreates Application and its files.
    fun resetServices(app: Application) {
        app.applicationInfo.nativeLibraryDir = File(app.filesDir, "lib").apply { mkdirs() }.absolutePath
        for (type in listOf(AppSettings::class.java, StreamJsonManager::class.java,
                com.androidworkspace.runtime.OpenCodeModelRepository::class.java,
                com.androidworkspace.runtime.AlpineManager::class.java,
                com.androidworkspace.runtime.OpenCodeInstallManager::class.java,
                com.androidworkspace.runtime.CodexInstallManager::class.java,
                com.androidworkspace.service.ChatLogger::class.java,
                com.androidworkspace.runtime.DynamicModelRepository::class.java)) {
            type.declaredFields.single { it.type == type && java.lang.reflect.Modifier.isStatic(it.modifiers) }
                .apply { isAccessible = true }.set(null, null)
        }
    }
}
