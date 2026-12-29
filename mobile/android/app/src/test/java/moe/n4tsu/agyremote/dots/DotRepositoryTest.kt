package moe.n4tsu.agyremote.dots

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

class DotRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun identityDefaultsToAccountAndCustomizesIndependently() {
        val dir = tempFolder.newFolder("dots_identity")
        val repo = DotRepository(dir)
        val accountPhoto = File(tempFolder.root, "account_avatar.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        assertEquals("João Emanuel", repo.effectiveName("João Emanuel Silva"))
        assertEquals(accountPhoto.absolutePath, repo.effectiveAvatarPath(accountPhoto.absolutePath))

        repo.setCustomName("Meu Jarvis")
        val customPath = repo.saveCustomAvatarBytes(byteArrayOf(9, 8, 7, 6))
        assertNotNull(customPath)
        assertEquals("Meu Jarvis", repo.effectiveName("João Emanuel Silva"))
        assertEquals(customPath, repo.effectiveAvatarPath(accountPhoto.absolutePath))
        // Original Google account photo file remains intact.
        assertTrue(accountPhoto.isFile)

        // Reload from disk verifies atomic persistence.
        val reloaded = DotRepository(dir)
        assertEquals("Meu Jarvis", reloaded.effectiveName("João Emanuel Silva"))
        assertEquals(customPath, reloaded.effectiveAvatarPath(accountPhoto.absolutePath))

        reloaded.resetIdentityToAccount()
        assertEquals("João Emanuel", reloaded.effectiveName("João Emanuel Silva"))
        assertEquals(accountPhoto.absolutePath, reloaded.effectiveAvatarPath(accountPhoto.absolutePath))
        assertTrue(accountPhoto.isFile)
    }

    @Test
    fun infiniteMessagePaginationAndContextPromptInjection() {
        val dir = tempFolder.newFolder("dots_messages")
        val repo = DotRepository(dir)

        for (i in 1..85) {
            repo.appendMessage(
                DotMessage(
                    id = "msg-$i",
                    fromUser = i % 2 == 1,
                    text = "Mensagem #$i",
                    status = "done",
                    timestampMs = 1_000_000L + i * 1_000L,
                )
            )
        }

        // Live appends keep newly added messages visible in the current session.
        assertEquals(85, repo.totalMessageCount.value)
        assertEquals(85, repo.visibleMessages.value.size)

        // Reload from disk to verify infinite JSONL pagination starts at INITIAL_PAGE_SIZE (60).
        val reloaded = DotRepository(dir)
        assertEquals(85, reloaded.totalMessageCount.value)
        assertEquals(DotRepository.INITIAL_PAGE_SIZE, reloaded.visibleMessages.value.size)
        assertTrue(reloaded.hasOlderMessages.value)

        val loaded = reloaded.loadOlderMessages(pageSize = 60)
        assertEquals(25, loaded)
        assertEquals(85, reloaded.visibleMessages.value.size)
        assertFalse(reloaded.hasOlderMessages.value)

        reloaded.setSoul("Seja objetivo e proativo.")
        reloaded.setMemory("- Prefiro respostas em pt-BR")
        reloaded.appendMemoryNote("Revisar build Android diariamente")

        val prompt = reloaded.buildPromptWithContext(
            userPrompt = "Qual o status?",
            accountDisplayName = "João Emanuel Silva",
            isPortuguese = true,
            isBackgroundTask = false,
            maxHistoryMessages = 3,
        )
        assertTrue(prompt.contains("João Emanuel"))
        assertTrue(prompt.contains("Seja objetivo e proativo."))
        assertTrue(prompt.contains("Prefiro respostas em pt-BR"))
        assertTrue(prompt.contains("Revisar build Android diariamente"))
        assertTrue(prompt.contains("Mensagem #85"))
        assertTrue(prompt.contains("Qual o status?"))
    }

    @Test
    fun taskSchedulingRecurrenceAndDueDetection() {
        val dir = tempFolder.newFolder("dots_tasks")
        val repo = DotRepository(dir)
        val baseMs = 1_700_000_000_000L

        val intervalTask = repo.addTask(
            title = "Checar PRs",
            objective = "Verificar PRs abertos",
            scheduleKind = DotScheduleKind.INTERVAL,
            intervalMinutes = 30L,
            runImmediately = false,
            nowMs = baseMs,
        )
        assertTrue(repo.dueTasks(baseMs).isEmpty())
        assertEquals(1, repo.dueTasks(baseMs + 31 * 60_000L).size)

        repo.markTaskFinished(intervalTask.id, "Tudo limpo", success = true, nowMs = baseMs + 31 * 60_000L)
        val updatedInterval = repo.tasks.value.first { it.id == intervalTask.id }
        assertTrue(updatedInterval.enabled)
        assertEquals(DotTaskStatus.SCHEDULED, updatedInterval.status)
        assertEquals(baseMs + 61 * 60_000L, updatedInterval.nextRunAtMs)

        val onceTask = repo.addTask(
            title = "Resumo único",
            objective = "Gerar resumo",
            scheduleKind = DotScheduleKind.ONCE,
            runImmediately = true,
            nowMs = baseMs,
        )
        assertEquals(1, repo.dueTasks(baseMs).size)
        repo.markTaskFinished(onceTask.id, "Feito", success = true, nowMs = baseMs + 10_000L)
        val updatedOnce = repo.tasks.value.first { it.id == onceTask.id }
        assertFalse(updatedOnce.enabled)
        assertEquals(DotTaskStatus.COMPLETED, updatedOnce.status)

        val zone = ZoneId.of("UTC")
        val morning = ZonedDateTime.of(2026, 12, 26, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val sameDayNine = DotRepository.computeInitialRunAt(DotScheduleKind.DAILY, 60L, 9, 0, morning, zone)
        assertEquals(ZonedDateTime.of(2026, 12, 26, 9, 0, 0, 0, zone).toInstant().toEpochMilli(), sameDayNine)
        val afterNine = ZonedDateTime.of(2026, 12, 26, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val nextDayNine = DotRepository.computeInitialRunAt(DotScheduleKind.DAILY, 60L, 9, 0, afterNine, zone)
        assertEquals(ZonedDateTime.of(2026, 12, 27, 9, 0, 0, 0, zone).toInstant().toEpochMilli(), nextDayNine)
    }

    @Test
    fun activityGroupingAndApprovalStatusUpdates() {
        val dir = tempFolder.newFolder("dots_activity")
        val repo = DotRepository(dir)
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 26, 14, 0, 0, 0, zone).toInstant().toEpochMilli()
        val yesterday = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val earlier = ZonedDateTime.of(2026, 12, 20, 10, 0, 0, 0, zone).toInstant().toEpochMilli()

        repo.recordActivity("Hoje", "Resumo de hoje", DotActivityKind.CHAT, timestampMs = now)
        repo.recordActivity("Ontem", "Resumo de ontem", DotActivityKind.TASK, timestampMs = yesterday)
        repo.recordActivity("Antes", "Resumo antigo", DotActivityKind.MEMORY, timestampMs = earlier)

        val grouped = DotRepository.groupActivities(repo.activities.value, nowMs = now, zoneId = zone)
        assertEquals(listOf("Hoje"), grouped.today.map { it.title })
        assertEquals(listOf("Ontem"), grouped.yesterday.map { it.title })
        assertEquals(listOf("Antes"), grouped.earlier.map { it.title })

        repo.recordApproval(
            DotApprovalEntry(
                id = "a1",
                title = "Executar comando",
                detail = "git status",
                status = DotApprovalStatus.PENDING,
                pendingApprovalId = "req-42",
                hostId = "local",
            )
        )
        assertEquals(DotApprovalStatus.PENDING, repo.approvals.value.single().status)

        // Updating by pendingApprovalId updates the existing entry in place.
        repo.updateApprovalStatus("req-42", DotApprovalStatus.ALLOWED_ONCE)
        assertEquals(1, repo.approvals.value.size)
        assertEquals(DotApprovalStatus.ALLOWED_ONCE, repo.approvals.value.single().status)

        val reloaded = DotRepository(dir)
        assertEquals(DotApprovalStatus.ALLOWED_ONCE, reloaded.approvals.value.single().status)
        assertNull(reloaded.profile.value.customName)
    }

    @Test
    fun identityMarkdownSyncLegacySoulUpgradeAndInternalTranscriptDetection() {
        val dir = tempFolder.newFolder("dots_v1311")
        File(dir, "profile.json").writeText(
            """{"soulText":"Você é meu Dot pessoal contínuo dentro do AGY. Seja direto, proativo, cuidadoso com ações destrutivas e lembre-se do contexto das nossas conversas e objetivos de segundo plano."}"""
        )
        val repo = DotRepository(dir)
        assertTrue(repo.profile.value.soulText.contains("# SOUL.md"))
        assertTrue(repo.profile.value.memoryText.contains("# MEMORY.md"))

        repo.setIdentity("# IDENTITY.md\n\n- **Name:** Ultron\n- **Vibe:** Direto\n- **Emoji:** ⚡")
        assertEquals("Ultron", repo.effectiveName("Conta Principal"))

        repo.setCustomName("Jarvis")
        assertTrue(repo.profile.value.identityText.contains("- **Name:** Jarvis"))

        repo.appendMessage(
            DotMessage(
                id = "att-1",
                fromUser = true,
                text = "Veja a imagem",
                attachmentNames = listOf("photo.jpg", "MainActivity.kt"),
            )
        )
        val reloaded = DotRepository(dir)
        assertEquals(listOf("photo.jpg", "MainActivity.kt"), reloaded.visibleMessages.value.single().attachmentNames)

        assertTrue(
            moe.n4tsu.agyremote.net.LocalWorkspaceTransport.isInternalDotTranscript(
                "[Contexto do Dot pessoal \"Ultron\"]",
                ""
            )
        )
        assertFalse(
            moe.n4tsu.agyremote.net.LocalWorkspaceTransport.isInternalDotTranscript(
                "Corrigir build Android",
                "Como resolvo esse erro no Gradle?"
            )
        )
    }

    @Test
    fun seedsUltronDefaultIdentityOnceWithoutTouchingAccount() {
        val dir = tempFolder.newFolder("dots_ultron_seed")
        val accountPhoto = File(tempFolder.root, "google_avatar.png").apply { writeBytes(byteArrayOf(5, 6, 7, 8)) }
        val ultronBytes = byteArrayOf(11, 22, 33, 44, 55)

        val repo = DotRepository(dir)
        repo.seedDefaultIdentityIfUnset(DotProfile.DEFAULT_DOT_NAME, ultronBytes)
        assertEquals("Ultron", repo.effectiveName("João Emanuel Silva"))
        val seededAvatar = repo.effectiveAvatarPath(accountPhoto.absolutePath)
        assertNotNull(seededAvatar)
        assertTrue(seededAvatar != accountPhoto.absolutePath)
        assertTrue(File(seededAvatar!!).isFile)
        assertTrue(accountPhoto.isFile)
        assertEquals(4, accountPhoto.readBytes().size)

        // Explicit rename survives reload and is not overwritten by seeding again.
        repo.setCustomName("Meu Bot")
        val reloaded = DotRepository(dir)
        reloaded.seedDefaultIdentityIfUnset("Ultron", byteArrayOf(99, 98))
        assertEquals("Meu Bot", reloaded.effectiveName("João Emanuel Silva"))

        // Explicit reset to Google account sets defaultSeeded so Ultron does not re-apply over user's choice.
        reloaded.resetIdentityToAccount()
        val afterReset = DotRepository(dir)
        afterReset.seedDefaultIdentityIfUnset("Ultron", ultronBytes)
        assertEquals("João Emanuel", afterReset.effectiveName("João Emanuel Silva"))
        assertEquals(accountPhoto.absolutePath, afterReset.effectiveAvatarPath(accountPhoto.absolutePath))
    }
}
