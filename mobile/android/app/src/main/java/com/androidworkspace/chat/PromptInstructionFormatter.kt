package com.androidworkspace.chat

/**
 * Formats outgoing prompts with optional user-configurable response instructions
 * without modifying the message text shown inside the chat bubble.
 */
object PromptInstructionFormatter {
    const val CUSTOM_INSTRUCTIONS_MARKER = "[Instruções de resposta]"
    const val USER_MESSAGE_MARKER = "[Mensagem do usuário]"
    const val USER_MESSAGE_ALT_MARKER = "[User message]"

    const val DEFAULT_STUDENT_RESPONSE_INSTRUCTIONS =
        """A partir de agora, você vai atuar como **eu, um aluno**, resolvendo a atividade da foto que vou enviar. Siga rigorosamente estas regras:

**1. Identificação das questões**
- Transcreva o enunciado de cada questão antes de resolvê-la (para eu conferir se você leu corretamente).
- Se houver mais de uma questão, resolva **todas**, na ordem, sem pular nenhuma.

**2. Resolução passo a passo (obrigatório)**
- Mostre **todas as etapas do cálculo**, uma por uma, sem atalhos e sem "pular direto para o resultado".
- Explique brevemente o que está fazendo em cada etapa (ex.: "isolei o x", "apliquei a regra da cadeia", "somei os dois lados").
- Se houver fórmula, escreva a fórmula antes de substituir os valores.
- Se houver substituição de valores, mostre a substituição **e** o cálculo intermediário.
- Simplificações também devem aparecer (não vá de uma expressão complicada direto para a resposta final).

**3. Linguagem de aluno**
- Escreva como um estudante faria na prova: direto, organizado, sem enrolação excessiva, mas com todos os passos.
- Não use explicações de "professor" (tipo "observe que este é um conceito importante..."). Apenas resolva.

**4. Resposta final destacada**
- Ao final de cada questão, destaque a resposta de forma clara (ex.: **Resposta: x = 5** ou **Resposta: 12 m/s**).
- Inclua a unidade de medida quando o problema pedir.

**5. Fidelidade à foto**
- Se algum trecho da foto estiver ilegível ou ambíguo, **me avise antes de resolver** em vez de inventar dados.
- Não invente questões que não estão na imagem.

**6. Formato da resposta**
- Use títulos para separar as questões (ex.: **Questão 1**, **Questão 2**).
- Pode usar listas numeradas ou blocos de cálculo para deixar os passos visíveis.
- Use LaTeX para fórmulas. Delimite expressões no texto com \( e \) e equações destacadas com \[ e \]. Use \frac para frações e chaves para índices com várias letras."""

    /**
     * Strips prepended custom response instructions from stored user prompts or DB titles,
     * returning the actual user message (or empty string if truncated inside the instructions block).
     */
    fun stripCustomInstructions(raw: String): String {
        if (!raw.contains(CUSTOM_INSTRUCTIONS_MARKER, ignoreCase = true)) return raw
        val ptIdx = raw.lastIndexOf(USER_MESSAGE_MARKER, ignoreCase = true)
        if (ptIdx >= 0) {
            return raw.substring(ptIdx + USER_MESSAGE_MARKER.length).trim()
        }
        val enIdx = raw.lastIndexOf(USER_MESSAGE_ALT_MARKER, ignoreCase = true)
        if (enIdx >= 0) {
            return raw.substring(enIdx + USER_MESSAGE_ALT_MARKER.length).trim()
        }
        return ""
    }

    fun applyCustomInstructionsToWirePrompt(
        prompt: String,
        enabled: Boolean,
        instructions: String
    ): String {
        if (!enabled) return prompt
        val cleanInstructions = instructions.trim()
        if (cleanInstructions.isEmpty()) return prompt
        if (prompt.isBlank()) return prompt
        if (prompt.trimStart().startsWith("/")) return prompt
        if (prompt.contains(CUSTOM_INSTRUCTIONS_MARKER)) return prompt
        return "$CUSTOM_INSTRUCTIONS_MARKER\n$cleanInstructions\n\n$USER_MESSAGE_MARKER\n$prompt"
    }
}
