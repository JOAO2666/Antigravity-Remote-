package moe.n4tsu.agyremote.net

import com.androidworkspace.chat.CodexStreamAdapter
import com.androidworkspace.runtime.CodexUsage
import com.androidworkspace.ui.chat.InlineMathSegment
import com.androidworkspace.ui.chat.ParsedMathBlock
import com.androidworkspace.ui.chat.parseInlineMathSegments
import moe.n4tsu.agyremote.push.Notifications
import moe.n4tsu.agyremote.ui.chat.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.StringWriter

class Release139Test {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun streamAlertsRespectVisibilityPreferencesAndPushAvailability() {
        fun alert(local: Boolean = false, fcm: Boolean = false, enabled: Boolean = true,
                  visible: Boolean = false, stopped: Boolean = false) =
            Notifications.shouldNotifyForStream(local, fcm, enabled, visible, stopped)
        assertTrue(alert())
        assertTrue(alert(local = true, fcm = true))
        assertFalse(alert(fcm = true))
        assertFalse(alert(local = true, enabled = false))
        assertFalse(alert(visible = true))
        assertFalse(alert(stopped = true))
    }

    @Test fun codexUsesSupportedReasoningLevelsForExecAndResume() {
        val catalog = tmp.newFile().apply {
            writeText("""{"models":[
                {"slug":"gpt-5.4","supported_reasoning_levels":[{"effort":"high"},{"effort":"xhigh"},"bogus"]},
                {"slug":"gpt-5","supported_reasoning_levels":[]},
                {"slug":"hidden","visibility":"hide"}]}""")
        }
        val models = readCodexCatalog(catalog)
        assertEquals(listOf("default","high","xhigh"), models.first().levels)
        assertTrue(models[1].levels.isEmpty())
        assertEquals(2, models.size)
        for (id in listOf(null, "thread")) {
            val args = CodexStreamAdapter.buildExecArgs("oi", threadId = id, effort = "xhigh")
            assertTrue(args.windowed(2).contains(listOf("-c", "model_reasoning_effort=\"xhigh\"")))
            assertTrue(args.indexOf("-c") < args.indexOf(if (id == null) "--" else "resume"))
            assertEquals("oi", args.last())
        }
        for (effort in listOf("default", "bad\"arg", "")) {
            assertFalse(CodexStreamAdapter.buildExecArgs("oi", effort = effort).contains("-c"))
        }
    }

    @Test fun codexUsesOnlyAccountReadAndIgnoresUnrelatedMessages() {
        val data = """
            starting
            {"id":1,"result":{}}
            {"method":"account/updated","params":{}}
            {"id":2,"result":{"rateLimitsByLimitId":{"codex":{"primary":{"usedPercent":10,"windowDurationMins":300,"resetsAt":1800000000},"secondary":{"usedPercent":65,"windowDurationMins":10080}}},"rateLimits":{"primary":{"usedPercent":99}}}}
        """.trimIndent()
        val out = StringWriter()
        val limits = CodexUsage.parse(CodexUsage.exchange(data.reader().buffered(), out)!!, pt = true)
        assertEquals(listOf("initialize", "initialized", "account/rateLimits/read"),
            out.toString().trim().lines().map { JSONObject(it).getString("method") })
        val primary = limits.getJSONObject(0)
        assertEquals(90, primary.getInt("remaining"))
        assertEquals("5 horas", primary.getString("label"))
        assertEquals("2027-01-15T08:00:00Z", primary.getString("resets"))
        assertEquals(35, limits.getJSONObject(1).getInt("remaining"))
        assertEquals("Semanal", limits.getJSONObject(1).getString("label"))
    }

    @Test fun missingCodexQuotaIsNotZeroOrAnUnrelatedAccount() {
        val error = """{"id":1,"error":{"code":-32600}}"""
        assertNull(CodexUsage.exchange(error.reader().buffered(), StringWriter()))
        val fallback = JSONObject("""{"rateLimits":{"primary":{"usedPercent":111},"secondary":{"usedPercent":-1}}}""")
        val limits = CodexUsage.parse(fallback, pt = false)
        assertEquals(1, limits.length())
        assertEquals(0, limits.getJSONObject(0).getInt("remaining"))
        assertEquals(0, CodexUsage.parse(JSONObject(), true).length())
    }

    @Test fun physicsListBecomesMathWithDecimalCommasAndIndices() {
        val list = MarkdownParser.parse("- y_cm = (m·1,25 + 0,5m·0,400) / 1,5m = 0,967 m").single() as MdKind.ListBlock
        val tex = (mathParts(list.items.single().text).single() as ParsedMathBlock.DisplayMath).latex
        assertTrue(tex.contains("y_{cm}"))
        assertTrue(tex.contains("\\cdot "))
        assertTrue(tex.contains("0{,}967"))
        assertEquals("v_{1} = 10(0{,}5) = 5{,}00 m/s^{2}", plainEquation("v₁ = 10(0,5) = 5,00 m/s²"))
        assertEquals("x_{12} = 10^{20}", plainEquation("x₁₂ = 10²⁰"))
        assertEquals(3, mathParts("Pedra 1\nv₁ = 5,00 m/s\nFim").size)
    }

    @Test fun texWithinTextAndStandaloneBlocksLeaveCodeAndPricesAlone() {
        assertTrue(parseInlineMathSegments("Veja \\(\\frac{1}{2}\\) aqui").any { it is InlineMathSegment.Math })
        assertTrue(mathParts("\\[\\sqrt{2}\\]").single() is ParsedMathBlock.DisplayMath)
        for (line in listOf("R$ 5,00", "resposta = 42", "arquivo_1.txt", "\u0060v_1 = 5\u0060", "v = /tmp/x_1")) {
            assertNull(plainEquation(line))
            assertTrue(mathParts(line).single() is ParsedMathBlock.Text)
        }
    }
}
