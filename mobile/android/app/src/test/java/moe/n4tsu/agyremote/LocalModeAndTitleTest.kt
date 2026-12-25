package moe.n4tsu.agyremote

import com.androidworkspace.chat.PromptInstructionFormatter
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.ConversationManager
import com.androidworkspace.service.ConversationSummaryMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalModeAndTitleTest {

    @Test
    fun normalizeExecutionModeAcceptsAllModesAndAliases() {
        assertEquals("", AppSettings.normalizeExecutionMode(""))
        assertEquals("", AppSettings.normalizeExecutionMode("default"))
        assertEquals("", AppSettings.normalizeExecutionMode(" DEFAULT "))
        assertEquals("accept-edits", AppSettings.normalizeExecutionMode("accept-edits"))
        assertEquals("accept-edits", AppSettings.normalizeExecutionMode("accept_edits"))
        assertEquals("accept-edits", AppSettings.normalizeExecutionMode("acceptedits"))
        assertEquals("auto", AppSettings.normalizeExecutionMode("auto"))
        assertEquals("plan", AppSettings.normalizeExecutionMode("plan"))
        assertEquals("turbo", AppSettings.normalizeExecutionMode("turbo"))
        assertEquals("turbo", AppSettings.normalizeExecutionMode("yolo"))
        assertEquals("turbo", AppSettings.normalizeExecutionMode("bypass"))
        assertNull(AppSettings.normalizeExecutionMode("unknown-mode"))
        assertNull(AppSettings.normalizeExecutionMode("invalid"))
    }

    @Test
    fun toCliModeFlagMapsTurboToAutoAndDefaultToNull() {
        assertNull(AppSettings.toCliModeFlag(""))
        assertNull(AppSettings.toCliModeFlag("default"))
        assertEquals("accept-edits", AppSettings.toCliModeFlag("accept-edits"))
        assertEquals("accept-edits", AppSettings.toCliModeFlag("accept_edits"))
        assertEquals("auto", AppSettings.toCliModeFlag("auto"))
        assertEquals("auto", AppSettings.toCliModeFlag("turbo"))
        assertEquals("auto", AppSettings.toCliModeFlag("yolo"))
        assertEquals("plan", AppSettings.toCliModeFlag("plan"))
        assertNull(AppSettings.toCliModeFlag("nonexistent"))
    }

    @Test
    fun stripCustomInstructionsAndCleanUserPromptRemoveInstructionPreamble() {
        val fullWrapped = PromptInstructionFormatter.applyCustomInstructionsToWirePrompt(
            prompt = "Resolva o exercício 3 de física",
            enabled = true,
            instructions = PromptInstructionFormatter.DEFAULT_STUDENT_RESPONSE_INSTRUCTIONS,
        )
        assertEquals(
            "Resolva o exercício 3 de física",
            PromptInstructionFormatter.stripCustomInstructions(fullWrapped),
        )
        assertEquals(
            "Resolva o exercício 3 de física",
            ConversationManager.cleanUserPrompt(fullWrapped),
        )

        val enWrapped = """
            ${PromptInstructionFormatter.CUSTOM_INSTRUCTIONS_MARKER}
            Always be concise.

            ${PromptInstructionFormatter.USER_MESSAGE_ALT_MARKER}
            Explain coroutines
        """.trimIndent()
        assertEquals("Explain coroutines", PromptInstructionFormatter.stripCustomInstructions(enWrapped))
        assertEquals("Explain coroutines", ConversationManager.cleanUserPrompt(enWrapped))

        val truncated = "${PromptInstructionFormatter.CUSTOM_INSTRUCTIONS_MARKER}\n1. Identificação das quest..."
        assertEquals("", PromptInstructionFormatter.stripCustomInstructions(truncated))
        assertEquals("", ConversationManager.cleanUserPrompt(truncated))

        val xmlWrapped = "<USER_REQUEST>\n$fullWrapped\n</USER_REQUEST>\n<ADDITIONAL_METADATA>time</ADDITIONAL_METADATA>"
        assertEquals("Resolva o exercício 3 de física", ConversationManager.cleanUserPrompt(xmlWrapped))

        val plain = "Plain question"
        assertEquals(plain, PromptInstructionFormatter.stripCustomInstructions(plain))
        assertEquals(plain, ConversationManager.cleanUserPrompt(plain))
    }

    @Test
    fun loadConversationsFromDirFallsBackWhenDbTitleIsTruncatedInstructions() {
        val brainDir = Files.createTempDirectory("brain_title_fallback").toFile()
        try {
            val convId = "conv-truncated-title"
            val logsDir = File(brainDir, "$convId/.system_generated/logs")
            logsDir.mkdirs()
            val wrapped = PromptInstructionFormatter.applyCustomInstructionsToWirePrompt(
                prompt = "Como integrar o botão Live Voice?",
                enabled = true,
                instructions = PromptInstructionFormatter.DEFAULT_STUDENT_RESPONSE_INSTRUCTIONS,
            )
            // The prompt can contain TeX backslashes as well as quotes and line breaks.
            File(logsDir, "transcript.jsonl").writeText(
                org.json.JSONObject().put("type", "USER_INPUT").put("content", wrapped).toString()
            )

            val truncatedDbTitle = "${PromptInstructionFormatter.CUSTOM_INSTRUCTIONS_MARKER} Responda passo a passo..."
            val items = ConversationManager.loadConversationsFromDir(
                brainDir = brainDir,
                summaries = mapOf(convId to ConversationSummaryMeta(title = truncatedDbTitle)),
            )
            assertEquals(1, items.size)
            assertEquals("Como integrar o botão Live Voice?", items.first().title)
        } finally {
            brainDir.deleteRecursively()
        }
    }
}
