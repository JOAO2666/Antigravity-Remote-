package moe.n4tsu.agyremote.dots

import android.content.Context
import java.util.Locale

data class DotCurationOutcome(
    val cleanAssistantText: String,
    val memoryAdded: List<String> = emptyList(),
    val memoryRemoved: Int = 0,
    val soulUpdated: Boolean = false,
)

/**
 * Curates long-term Dot memory (`MEMORY.md`) and persona (`SOUL.md`) continuously across
 * both Dots chat and normal AGY conversations — completely on-device (`filesDir/dots/`).
 *
 * Supports:
 * 1. Explicit agent curation tags (`<dot_memory section="...">`, `<dot_forget>`, `<dot_soul>`),
 *    stripping them cleanly from the displayed message.
 * 2. Heuristic durable-fact learning from user turns (identity, preferences, projects,
 *    explicit "lembre que / remember that" and "esqueça / forget" requests).
 * 3. Secret & credential filtering so tokens/passwords/keys are never written to `MEMORY.md`.
 */
object DotMemoryCurator {

    private val MEMORY_TAG_REGEX = Regex(
        """<dot_memory(?:\s+section=["']([^"']+)["'])?\s*>(.*?)</dot_memory>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val FORGET_TAG_REGEX = Regex(
        """<dot_forget\s*>(.*?)</dot_forget>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val SOUL_TAG_REGEX = Regex(
        """<dot_soul\s*>(.*?)</dot_soul>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val PARTIAL_TAIL_TAG_REGEX = Regex(
        """<dot_(?:memory|forget|soul)\b.*$""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )

    private val SECRET_GUARD_REGEX = Regex(
        """(ya29\.[A-Za-z0-9._-]+|1//[A-Za-z0-9._-]+|gh[pousr]_[A-Za-z0-9]{16,}|sk-[A-Za-z0-9_-]{14,}|AIza[0-9A-Za-z_-]{20,}|\b(?:password|senha|client_secret|access_token|refresh_token|api_key)\b\s*[:=])""",
        RegexOption.IGNORE_CASE,
    )

    enum class MemoryBucket(val canonicalPt: String, val aliases: List<String>) {
        USER(
            "Quem você é",
            listOf("quem você é", "quem voce e", "quem é", "who ", "usuário", "usuario", "perfil", "user"),
        ),
        ASSISTANT(
            "O assistente",
            listOf("o assistente", "the assistant", "assistente", "assistant", "persona"),
        ),
        PROJECTS_PREFS(
            "Projetos e preferências",
            listOf("projetos", "preferências", "preferencias", "projects", "preferences", "stack", "contas", "accounts"),
        ),
        OPEN_RECENT(
            "Em aberto e recente",
            listOf("em aberto", "recente", "open and recent", "open", "recent", "lembretes"),
        );

        companion object {
            fun fromHint(hint: String?): MemoryBucket {
                val lower = hint?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (lower.isEmpty()) return OPEN_RECENT
                return entries.firstOrNull { b -> b.aliases.any { lower.contains(it) } } ?: OPEN_RECENT
            }
        }
    }

    /** Hides completed or in-progress `<dot_*>` curation tags during live streaming and final display. */
    fun stripCurationTags(raw: String): String {
        if (!raw.contains("<dot_", ignoreCase = true)) return raw
        return raw
            .replace(MEMORY_TAG_REGEX, "")
            .replace(FORGET_TAG_REGEX, "")
            .replace(SOUL_TAG_REGEX, "")
            .replace(PARTIAL_TAIL_TAG_REGEX, "")
            .trim()
    }

    fun containsSensitiveSecret(text: String): Boolean = SECRET_GUARD_REGEX.containsMatchIn(text)

    /** Seeds the signed-in Google/Antigravity user name into MEMORY.md once if not already recorded. */
    fun seedAccountIdentityIfBlank(context: Context, displayName: String?, email: String?) {
        val repo = DotRepository.getInstance(context)
        var current = repo.profile.value.memoryText
        // Clean up any poisoned plugin slug auto-seeded by an earlier build.
        val cleaned = current.lines()
            .filterNot { line -> line.contains("Conta conectada no AGY:") && line.contains("antigravity-plugins-official", ignoreCase = true) }
            .joinToString("\n")
        if (cleaned != current) {
            current = cleaned
            repo.setMemory(current)
        }
        val cleanName = displayName?.trim()
            ?.takeIf { com.androidworkspace.runtime.AccountProfileResolver.isValidAccountDisplayName(it) }
            ?: return
        if (current.contains(cleanName, ignoreCase = true)) return
        // Only auto-seed if the user hasn't imported a custom populated Who/Quem section yet.
        val note = if (!email.isNullOrBlank() && !containsSensitiveSecret(email)) {
            "Conta conectada no AGY: $cleanName ($email)."
        } else {
            "Conta conectada no AGY: $cleanName."
        }
        val updated = insertBulletIntoMarkdown(current, MemoryBucket.USER, note)
        if (updated != current) {
            repo.setMemory(updated)
        }
    }

    fun observeTurn(
        repo: DotRepository,
        userText: String,
        assistantText: String,
        source: String = "chat",
        nowMs: Long = System.currentTimeMillis(),
    ): DotCurationOutcome {
        var workingMemory = repo.profile.value.memoryText.ifBlank { DotProfile.DEFAULT_MEMORY_TEXT_PT }
        val added = ArrayList<String>()
        var removedCount = 0
        var soulChanged = false

        // 1. Parse explicit <dot_forget> tags from assistant response.
        FORGET_TAG_REGEX.findAll(assistantText).forEach { m ->
            val needle = m.groupValues[1].trim()
            if (needle.length >= 3) {
                val (nextMem, count) = removeMatchingBullets(workingMemory, needle)
                workingMemory = nextMem
                removedCount += count
            }
        }

        // 2. Parse explicit <dot_memory section="..."> tags from assistant response.
        MEMORY_TAG_REGEX.findAll(assistantText).forEach { m ->
            val sectionHint = m.groupValues[1]
            val body = m.groupValues[2]
            val bucket = MemoryBucket.fromHint(sectionHint)
            body.lineSequence()
                .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
                .filter { it.length in 4..320 && !containsSensitiveSecret(it) }
                .forEach { fact ->
                    val next = insertBulletIntoMarkdown(workingMemory, bucket, fact)
                    if (next != workingMemory) {
                        workingMemory = next
                        added.add(fact)
                    }
                }
        }

        // 3. Parse explicit <dot_soul> tag if the Dot refined its SOUL.md.
        SOUL_TAG_REGEX.find(assistantText)?.let { m ->
            val nextSoul = m.groupValues[1].trim()
            if (nextSoul.length >= 32 && nextSoul != repo.profile.value.soulText.trim() && !containsSensitiveSecret(nextSoul)) {
                repo.setSoul(nextSoul, nowMs)
                soulChanged = true
                repo.recordActivity(
                    title = "SOUL.md",
                    summary = "O Dot refinou sua própria persona em SOUL.md",
                    kind = DotActivityKind.MEMORY,
                    timestampMs = nowMs,
                )
            }
        }

        // 4. Heuristic extraction from user message (works across normal chat, OpenCode, Codex, and Dots!).
        val forgetFromUser = extractForgetRequest(userText)
        if (forgetFromUser != null) {
            val (nextMem, count) = removeMatchingBullets(workingMemory, forgetFromUser)
            workingMemory = nextMem
            removedCount += count
        } else {
            for ((bucket, fact) in extractHeuristicFacts(userText)) {
                if (containsSensitiveSecret(fact)) continue
                val next = insertBulletIntoMarkdown(workingMemory, bucket, fact)
                if (next != workingMemory) {
                    workingMemory = next
                    added.add(fact)
                }
            }
        }

        if (workingMemory != repo.profile.value.memoryText) {
            repo.setMemory(workingMemory, nowMs)
            val summary = when {
                added.isNotEmpty() -> added.first().take(160)
                removedCount > 0 -> "Item removido de MEMORY.md"
                else -> "MEMORY.md atualizado"
            }
            repo.recordActivity(
                title = if (source == "main_chat") "Memória aprendida no chat" else "MEMORY.md atualizado",
                summary = summary,
                kind = DotActivityKind.MEMORY,
                timestampMs = nowMs,
            )
        }

        return DotCurationOutcome(
            cleanAssistantText = stripCurationTags(assistantText),
            memoryAdded = added,
            memoryRemoved = removedCount,
            soulUpdated = soulChanged,
        )
    }

    internal fun extractForgetRequest(userText: String): String? {
        val clean = userText.trim()
        if (clean.length !in 8..220 || clean.contains('\n')) return null
        val patterns = listOf(
            Regex("""^(?:por favor\s+)?(?:esqueça|esqueca|apague da memória|remova da memória)\s+(?:que\s+|sobre\s+|o fato de que\s+)?(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:please\s+)?forget\s+(?:that\s+|about\s+)?(.+)$""", RegexOption.IGNORE_CASE),
        )
        for (rx in patterns) {
            val m = rx.find(clean) ?: continue
            val target = m.groupValues[1].trim().trimEnd('.', '!')
            if (target.length >= 3) return target
        }
        return null
    }

    internal fun extractHeuristicFacts(userText: String): List<Pair<MemoryBucket, String>> {
        val results = ArrayList<Pair<MemoryBucket, String>>()
        val lines = userText
            .lineSequence()
            .map { it.trim() }
            .filter { it.length in 8..260 && !it.endsWith("?") && !it.startsWith("```") && !it.startsWith("/") }
            .take(6)
            .toList()

        val rules: List<Triple<MemoryBucket, Regex, (MatchResult) -> String>> = listOf(
            Triple(
                MemoryBucket.OPEN_RECENT,
                Regex("""^(?:por favor\s+)?(?:lembre(?:-se)?\s+(?:de\s+)?que|guarde na memória que|anote que|salve na memória que|remember that)\s+(.+)$""", RegexOption.IGNORE_CASE),
            ) { m -> m.groupValues[1].trim().trimEnd('.') },
            Triple(
                MemoryBucket.USER,
                Regex("""^(?:meu nome completo é|meu nome é|eu me chamo|my name is)\s+([^.,;\n]{2,70})""", RegexOption.IGNORE_CASE),
            ) { m -> "Nome do usuário: ${m.groupValues[1].trim()}." },
            Triple(
                MemoryBucket.USER,
                Regex("""^(?:eu faço|eu curso|estudo|sou estudante de|sou aluno de)\s+([^.\n]{4,120})""", RegexOption.IGNORE_CASE),
            ) { m -> "Formação/estudos: ${m.groupValues[1].trim()}." },
            Triple(
                MemoryBucket.USER,
                Regex("""^(?:eu trabalho (?:com|como|na|no|em)|sou dev|atuo como)\s+([^.\n]{3,120})""", RegexOption.IGNORE_CASE),
            ) { m -> "Atuação profissional: ${m.groupValues[1].trim()}." },
            Triple(
                MemoryBucket.USER,
                Regex("""^(?:meu celular é|meu aparelho é|uso um celular)\s+([^.\n]{3,90})""", RegexOption.IGNORE_CASE),
            ) { m -> "Dispositivo do usuário: ${m.groupValues[1].trim()}." },
            Triple(
                MemoryBucket.ASSISTANT,
                Regex("""^(?:me chame de|pode me chamar de|call me)\s+([^.,;\n]{2,50})""", RegexOption.IGNORE_CASE),
            ) { m -> "Prefere ser chamado de ${m.groupValues[1].trim()}." },
            Triple(
                MemoryBucket.PROJECTS_PREFS,
                Regex("""^(?:eu prefiro|sempre responda|sempre use|nunca use|i prefer|always reply|always use)\s+([^.\n]{4,160})""", RegexOption.IGNORE_CASE),
            ) { m -> "Preferência: ${m.groupValues[0].trim().trimEnd('.')}." },
            Triple(
                MemoryBucket.PROJECTS_PREFS,
                Regex("""^(?:estou trabalhando no (?:projeto|app|repositório)|meu projeto atual é)\s+([^.\n]{3,140})""", RegexOption.IGNORE_CASE),
            ) { m -> "Projeto ativo: ${m.groupValues[1].trim()}." },
        )

        for (line in lines) {
            for ((bucket, regex, formatter) in rules) {
                val match = regex.find(line) ?: continue
                val formatted = formatter(match).trim()
                if (formatted.length >= 6 && results.none { it.second.equals(formatted, ignoreCase = true) }) {
                    results.add(bucket to formatted)
                    break
                }
            }
        }
        return results
    }

    internal fun insertBulletIntoMarkdown(
        markdown: String,
        bucket: MemoryBucket,
        rawNote: String,
    ): String {
        val cleanNote = rawNote.trim().removePrefix("- ").removePrefix("* ").trim().take(320)
        if (cleanNote.isEmpty()) return markdown
        val bullet = "- $cleanNote"

        val base = if (markdown.isBlank()) DotProfile.DEFAULT_MEMORY_TEXT_PT else markdown
        val normalizedCheck = cleanNote.lowercase(Locale.ROOT).trimEnd('.')
        val alreadyExists = base.lineSequence().any { line ->
            val t = line.trim().removePrefix("- ").removePrefix("* ").trim().lowercase(Locale.ROOT).trimEnd('.')
            t.isNotEmpty() && (t == normalizedCheck || (t.length >= 16 && t.contains(normalizedCheck)))
        }
        if (alreadyExists) return base

        val lines = base.lines().toMutableList()
        var targetHeadingIdx = -1
        for (i in lines.indices) {
            val l = lines[i].trim()
            if (l.startsWith("## ")) {
                val headingLower = l.removePrefix("## ").trim().lowercase(Locale.ROOT)
                if (bucket.aliases.any { headingLower.contains(it) }) {
                    targetHeadingIdx = i
                    break
                }
            }
        }

        if (targetHeadingIdx < 0) {
            if (lines.lastOrNull()?.isNotBlank() == true) lines.add("")
            lines.add("## ${bucket.canonicalPt}")
            lines.add(bullet)
            return lines.joinToString("\n").trim()
        }

        var nextHeadingIdx = lines.size
        for (j in (targetHeadingIdx + 1) until lines.size) {
            if (lines[j].trim().startsWith("## ")) {
                nextHeadingIdx = j
                break
            }
        }

        // Remove placeholder parenthetical line if present in that section.
        for (k in (nextHeadingIdx - 1) downTo (targetHeadingIdx + 1)) {
            if (lines[k].trim().startsWith("- (O Dot aprende")) {
                lines.removeAt(k)
                nextHeadingIdx--
            }
        }

        var insertAt = nextHeadingIdx
        while (insertAt > targetHeadingIdx + 1 && lines[insertAt - 1].isBlank()) {
            insertAt--
        }
        lines.add(insertAt, bullet)
        return lines.joinToString("\n").trim()
    }

    internal fun removeMatchingBullets(markdown: String, query: String): Pair<String, Int> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.length < 3 || markdown.isBlank()) return markdown to 0
        var removed = 0
        val kept = markdown.lines().filter { line ->
            val trimmed = line.trim()
            val isBullet = trimmed.startsWith("- ") || trimmed.startsWith("* ")
            if (isBullet && trimmed.lowercase(Locale.ROOT).contains(needle)) {
                removed++
                false
            } else {
                true
            }
        }
        return kept.joinToString("\n").trim() to removed
    }
}
