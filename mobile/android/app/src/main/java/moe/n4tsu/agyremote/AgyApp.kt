package moe.n4tsu.agyremote

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.voice.LiveVoiceRuntimeBridge
import com.androidworkspace.widget.TodoWidgetSyncManager
import com.androidworkspace.widget.WidgetSyncManager
import moe.n4tsu.agyremote.push.Notifications

class AgyApp : Application() {
    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                ChatLogger.getInstance(this).logError(
                    "UNCAUGHT_CRASH",
                    "Uncaught exception on thread ${thread.name}: ${throwable.message}",
                    throwable
                )
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
        runCatching { Notifications.createChannels(this) }
        // Avoid widget workers and voice overlays on limited-memory watch builds.
        if (BuildConfig.WATCH) return
        runCatching { WidgetSyncManager.start(this) }
        runCatching { TodoWidgetSyncManager.start(this) }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                LiveVoiceRuntimeBridge.setAppInForeground(true)
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0) {
                    LiveVoiceRuntimeBridge.setAppInForeground(false)
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
