package moe.n4tsu.agyremote.dots

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.androidworkspace.service.AppSettings
import com.androidworkspace.ui.i18n.AppLocalization
import moe.n4tsu.agyremote.push.Notifications
import java.util.concurrent.TimeUnit

/**
 * Runs scheduled and continuous 24h Dot objectives in the background via WorkManager,
 * even when the app UI is closed. Logs results into the infinite Dot chat, activity list,
 * persistent MEMORY, and posts an Android notification.
 */
class DotBackgroundWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = DotRepository.getInstance(applicationContext)
        val profile = repo.profile.value
        val forceTaskId = inputData.getString(KEY_TASK_ID)?.trim()?.ifBlank { null }
        val now = System.currentTimeMillis()

        val targets = if (forceTaskId != null) {
            repo.tasks.value.filter { it.id == forceTaskId }
        } else {
            if (!profile.backgroundEnabled) return Result.success()
            repo.dueTasks(now)
        }
        if (targets.isEmpty()) return Result.success()

        val appSettings = AppSettings.getInstance(applicationContext)
        val isPt = AppLocalization.isPortuguese(applicationContext)
        val dotName = repo.effectiveName(appSettings.userDisplayName.value)
        var shouldRetry = false

        for (task in targets) {
            repo.updateTask(task.id) { it.copy(status = DotTaskStatus.RUNNING) }
            val prompt = repo.buildPromptWithContext(
                userPrompt = task.objective,
                accountDisplayName = appSettings.userDisplayName.value,
                isPortuguese = isPt,
                isBackgroundTask = true,
            )

            val runResult = DotEngineRunner.runTurn(
                context = applicationContext,
                prompt = prompt,
                isBackground = true,
            )

            if (!runResult.ok && runResult.error == "BUSY") {
                repo.updateTask(task.id) {
                    it.copy(
                        status = DotTaskStatus.SCHEDULED,
                        nextRunAtMs = System.currentTimeMillis() + 5 * 60_000L,
                    )
                }
                shouldRetry = true
                continue
            }

            val finishedAt = System.currentTimeMillis()
            if (runResult.ok && runResult.text.isNotBlank()) {
                val summary = runResult.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(180)
                    ?: runResult.text.take(180)
                repo.appendMessage(
                    DotMessage(
                        fromUser = false,
                        text = runResult.text,
                        thinking = runResult.thinking,
                        timestampMs = finishedAt,
                        source = if (task.scheduleKind == DotScheduleKind.ONCE) "scheduled" else "background",
                        status = "done",
                        seconds = runResult.seconds,
                        taskId = task.id,
                        tokens = runResult.tokens,
                    ),
                )
                repo.recordActivity(
                    title = task.title,
                    summary = summary,
                    kind = DotActivityKind.TASK,
                    taskId = task.id,
                    timestampMs = finishedAt,
                )
                repo.appendMemoryNote("${task.title}: ${summary.take(120)}", nowMs = finishedAt)
                repo.markTaskFinished(task.id, summary, success = true, nowMs = finishedAt)
                Notifications.postDotUpdate(
                    context = applicationContext,
                    tag = task.id,
                    title = "$dotName · ${task.title}",
                    body = summary,
                )
            } else {
                val errText = runResult.error ?: if (isPt) "Falha ao executar tarefa." else "Failed to run task."
                repo.recordActivity(
                    title = task.title,
                    summary = errText,
                    kind = DotActivityKind.SYSTEM,
                    taskId = task.id,
                    timestampMs = finishedAt,
                )
                repo.markTaskFinished(task.id, errText, success = false, nowMs = finishedAt)
                Notifications.postDotUpdate(
                    context = applicationContext,
                    tag = task.id,
                    title = "$dotName · ${task.title}",
                    body = errText,
                    highPriority = false,
                )
            }
        }

        return if (shouldRetry) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK = "agy_dots_periodic_24h"
        const val UNIQUE_NOW_WORK = "agy_dots_run_now"
        private const val KEY_TASK_ID = "task_id"

        fun schedulePeriodic(context: Context, intervalMinutes: Long, enabled: Boolean) {
            val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                return
            }
            val safeInterval = intervalMinutes.coerceIn(15L, 1440L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<DotBackgroundWorker>(safeInterval, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }

        fun enqueueRunNow(context: Context, taskId: String? = null) {
            val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
            val data = if (!taskId.isNullOrBlank()) workDataOf(KEY_TASK_ID to taskId) else workDataOf()
            val req = OneTimeWorkRequestBuilder<DotBackgroundWorker>()
                .setInputData(data)
                .build()
            wm.enqueueUniqueWork(
                if (taskId.isNullOrBlank()) UNIQUE_NOW_WORK else "${UNIQUE_NOW_WORK}_$taskId",
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
