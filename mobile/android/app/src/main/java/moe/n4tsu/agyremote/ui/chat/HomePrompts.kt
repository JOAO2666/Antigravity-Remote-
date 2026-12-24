package moe.n4tsu.agyremote.ui.chat

/** Localized Gemini-style home greeting and headline pair. */
data class HomePrompt(
    val greeting: String,
    val headline: String,
)

/** Curated rotating home-screen prompts displayed on cold starts and new chats. */
object HomePrompts {
    const val COUNT = 6
    private val NAME_CONNECTORS = setOf("da", "de", "do", "dos", "das", "e")

    fun formatShortDisplayName(raw: String?): String? {
        val parts = raw?.trim()
            ?.split(Regex("[\\s\\p{Z}]+"))
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (parts.isEmpty()) return null
        // Include particles up to the second name, without leaving a dangling connector.
        val second = (1 until parts.size).firstOrNull { parts[it].lowercase() !in NAME_CONNECTORS }
        return parts.take((second ?: 0) + 1).joinToString(" ")
    }

    fun resolve(index: Int, displayName: String?, isPortuguese: Boolean): HomePrompt {
        val slot = ((index % COUNT) + COUNT) % COUNT
        val name = formatShortDisplayName(displayName)
        return if (isPortuguese) {
            if (name != null) {
                when (slot) {
                    0 -> HomePrompt("Olá, $name", "Alguma sugestão fora da caixa?")
                    1 -> HomePrompt("Olá", "Como posso ajudar, $name?")
                    2 -> HomePrompt("Olá, $name", "O que vamos criar hoje?")
                    3 -> HomePrompt("Olá, $name", "Por onde começamos?")
                    4 -> HomePrompt("Olá", "Qual ideia vamos tirar do papel, $name?")
                    else -> HomePrompt("Olá, $name", "No que posso ajudar agora?")
                }
            } else {
                when (slot) {
                    0 -> HomePrompt("Olá", "Alguma sugestão fora da caixa?")
                    1 -> HomePrompt("Olá", "Como posso ajudar hoje?")
                    2 -> HomePrompt("Olá", "O que vamos criar hoje?")
                    3 -> HomePrompt("Olá", "Por onde começamos?")
                    4 -> HomePrompt("Olá", "Qual ideia vamos tirar do papel?")
                    else -> HomePrompt("Olá", "No que posso ajudar agora?")
                }
            }
        } else {
            if (name != null) {
                when (slot) {
                    0 -> HomePrompt("Hello, $name", "Any out-of-the-box ideas?")
                    1 -> HomePrompt("Hello", "How can I help, $name?")
                    2 -> HomePrompt("Hello, $name", "What shall we build today?")
                    3 -> HomePrompt("Hello, $name", "Where should we start?")
                    4 -> HomePrompt("Hello", "What idea shall we bring to life, $name?")
                    else -> HomePrompt("Hello, $name", "What can I help with right now?")
                }
            } else {
                when (slot) {
                    0 -> HomePrompt("Hello", "Any out-of-the-box ideas?")
                    1 -> HomePrompt("Hello", "How can I help today?")
                    2 -> HomePrompt("Hello", "What shall we build today?")
                    3 -> HomePrompt("Hello", "Where should we start?")
                    4 -> HomePrompt("Hello", "What idea shall we bring to life?")
                    else -> HomePrompt("Hello", "What can I help with right now?")
                }
            }
        }
    }
}
