package moe.n4tsu.agyremote.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePromptsTest {

    @Test
    fun resolvesAllSixPortugueseNamedPrompts() {
        val prompts = (0 until HomePrompts.COUNT).map { idx ->
            HomePrompts.resolve(idx, "João Emanuel", isPortuguese = true)
        }
        assertEquals(HomePrompts.COUNT, prompts.distinct().size)
        assertEquals("Olá, João Emanuel", prompts[0].greeting)
        assertEquals("Alguma sugestão fora da caixa?", prompts[0].headline)
        assertEquals("Olá", prompts[1].greeting)
        assertEquals("Como posso ajudar, João Emanuel?", prompts[1].headline)
        prompts.forEach { p ->
            assertTrue(p.greeting.contains("João Emanuel") || p.headline.contains("João Emanuel"))
        }
    }

    @Test
    fun resolvesGenericAndEnglishPromptsWithoutBlankNameLeak() {
        val ptGeneric = (0 until HomePrompts.COUNT).map { idx ->
            HomePrompts.resolve(idx, "   ", isPortuguese = true)
        }
        assertEquals(HomePrompts.COUNT, ptGeneric.distinct().size)
        ptGeneric.forEach { p ->
            assertFalse(p.greeting.contains(","))
            assertFalse(p.headline.contains(", ?"))
        }

        val enNamed = HomePrompts.resolve(1, "João Emanuel", isPortuguese = false)
        assertEquals("Hello", enNamed.greeting)
        assertEquals("How can I help, João Emanuel?", enNamed.headline)

        val enGeneric = HomePrompts.resolve(0, null, isPortuguese = false)
        assertEquals("Hello", enGeneric.greeting)
        assertEquals("Any out-of-the-box ideas?", enGeneric.headline)
    }

    @Test
    fun wrapsNegativeAndLargeIndicesSafely() {
        assertEquals(
            HomePrompts.resolve(0, "Ana", isPortuguese = true),
            HomePrompts.resolve(HomePrompts.COUNT, "Ana", isPortuguese = true),
        )
        assertEquals(
            HomePrompts.resolve(HomePrompts.COUNT - 1, "Ana", isPortuguese = true),
            HomePrompts.resolve(-1, "Ana", isPortuguese = true),
        )
    }

    @Test
    fun shortensFullNamesToFirstAndSecondNameKeepingPortugueseConnectors() {
        assertEquals("João Emanuel", HomePrompts.formatShortDisplayName("João Emanuel Almeida Ramos"))
        assertEquals("Maria da Silva", HomePrompts.formatShortDisplayName("Maria da Silva Souza"))
        for (particle in listOf("da", "de", "do", "dos", "das", "e", "DE")) {
            assertEquals("Ana $particle Luz", HomePrompts.formatShortDisplayName("Ana\u00a0$particle  Luz Alves"))
        }
        assertEquals("Ana", HomePrompts.formatShortDisplayName("Ana de"))
        assertEquals("Ana", HomePrompts.formatShortDisplayName("Ana"))
        assertEquals("João Emanuel", HomePrompts.formatShortDisplayName("  João   Emanuel  "))
        assertEquals(null, HomePrompts.formatShortDisplayName(""))
        assertEquals(null, HomePrompts.formatShortDisplayName(null))

        val p0 = HomePrompts.resolve(0, "João Emanuel Almeida Ramos", isPortuguese = true)
        assertEquals("Olá, João Emanuel", p0.greeting)
        val p1 = HomePrompts.resolve(1, "João Emanuel Almeida Ramos", isPortuguese = true)
        assertEquals("Como posso ajudar, João Emanuel?", p1.headline)
    }
}
