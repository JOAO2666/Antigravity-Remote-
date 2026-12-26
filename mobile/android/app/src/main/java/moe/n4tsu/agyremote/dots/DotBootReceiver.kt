package moe.n4tsu.agyremote.dots

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Reschedules continuous 24h Dot background work after the phone restarts. */
class DotBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val repo = DotRepository.getInstance(context)
        val profile = repo.profile.value
        DotBackgroundWorker.schedulePeriodic(
            context = context.applicationContext,
            intervalMinutes = profile.backgroundIntervalMinutes,
            enabled = profile.backgroundEnabled && repo.tasks.value.any { it.enabled },
        )
    }
}
