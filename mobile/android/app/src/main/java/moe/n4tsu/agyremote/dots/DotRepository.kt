package moe.n4tsu.agyremote.dots

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.n4tsu.agyremote.ui.chat.HomePrompts
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

/**
 * Thread-safe, atomic local store for the continuous personal Dot agent:
 * independent profile (name/avatar/voice), infinite message history (JSONL),
 * scheduled 24h tasks, activity timeline, approval history, IDENTITY, SOUL, and MEMORY.
 */
class DotRepository(private val storageDir: File) {

    private val lock = Any()
    private val profileFile = File(storageDir, "profile.json")
    private val tasksFile = File(storageDir, "tasks.json")
    private val activitiesFile = File(storageDir, "activities.json")
    private val approvalsFile = File(storageDir, "approvals.json")
    private val messagesFile = File(storageDir, "messages.jsonl")
    private val avatarFile = File(storageDir, "dot_avatar.img")

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<DotProfile> = _profile.asStateFlow()

    private val _tasks = MutableStateFlow(loadTasks())
    val tasks: StateFlow<List<DotTask>> = _tasks.asStateFlow()

    private val _activities = MutableStateFlow(loadActivities())
    val activities: StateFlow<List<DotActivityItem>> = _activities.asStateFlow()

    private val _approvals = MutableStateFlow(loadApprovals())
    val approvals: StateFlow<List<DotApprovalEntry>> = _approvals.asStateFlow()

    private val allMessages = ArrayList<DotMessage>()
    private val _visibleMessages = MutableStateFlow<List<DotMessage>>(emptyList())
    val visibleMessages: StateFlow<List<DotMessage>> = _visibleMessages.asStateFlow()

    private val _hasOlderMessages = MutableStateFlow(false)
    val hasOlderMessages: StateFlow<Boolean> = _hasOlderMessages.asStateFlow()

    private val _totalMessageCount = MutableStateFlow(0)
    val totalMessageCount: StateFlow<Int> = _totalMessageCount.asStateFlow()

    private var visibleWindow = INITIAL_PAGE_SIZE

    init {
        storageDir.mkdirs()
        synchronized(lock) {
            allMessages.addAll(loadMessagesLocked())
            publishMessagesLocked()
        }
    }

    fun effectiveName(accountDisplayName: String?): String {
        val custom = _profile.value.customName?.trim()?.ifBlank { null }
        if (custom != null) return custom
        return HomePrompts.formatShortDisplayName(accountDisplayName) ?: "AGY Dot"
    }

    fun effectiveAvatarPath(accountAvatarPath: String?): String? {
        val custom = _profile.value.customAvatarPath?.trim()?.ifBlank { null }
            ?.takeIf { File(it).isFile }
        if (custom != null) return custom
        return accountAvatarPath?.trim()?.ifBlank { null }?.takeIf { File(it).isFile }
    }

    fun effectiveIdentityText(accountDisplayName: String?, isPortuguese: Boolean = true): String {
        val stored = _profile.value.identityText.trim()
        if (stored.isNotEmpty()) return stored
        return DotProfile.defaultIdentityMarkdown(effectiveName(accountDisplayName), isPortuguese)
    }

    fun updateProfile(transform: (DotProfile) -> DotProfile): DotProfile = synchronized(lock) {
        val updated = transform(_profile.value)
        _profile.value = updated
        writeAtomic(profileFile, updated.toJson().toString(2))
        updated
    }

    /** Sets an independent Dot name without touching the main Google/Antigravity account. */
    fun setCustomName(name: String?, nowMs: Long = System.currentTimeMillis()) = updateProfile { current ->
        val clean = name?.trim()?.ifBlank { null }
        val updatedIdentity = if (clean != null && current.identityText.isNotBlank()) {
            current.identityText.replace(
                Regex("""(?m)^-\s*\*\*(Name|Nome):\*\*\s*.+$"""),
                "- **$1:** $clean",
            )
        } else current.identityText
        current.copy(
            customName = clean,
            defaultSeeded = true,
            identityText = updatedIdentity,
            identityUpdatedAt = if (updatedIdentity != current.identityText) nowMs else current.identityUpdatedAt,
        )
    }

    /** Seeds the default Dot identity (Ultron name & avatar) once without altering the main Google/Antigravity account. */
    fun seedDefaultIdentityIfUnset(
        defaultName: String = DotProfile.DEFAULT_DOT_NAME,
        defaultAvatarBytes: ByteArray? = null,
    ): Boolean = synchronized(lock) {
        val current = _profile.value
        val hasCustomName = !current.customName.isNullOrBlank()
        val hasValidAvatar = !current.customAvatarPath.isNullOrBlank() && File(current.customAvatarPath).isFile
        if (current.defaultSeeded && (hasCustomName || hasValidAvatar)) return false
        if (current.defaultSeeded && !hasCustomName && !hasValidAvatar) return false

        val savedAvatarPath = if (!hasValidAvatar && defaultAvatarBytes != null && defaultAvatarBytes.isNotEmpty() && defaultAvatarBytes.size <= MAX_AVATAR_BYTES) {
            storageDir.mkdirs()
            val target = File(storageDir, "dot_default_ultron.jpg")
            runCatching {
                target.writeBytes(defaultAvatarBytes)
                target.absolutePath
            }.getOrNull()
        } else current.customAvatarPath

        val nextName = if (!hasCustomName) defaultName else current.customName
        val updated = current.copy(
            customName = nextName,
            customAvatarPath = savedAvatarPath,
            defaultSeeded = true,
        )
        _profile.value = updated
        writeAtomic(profileFile, updated.toJson().toString(2))
        true
    }

    /** Saves a custom avatar exclusively for the Dot without touching the main account photo. */
    fun saveCustomAvatarBytes(bytes: ByteArray): String? = synchronized(lock) {
        if (bytes.isEmpty() || bytes.size > MAX_AVATAR_BYTES) return null
        storageDir.mkdirs()
        val tmp = File(storageDir, "dot_avatar.img.tmp")
        runCatching {
            tmp.writeBytes(bytes)
            if (avatarFile.exists()) avatarFile.delete()
            if (!tmp.renameTo(avatarFile)) {
                tmp.copyTo(avatarFile, overwrite = true)
                tmp.delete()
            }
            val updated = _profile.value.copy(
                customAvatarPath = avatarFile.absolutePath,
                defaultSeeded = true,
            )
            _profile.value = updated
            writeAtomic(profileFile, updated.toJson().toString(2))
            avatarFile.absolutePath
        }.getOrElse {
            runCatching { tmp.delete() }
            null
        }
    }

    fun clearCustomAvatar() = synchronized(lock) {
        runCatching { avatarFile.delete() }
        val updated = _profile.value.copy(customAvatarPath = null, defaultSeeded = true)
        _profile.value = updated
        writeAtomic(profileFile, updated.toJson().toString(2))
    }

    fun resetIdentityToAccount() = synchronized(lock) {
        runCatching { avatarFile.delete() }
        val updated = _profile.value.copy(
            customName = null,
            customAvatarPath = null,
            defaultSeeded = true,
            identityText = "",
        )
        _profile.value = updated
        writeAtomic(profileFile, updated.toJson().toString(2))
    }

    fun setVoice(voiceId: String, ttsVoiceName: String? = null) = updateProfile {
        it.copy(
            voiceId = DotVoicePreset.fromId(voiceId).id,
            ttsVoiceName = ttsVoiceName?.trim()?.ifBlank { null },
        )
    }

    fun setEmailConfig(email: String?, notificationsEnabled: Boolean) = updateProfile {
        it.copy(
            emailAddress = email?.trim()?.ifBlank { null },
            emailNotificationsEnabled = notificationsEnabled,
        )
    }

    fun setBackgroundConfig(enabled: Boolean, intervalMinutes: Long, autoApproveLowRisk: Boolean? = null) = updateProfile {
        it.copy(
            backgroundEnabled = enabled,
            backgroundIntervalMinutes = intervalMinutes.coerceIn(15L, 1440L),
            autoApproveLowRisk = autoApproveLowRisk ?: it.autoApproveLowRisk,
        )
    }

    fun setSoul(text: String, nowMs: Long = System.currentTimeMillis()) = updateProfile {
        it.copy(soulText = text.trim(), soulUpdatedAt = nowMs)
    }

    fun setMemory(text: String, nowMs: Long = System.currentTimeMillis()) = updateProfile {
        it.copy(memoryText = text.trim(), memoryUpdatedAt = nowMs)
    }

    fun setIdentity(text: String, nowMs: Long = System.currentTimeMillis()) = updateProfile { current ->
        val trimmed = text.trim()
        val parsedName = Regex("""(?m)^-\s*\*\*(?:Name|Nome):\*\*\s*(.+)$""")
            .find(trimmed)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.length in 1..60 }
        current.copy(
            identityText = trimmed,
            identityUpdatedAt = nowMs,
            customName = parsedName ?: current.customName,
        )
    }

    fun appendMemoryNote(
        note: String,
        bucket: DotMemoryCurator.MemoryBucket = DotMemoryCurator.MemoryBucket.OPEN_RECENT,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val clean = note.trim().take(320)
        if (clean.isEmpty() || DotMemoryCurator.containsSensitiveSecret(clean)) return
        updateProfile { current ->
            val next = DotMemoryCurator.insertBulletIntoMarkdown(current.memoryText, bucket, clean)
            current.copy(memoryText = next, memoryUpdatedAt = nowMs)
        }
    }

    fun setRemoteDesktopUrl(deviceId: String, url: String?) = updateProfile { current ->
        val next = current.remoteDesktopUrls.toMutableMap()
        val clean = url?.trim()?.ifBlank { null }
        if (clean == null) next.remove(deviceId) else next[deviceId] = clean
        current.copy(remoteDesktopUrls = next)
    }

    // MARK: - Infinite Messages

    fun appendMessage(message: DotMessage) = synchronized(lock) {
        allMessages.add(message)
        visibleWindow = maxOf(visibleWindow + 1, INITIAL_PAGE_SIZE)
        appendMessageLineLocked(message)
        publishMessagesLocked()
    }

    fun upsertMessage(message: DotMessage) = synchronized(lock) {
        val idx = allMessages.indexOfLast { it.id == message.id }
        if (idx >= 0) {
            allMessages[idx] = message
            rewriteAllMessagesLocked()
        } else {
            allMessages.add(message)
            visibleWindow = maxOf(visibleWindow + 1, INITIAL_PAGE_SIZE)
            appendMessageLineLocked(message)
        }
        publishMessagesLocked()
    }

    fun loadOlderMessages(pageSize: Int = PAGE_SIZE): Int = synchronized(lock) {
        val before = visibleWindow
        val total = allMessages.size
        visibleWindow = (visibleWindow + pageSize).coerceAtMost(total)
        publishMessagesLocked()
        (visibleWindow - before).coerceAtLeast(0)
    }

    fun allMessagesSnapshot(): List<DotMessage> = synchronized(lock) { allMessages.toList() }

    fun clearMessages() = synchronized(lock) {
        allMessages.clear()
        visibleWindow = INITIAL_PAGE_SIZE
        runCatching { messagesFile.delete() }
        publishMessagesLocked()
    }

    /** Builds a continuous Dot prompt injecting IDENTITY, SOUL, MEMORY, curation rules, and recent thread tail. */
    fun buildPromptWithContext(
        userPrompt: String,
        accountDisplayName: String?,
        isPortuguese: Boolean,
        isBackgroundTask: Boolean = false,
        maxHistoryMessages: Int = 10,
    ): String {
        val p = _profile.value
        val dotName = effectiveName(accountDisplayName)
        val identityDoc = effectiveIdentityText(accountDisplayName, isPortuguese)
        val recent = synchronized(lock) {
            allMessages
                .filter { it.status == "done" && it.text.isNotBlank() }
                .takeLast(maxHistoryMessages)
        }
        return buildString {
            if (isPortuguese) {
                append("[Contexto do Dot pessoal \"$dotName\"]\n")
                if (identityDoc.isNotBlank()) append(identityDoc.trim()).append("\n\n")
                if (p.soulText.isNotBlank()) append(p.soulText.trim()).append("\n\n")
                if (p.memoryText.isNotBlank()) append(p.memoryText.trim()).append("\n\n")
                append(
                    "Instrução de memória contínua: quando o usuário revelar um fato duradouro, preferência, projeto ou pedir para lembrar/esquecer algo, anexe discretamente no fim da sua resposta " +
                        "`<dot_memory section=\"Quem você é|O assistente|Projetos e preferências|Em aberto e recente\">- fato conciso</dot_memory>` " +
                        "ou `<dot_forget>trecho</dot_forget>`. Nunca inclua senhas ou tokens.\n\n",
                )
                if (recent.isNotEmpty()) {
                    append("Resumo recente da conversa contínua:\n")
                    recent.forEach { m ->
                        val who = if (m.fromUser) "Usuário" else dotName
                        append("- ").append(who).append(": ").append(m.text.trim().replace('\n', ' ').take(280)).append('\n')
                    }
                    append('\n')
                }
                if (isBackgroundTask) {
                    append("Tarefa em segundo plano (responda com resumo direto do progresso ou resultado):\n")
                } else {
                    append("Mensagem atual do usuário:\n")
                }
            } else {
                append("[Personal Dot context \"$dotName\"]\n")
                if (identityDoc.isNotBlank()) append(identityDoc.trim()).append("\n\n")
                if (p.soulText.isNotBlank()) append(p.soulText.trim()).append("\n\n")
                if (p.memoryText.isNotBlank()) append(p.memoryText.trim()).append("\n\n")
                append(
                    "Continuous memory rule: when the user shares a lasting fact, preference, or project, or asks you to remember/forget something, append at the very end of your reply " +
                        "`<dot_memory section=\"Quem você é|O assistente|Projetos e preferências|Em aberto e recente\">- concise fact</dot_memory>` " +
                        "or `<dot_forget>substring</dot_forget>`. Never store secrets or tokens.\n\n",
                )
                if (recent.isNotEmpty()) {
                    append("Recent continuous chat summary:\n")
                    recent.forEach { m ->
                        val who = if (m.fromUser) "User" else dotName
                        append("- ").append(who).append(": ").append(m.text.trim().replace('\n', ' ').take(280)).append('\n')
                    }
                    append('\n')
                }
                if (isBackgroundTask) {
                    append("Background task (reply with a concise summary of progress or result):\n")
                } else {
                    append("Current user message:\n")
                }
            }
            append(userPrompt.trim())
        }
    }

    // MARK: - Scheduled / 24h Background Tasks

    fun addTask(
        title: String,
        objective: String,
        scheduleKind: DotScheduleKind,
        intervalMinutes: Long = 60L,
        dailyHour: Int = 9,
        dailyMinute: Int = 0,
        runImmediately: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): DotTask = synchronized(lock) {
        val next = if (runImmediately) {
            nowMs
        } else {
            computeInitialRunAt(scheduleKind, intervalMinutes, dailyHour, dailyMinute, nowMs)
        }
        val task = DotTask(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            objective = objective.trim().ifBlank { title.trim() },
            scheduleKind = scheduleKind,
            intervalMinutes = intervalMinutes.coerceIn(15L, 1440L),
            dailyHour = dailyHour.coerceIn(0, 23),
            dailyMinute = dailyMinute.coerceIn(0, 59),
            nextRunAtMs = next,
            enabled = true,
            status = DotTaskStatus.SCHEDULED,
            createdAtMs = nowMs,
        )
        val updated = listOf(task) + _tasks.value
        _tasks.value = updated
        persistTasksLocked(updated)
        task
    }

    fun updateTask(taskId: String, transform: (DotTask) -> DotTask) = synchronized(lock) {
        val updated = _tasks.value.map { if (it.id == taskId) transform(it) else it }
        _tasks.value = updated
        persistTasksLocked(updated)
    }

    fun deleteTask(taskId: String) = synchronized(lock) {
        val updated = _tasks.value.filterNot { it.id == taskId }
        _tasks.value = updated
        persistTasksLocked(updated)
    }

    fun dueTasks(nowMs: Long = System.currentTimeMillis()): List<DotTask> = synchronized(lock) {
        _tasks.value.filter {
            it.enabled &&
                it.status != DotTaskStatus.RUNNING &&
                it.status != DotTaskStatus.COMPLETED &&
                it.nextRunAtMs <= nowMs
        }
    }

    fun markTaskFinished(taskId: String, summary: String, success: Boolean, nowMs: Long = System.currentTimeMillis()) =
        updateTask(taskId) { task ->
            val cleanSummary = summary.trim().take(220)
            when (task.scheduleKind) {
                DotScheduleKind.ONCE -> task.copy(
                    lastRunAtMs = nowMs,
                    lastSummary = cleanSummary,
                    enabled = false,
                    status = if (success) DotTaskStatus.COMPLETED else DotTaskStatus.FAILED,
                )
                DotScheduleKind.INTERVAL, DotScheduleKind.DAILY -> task.copy(
                    lastRunAtMs = nowMs,
                    lastSummary = cleanSummary,
                    nextRunAtMs = computeNextRunAt(task, nowMs),
                    status = if (success) DotTaskStatus.SCHEDULED else DotTaskStatus.FAILED,
                )
            }
        }

    // MARK: - Activity Timeline

    fun recordActivity(
        title: String,
        summary: String,
        kind: DotActivityKind,
        taskId: String? = null,
        timestampMs: Long = System.currentTimeMillis(),
    ) = synchronized(lock) {
        val item = DotActivityItem(
            title = title.trim().take(120),
            summary = summary.trim().take(240),
            timestampMs = timestampMs,
            kind = kind,
            taskId = taskId,
        )
        val updated = (listOf(item) + _activities.value).take(MAX_ACTIVITIES)
        _activities.value = updated
        persistActivitiesLocked(updated)
    }

    fun clearActivities() = synchronized(lock) {
        _activities.value = emptyList()
        persistActivitiesLocked(emptyList())
    }

    // MARK: - Approval History

    fun recordApproval(entry: DotApprovalEntry) = synchronized(lock) {
        val existingIdx = if (!entry.pendingApprovalId.isNullOrBlank()) {
            _approvals.value.indexOfFirst { it.pendingApprovalId == entry.pendingApprovalId }
        } else -1
        val updated = if (existingIdx >= 0) {
            _approvals.value.toMutableList().apply { set(existingIdx, entry) }
        } else {
            (listOf(entry) + _approvals.value).take(MAX_APPROVALS)
        }
        _approvals.value = updated
        persistApprovalsLocked(updated)
    }

    fun updateApprovalStatus(id: String, status: DotApprovalStatus) = synchronized(lock) {
        val updated = _approvals.value.map {
            if (it.id == id || (!it.pendingApprovalId.isNullOrBlank() && it.pendingApprovalId == id)) {
                it.copy(status = status, timestampMs = System.currentTimeMillis())
            } else it
        }
        _approvals.value = updated
        persistApprovalsLocked(updated)
    }

    fun clearApprovals() = synchronized(lock) {
        _approvals.value = emptyList()
        persistApprovalsLocked(emptyList())
    }

    // MARK: - Internal IO

    private fun publishMessagesLocked() {
        val total = allMessages.size
        val start = (total - visibleWindow).coerceAtLeast(0)
        _visibleMessages.value = allMessages.subList(start, total).toList()
        _hasOlderMessages.value = start > 0
        _totalMessageCount.value = total
    }

    private fun appendMessageLineLocked(message: DotMessage) {
        runCatching {
            storageDir.mkdirs()
            messagesFile.appendText(message.toJson().toString() + "\n", Charsets.UTF_8)
        }
    }

    private fun rewriteAllMessagesLocked() {
        val text = buildString {
            allMessages.forEach { append(it.toJson().toString()).append('\n') }
        }
        writeAtomic(messagesFile, text)
    }

    private fun loadProfile(): DotProfile = runCatching {
        if (!profileFile.isFile) return@runCatching DotProfile()
        DotProfile.fromJson(JSONObject(profileFile.readText(Charsets.UTF_8)))
    }.getOrDefault(DotProfile())

    private fun loadTasks(): List<DotTask> = runCatching {
        if (!tasksFile.isFile) return@runCatching emptyList()
        JSONArray(tasksFile.readText(Charsets.UTF_8)).toJsonObjectList().mapNotNull(DotTask::fromJson)
    }.getOrDefault(emptyList())

    private fun loadActivities(): List<DotActivityItem> = runCatching {
        if (!activitiesFile.isFile) return@runCatching emptyList()
        JSONArray(activitiesFile.readText(Charsets.UTF_8)).toJsonObjectList().mapNotNull(DotActivityItem::fromJson)
    }.getOrDefault(emptyList())

    private fun loadApprovals(): List<DotApprovalEntry> = runCatching {
        if (!approvalsFile.isFile) return@runCatching emptyList()
        JSONArray(approvalsFile.readText(Charsets.UTF_8)).toJsonObjectList().mapNotNull(DotApprovalEntry::fromJson)
    }.getOrDefault(emptyList())

    private fun loadMessagesLocked(): List<DotMessage> = runCatching {
        if (!messagesFile.isFile) return@runCatching emptyList()
        messagesFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) null else runCatching { DotMessage.fromJson(JSONObject(trimmed)) }.getOrNull()
            }.toList()
        }
    }.getOrDefault(emptyList())

    private fun persistTasksLocked(list: List<DotTask>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        writeAtomic(tasksFile, arr.toString())
    }

    private fun persistActivitiesLocked(list: List<DotActivityItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        writeAtomic(activitiesFile, arr.toString())
    }

    private fun persistApprovalsLocked(list: List<DotApprovalEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        writeAtomic(approvalsFile, arr.toString())
    }

    private fun writeAtomic(target: File, content: String) {
        runCatching {
            storageDir.mkdirs()
            val tmp = File(storageDir, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (target.exists() && !tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            } else if (!target.exists()) {
                tmp.renameTo(target)
            }
        }
    }

    companion object {
        const val INITIAL_PAGE_SIZE = 60
        const val PAGE_SIZE = 60
        private const val MAX_ACTIVITIES = 500
        private const val MAX_APPROVALS = 500
        private const val MAX_AVATAR_BYTES = 5 * 1024 * 1024

        @Volatile
        private var INSTANCE: DotRepository? = null

        fun getInstance(context: Context): DotRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: DotRepository(File(context.applicationContext.filesDir, "dots")).also { repo ->
                    runCatching {
                        val appCtx = context.applicationContext
                        val avatarBytes = appCtx.resources.openRawResource(
                            moe.n4tsu.agyremote.R.drawable.dot_default_ultron,
                        ).use { it.readBytes() }
                        repo.seedDefaultIdentityIfUnset(
                            defaultName = DotProfile.DEFAULT_DOT_NAME,
                            defaultAvatarBytes = avatarBytes,
                        )
                    }.onFailure {
                        repo.seedDefaultIdentityIfUnset(defaultName = DotProfile.DEFAULT_DOT_NAME)
                    }
                    INSTANCE = repo
                }
            }

        fun computeInitialRunAt(
            kind: DotScheduleKind,
            intervalMinutes: Long,
            dailyHour: Int,
            dailyMinute: Int,
            nowMs: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): Long = when (kind) {
            DotScheduleKind.ONCE -> nowMs + 60_000L
            DotScheduleKind.INTERVAL -> nowMs + intervalMinutes.coerceIn(15L, 1440L) * 60_000L
            DotScheduleKind.DAILY -> {
                val nowZoned = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zoneId)
                var next = nowZoned.withHour(dailyHour.coerceIn(0, 23)).withMinute(dailyMinute.coerceIn(0, 59))
                    .withSecond(0).withNano(0)
                if (!next.toInstant().toEpochMilli().let { it > nowMs + 10_000L }) {
                    next = next.plusDays(1)
                }
                next.toInstant().toEpochMilli()
            }
        }

        fun computeNextRunAt(task: DotTask, fromMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long =
            computeInitialRunAt(
                kind = task.scheduleKind,
                intervalMinutes = task.intervalMinutes,
                dailyHour = task.dailyHour,
                dailyMinute = task.dailyMinute,
                nowMs = fromMs,
                zoneId = zoneId,
            )

        fun groupActivities(
            items: List<DotActivityItem>,
            nowMs: Long = System.currentTimeMillis(),
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): DotGroupedActivities {
            val todayDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
            val yesterdayDate = todayDate.minusDays(1)
            val today = ArrayList<DotActivityItem>()
            val yesterday = ArrayList<DotActivityItem>()
            val earlier = ArrayList<DotActivityItem>()
            items.sortedByDescending { it.timestampMs }.forEach { item ->
                val date: LocalDate = Instant.ofEpochMilli(item.timestampMs).atZone(zoneId).toLocalDate()
                when (date) {
                    todayDate -> today.add(item)
                    yesterdayDate -> yesterday.add(item)
                    else -> earlier.add(item)
                }
            }
            return DotGroupedActivities(today, yesterday, earlier)
        }
    }
}
