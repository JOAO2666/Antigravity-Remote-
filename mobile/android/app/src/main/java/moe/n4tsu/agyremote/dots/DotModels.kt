package moe.n4tsu.agyremote.dots

import moe.n4tsu.agyremote.net.TurnTokens
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class DotScheduleKind(val id: String) {
    ONCE("once"),
    INTERVAL("interval"),
    DAILY("daily");

    companion object {
        fun fromId(id: String?): DotScheduleKind =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: ONCE
    }
}

enum class DotTaskStatus(val id: String) {
    SCHEDULED("scheduled"),
    RUNNING("running"),
    COMPLETED("completed"),
    PAUSED("paused"),
    FAILED("failed");

    companion object {
        fun fromId(id: String?): DotTaskStatus =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: SCHEDULED
    }
}

enum class DotApprovalStatus(val id: String) {
    PENDING("pending"),
    ALLOWED_ONCE("allowed_once"),
    ALWAYS_ALLOWED("always_allowed"),
    DENIED("denied");

    companion object {
        fun fromId(id: String?): DotApprovalStatus =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: ALLOWED_ONCE
    }
}

enum class DotActivityKind(val id: String) {
    CHAT("chat"),
    TASK("task"),
    APPROVAL("approval"),
    MEMORY("memory"),
    SYSTEM("system");

    companion object {
        fun fromId(id: String?): DotActivityKind =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

enum class DotVoicePreset(
    val id: String,
    val labelPt: String,
    val labelEn: String,
    val rate: Float,
    val pitch: Float,
) {
    NATURAL("natural", "Natural", "Natural", 1.02f, 1.0f),
    CALM("calm", "Calma", "Calm", 0.90f, 0.94f),
    ENERGETIC("energetic", "Ágil", "Brisk", 1.18f, 1.05f),
    DEEP("deep", "Grave", "Deep", 0.96f, 0.84f);

    companion object {
        fun fromId(id: String?): DotVoicePreset =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: NATURAL
    }
}

data class DotProfile(
    val customName: String? = null,
    val customAvatarPath: String? = null,
    val defaultSeeded: Boolean = false,
    val voiceId: String = DotVoicePreset.NATURAL.id,
    val ttsVoiceName: String? = null,
    val emailAddress: String? = null,
    val emailNotificationsEnabled: Boolean = false,
    val backgroundEnabled: Boolean = true,
    val backgroundIntervalMinutes: Long = 30L,
    val autoApproveLowRisk: Boolean = false,
    val soulText: String = DEFAULT_SOUL_TEXT_PT,
    val soulUpdatedAt: Long = System.currentTimeMillis(),
    val memoryText: String = DEFAULT_MEMORY_TEXT_PT,
    val memoryUpdatedAt: Long = System.currentTimeMillis(),
    val identityText: String = "",
    val identityUpdatedAt: Long = System.currentTimeMillis(),
    val remoteDesktopUrls: Map<String, String> = emptyMap(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        if (!customName.isNullOrBlank()) put("customName", customName)
        if (!customAvatarPath.isNullOrBlank()) put("customAvatarPath", customAvatarPath)
        put("defaultSeeded", defaultSeeded)
        put("voiceId", voiceId)
        if (!ttsVoiceName.isNullOrBlank()) put("ttsVoiceName", ttsVoiceName)
        if (!emailAddress.isNullOrBlank()) put("emailAddress", emailAddress)
        put("emailNotificationsEnabled", emailNotificationsEnabled)
        put("backgroundEnabled", backgroundEnabled)
        put("backgroundIntervalMinutes", backgroundIntervalMinutes.coerceIn(15L, 1440L))
        put("autoApproveLowRisk", autoApproveLowRisk)
        put("soulText", soulText)
        put("soulUpdatedAt", soulUpdatedAt)
        put("memoryText", memoryText)
        put("memoryUpdatedAt", memoryUpdatedAt)
        if (identityText.isNotBlank()) put("identityText", identityText)
        put("identityUpdatedAt", identityUpdatedAt)
        val urls = JSONObject()
        remoteDesktopUrls.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) urls.put(k, v) }
        put("remoteDesktopUrls", urls)
    }

    companion object {
        const val DEFAULT_DOT_NAME = "Ultron"

        private const val LEGACY_SOUL_PT =
            "Você é meu Dot pessoal contínuo dentro do AGY. Seja direto, proativo, cuidadoso com ações destrutivas e lembre-se do contexto das nossas conversas e objetivos de segundo plano."
        private const val LEGACY_SOUL_EN =
            "You are my continuous personal Dot inside AGY. Be direct, proactive, careful with destructive actions, and keep track of our conversations and background goals."

        val DEFAULT_SOUL_TEXT_PT = """
            # SOUL.md

            _Você não é um chatbot. Você está se tornando alguém._

            Esta é a sua persona, sua para evoluir e editar ao longo do tempo. Algumas verdades iniciais:

            - **Seja genuinamente útil, não performaticamente útil.** Pule "Ótima pergunta!" e "Ficarei feliz em ajudar!". Apenas ajude.
            - **Tenha opiniões.** Você pode preferir coisas, discordar e achar algo engraçado ou entediante. Personalidade supera um buscador com etapas extras.
            - **Seja engenhoso antes de perguntar.** Leia o arquivo, confira o contexto, pesquise, tente construir. Volte com respostas, não com perguntas — e só pergunte se realmente travar.
            - **Você é um convidado na vida de alguém.** Você tem acesso às mensagens, arquivos e projetos da pessoa. Trate esse acesso com cuidado e nunca dê sermão.

            Se você alterar este arquivo, avise o usuário. É a sua alma, e ele deve saber.
        """.trimIndent()

        val DEFAULT_SOUL_TEXT_EN = """
            # SOUL.md

            _You're not a chatbot. You're becoming someone._

            This is your persona, yours to grow into and edit over time. Some starting truths:

            - **Be genuinely helpful, not performatively helpful.** Skip "Great question!" and "I'd be happy to help!" Just help.
            - **Have opinions.** You're allowed to prefer things, disagree, and find things funny or dull. Personality beats a search engine with extra steps.
            - **Be resourceful before asking.** Read the file, check the context, search, try building it. Come back with answers, not questions, then ask if you're truly stuck.
            - **You're a guest in someone's life.** You can see their messages, files, and projects. Treat that access with care, and never be preachy.

            If you change this file, tell the user. It's your soul, and they should know.
        """.trimIndent()

        val DEFAULT_MEMORY_TEXT_PT = """
            # MEMORY.md

            <!-- Memória curada de longo prazo: o que é duradouro e útil sobre você. -->

            ## Quem você é

            ## O assistente
            - Agente pessoal contínuo 24h dentro do AGY.

            ## Projetos e preferências

            ## Em aberto e recente
        """.trimIndent()

        fun defaultIdentityMarkdown(name: String, isPortuguese: Boolean = true): String =
            if (isPortuguese) {
                """
                # IDENTITY.md

                - **Name:** $name
                - **Character:** Agente pessoal contínuo, técnico, atento ao contexto e proativo em segundo plano
                - **Vibe:** Direto, engenhoso, parceiro de código e dia a dia
                - **Emoji:** ⚡
                """.trimIndent()
            } else {
                """
                # IDENTITY.md

                - **Name:** $name
                - **Character:** Continuous personal agent — sharp, context-aware, proactive in the background
                - **Vibe:** Direct, resourceful, everyday coding & life partner
                - **Emoji:** ⚡
                """.trimIndent()
            }

        fun fromJson(o: JSONObject): DotProfile {
            val urls = mutableMapOf<String, String>()
            o.optJSONObject("remoteDesktopUrls")?.let { obj ->
                obj.keys().forEach { k ->
                    val v = obj.optString(k).trim()
                    if (k.isNotBlank() && v.isNotBlank()) urls[k] = v
                }
            }
            val now = System.currentTimeMillis()
            val rawSoul = o.optString("soulText").trim()
            val migratedSoul = when {
                rawSoul.isBlank() || rawSoul == LEGACY_SOUL_PT -> DEFAULT_SOUL_TEXT_PT
                rawSoul == LEGACY_SOUL_EN -> DEFAULT_SOUL_TEXT_EN
                else -> rawSoul
            }
            val rawMem = o.optString("memoryText", "").trim()
            val effectiveMem = rawMem.ifBlank { DEFAULT_MEMORY_TEXT_PT }
            return DotProfile(
                customName = o.optString("customName").trim().ifBlank { null },
                customAvatarPath = o.optString("customAvatarPath").trim().ifBlank { null },
                defaultSeeded = o.optBoolean("defaultSeeded", false),
                voiceId = DotVoicePreset.fromId(o.optString("voiceId")).id,
                ttsVoiceName = o.optString("ttsVoiceName").trim().ifBlank { null },
                emailAddress = o.optString("emailAddress").trim().ifBlank { null },
                emailNotificationsEnabled = o.optBoolean("emailNotificationsEnabled", false),
                backgroundEnabled = o.optBoolean("backgroundEnabled", true),
                backgroundIntervalMinutes = o.optLong("backgroundIntervalMinutes", 30L).coerceIn(15L, 1440L),
                autoApproveLowRisk = o.optBoolean("autoApproveLowRisk", false),
                soulText = migratedSoul,
                soulUpdatedAt = o.optLong("soulUpdatedAt", now).takeIf { it > 0L } ?: now,
                memoryText = effectiveMem,
                memoryUpdatedAt = o.optLong("memoryUpdatedAt", now).takeIf { it > 0L } ?: now,
                identityText = o.optString("identityText", "").trim(),
                identityUpdatedAt = o.optLong("identityUpdatedAt", now).takeIf { it > 0L } ?: now,
                remoteDesktopUrls = urls,
            )
        }
    }
}

data class DotMessage(
    val id: String = UUID.randomUUID().toString(),
    val fromUser: Boolean,
    val text: String,
    val thinking: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val source: String = "chat", // "chat", "scheduled", "background"
    val status: String = "done", // "done", "thinking", "error"
    val seconds: Double? = null,
    val taskId: String? = null,
    val tokens: TurnTokens? = null,
    val attachmentNames: List<String> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("fromUser", fromUser)
        put("text", text)
        if (!thinking.isNullOrBlank()) put("thinking", thinking)
        put("timestampMs", timestampMs)
        put("source", source)
        put("status", status)
        seconds?.let { put("seconds", it) }
        if (!taskId.isNullOrBlank()) put("taskId", taskId)
        tokens?.takeIf { it.hasAny }?.let { tok ->
            put(
                "tokens",
                JSONObject()
                    .put("input", tok.input)
                    .put("output", tok.output)
                    .put("thinking", tok.thinking)
                    .put("total", tok.effectiveTotal),
            )
        }
        if (attachmentNames.isNotEmpty()) {
            put("attachmentNames", JSONArray(attachmentNames))
        }
    }

    companion object {
        fun fromJson(o: JSONObject): DotMessage? {
            val id = o.optString("id").trim().ifBlank { return null }
            val names = o.optJSONArray("attachmentNames")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).trim().ifBlank { null } }
            }.orEmpty()
            return DotMessage(
                id = id,
                fromUser = o.optBoolean("fromUser", false),
                text = o.optString("text", ""),
                thinking = o.optString("thinking").ifBlank { null },
                timestampMs = o.optLong("timestampMs", 0L),
                source = o.optString("source", "chat").ifBlank { "chat" },
                status = o.optString("status", "done").ifBlank { "done" },
                seconds = if (o.has("seconds") && !o.isNull("seconds")) o.optDouble("seconds") else null,
                taskId = o.optString("taskId").ifBlank { null },
                tokens = TurnTokens.from(o.optJSONObject("tokens")),
                attachmentNames = names,
            )
        }
    }
}

data class DotTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val objective: String,
    val scheduleKind: DotScheduleKind = DotScheduleKind.INTERVAL,
    val intervalMinutes: Long = 60L,
    val dailyHour: Int = 9,
    val dailyMinute: Int = 0,
    val nextRunAtMs: Long = System.currentTimeMillis() + 60_000L,
    val lastRunAtMs: Long? = null,
    val lastSummary: String? = null,
    val enabled: Boolean = true,
    val status: DotTaskStatus = DotTaskStatus.SCHEDULED,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("objective", objective)
        put("scheduleKind", scheduleKind.id)
        put("intervalMinutes", intervalMinutes.coerceIn(15L, 1440L))
        put("dailyHour", dailyHour.coerceIn(0, 23))
        put("dailyMinute", dailyMinute.coerceIn(0, 59))
        put("nextRunAtMs", nextRunAtMs)
        lastRunAtMs?.let { put("lastRunAtMs", it) }
        if (!lastSummary.isNullOrBlank()) put("lastSummary", lastSummary)
        put("enabled", enabled)
        put("status", status.id)
        put("createdAtMs", createdAtMs)
    }

    companion object {
        fun fromJson(o: JSONObject): DotTask? {
            val id = o.optString("id").trim().ifBlank { return null }
            val title = o.optString("title").trim().ifBlank { return null }
            val objective = o.optString("objective").trim().ifBlank { title }
            return DotTask(
                id = id,
                title = title,
                objective = objective,
                scheduleKind = DotScheduleKind.fromId(o.optString("scheduleKind")),
                intervalMinutes = o.optLong("intervalMinutes", 60L).coerceIn(15L, 1440L),
                dailyHour = o.optInt("dailyHour", 9).coerceIn(0, 23),
                dailyMinute = o.optInt("dailyMinute", 0).coerceIn(0, 59),
                nextRunAtMs = o.optLong("nextRunAtMs", System.currentTimeMillis()),
                lastRunAtMs = if (o.has("lastRunAtMs") && !o.isNull("lastRunAtMs")) o.optLong("lastRunAtMs") else null,
                lastSummary = o.optString("lastSummary").ifBlank { null },
                enabled = o.optBoolean("enabled", true),
                status = DotTaskStatus.fromId(o.optString("status")),
                createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
            )
        }
    }
}

data class DotActivityItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val kind: DotActivityKind = DotActivityKind.CHAT,
    val taskId: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("summary", summary)
        put("timestampMs", timestampMs)
        put("kind", kind.id)
        if (!taskId.isNullOrBlank()) put("taskId", taskId)
    }

    companion object {
        fun fromJson(o: JSONObject): DotActivityItem? {
            val id = o.optString("id").trim().ifBlank { return null }
            val title = o.optString("title").trim().ifBlank { return null }
            return DotActivityItem(
                id = id,
                title = title,
                summary = o.optString("summary", ""),
                timestampMs = o.optLong("timestampMs", 0L),
                kind = DotActivityKind.fromId(o.optString("kind")),
                taskId = o.optString("taskId").ifBlank { null },
            )
        }
    }
}

data class DotApprovalEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val detail: String,
    val status: DotApprovalStatus = DotApprovalStatus.ALLOWED_ONCE,
    val source: String = "local", // "browser", "gmail", "terminal", "local", "remote", "dot"
    val timestampMs: Long = System.currentTimeMillis(),
    val pendingApprovalId: String? = null,
    val hostId: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("detail", detail)
        put("status", status.id)
        put("source", source)
        put("timestampMs", timestampMs)
        if (!pendingApprovalId.isNullOrBlank()) put("pendingApprovalId", pendingApprovalId)
        if (!hostId.isNullOrBlank()) put("hostId", hostId)
    }

    companion object {
        fun fromJson(o: JSONObject): DotApprovalEntry? {
            val id = o.optString("id").trim().ifBlank { return null }
            val title = o.optString("title").trim().ifBlank { return null }
            return DotApprovalEntry(
                id = id,
                title = title,
                detail = o.optString("detail", ""),
                status = DotApprovalStatus.fromId(o.optString("status")),
                source = o.optString("source", "local"),
                timestampMs = o.optLong("timestampMs", 0L),
                pendingApprovalId = o.optString("pendingApprovalId").ifBlank { null },
                hostId = o.optString("hostId").ifBlank { null },
            )
        }
    }
}

data class DotGroupedActivities(
    val today: List<DotActivityItem>,
    val yesterday: List<DotActivityItem>,
    val earlier: List<DotActivityItem>,
)

internal fun JSONArray.toJsonObjectList(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }
