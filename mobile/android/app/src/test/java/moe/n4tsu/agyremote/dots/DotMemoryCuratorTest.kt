package moe.n4tsu.agyremote.dots

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DotMemoryCuratorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun stripsCurationTagsAndUpdatesStructuredMemoryAndSoul() {
        val repo = DotRepository(tempFolder.newFolder("dots_curator"))
        val rawReply = """
            Claro! Já anotei sua preferência e ajustei meu tom.
            <dot_memory section="Projetos e preferências">- Prefere interfaces com estética Liquid Glass verde.</dot_memory>
            <dot_soul># SOUL.md

            _Você não é um chatbot. Você está se tornando alguém._

            - Direto, técnico e parceiro constante.</dot_soul>
        """.trimIndent()

        val outcome = DotMemoryCurator.observeTurn(
            repo = repo,
            userText = "Oi Dot!",
            assistantText = rawReply,
            source = "dots_chat",
        )

        assertEquals("Claro! Já anotei sua preferência e ajustei meu tom.", outcome.cleanAssistantText)
        assertTrue(outcome.soulUpdated)
        assertEquals(1, outcome.memoryAdded.size)
        assertTrue(repo.profile.value.memoryText.contains("Prefere interfaces com estética Liquid Glass verde."))
        assertTrue(repo.profile.value.soulText.contains("Direto, técnico e parceiro constante."))
    }

    @Test
    fun learnsHeuristicallyFromNormalChatAndRespectsExistingEnglishHeadings() {
        val repo = DotRepository(tempFolder.newFolder("dots_heuristic"))
        repo.setMemory(
            """
            # MEMORY.md

            ## Who User is
            - Developer on Android.

            ## The assistant
            - Personal continuous Dot.

            ## Open and recent
            - Shipping v1.3.11.
            """.trimIndent(),
        )

        DotMemoryCurator.observeTurn(
            repo = repo,
            userText = "Lembre que preciso revisar os testes unitários antes de publicar.",
            assistantText = "Combinado, vou manter isso no radar.",
            source = "main_chat",
        )

        val mem = repo.profile.value.memoryText
        assertTrue(mem.contains("## Open and recent"))
        assertTrue(mem.contains("- preciso revisar os testes unitários antes de publicar"))
        // Should reuse "## Open and recent" without creating duplicate "## Em aberto e recente"
        assertFalse(mem.contains("## Em aberto e recente"))

        // Forget request removes matching bullet cleanly
        DotMemoryCurator.observeTurn(
            repo = repo,
            userText = "Esqueça que preciso revisar os testes unitários",
            assistantText = "Pronto, removido da memória.",
            source = "dots_chat",
        )
        assertFalse(repo.profile.value.memoryText.contains("revisar os testes unitários"))
    }

    @Test
    fun neverPersistsSecretsOrOAuthTokensIntoMemory() {
        val repo = DotRepository(tempFolder.newFolder("dots_secrets"))
        val before = repo.profile.value.memoryText

        DotMemoryCurator.observeTurn(
            repo = repo,
            userText = "Lembre que meu token é ya29.a0AfH6SMBxSecretTokenValue12345",
            assistantText = "Não vou salvar credenciais.<dot_memory>api_key=AIzaSyDummySecretKeyValue1234567890</dot_memory>",
            source = "dots_chat",
        )

        assertEquals(before, repo.profile.value.memoryText)
        assertFalse(repo.profile.value.memoryText.contains("ya29."))
        assertFalse(repo.profile.value.memoryText.contains("AIza"))
    }

    @Test
    fun hidesPartialTrailingTagDuringLiveStreaming() {
        val partial = "Aqui está a resposta parcial <dot_memory section=\"Quem"
        assertEquals("Aqui está a resposta parcial", DotMemoryCurator.stripCurationTags(partial))
    }
}
