package moe.n4tsu.agyremote.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPromptQueueTest {

    @Test
    fun enqueueRespectsMaxSizeAndFifoOrder() {
        val queue = mutableListOf<String>()
        for (i in 1..ChatPromptQueue.MAX_SIZE) {
            assertTrue(ChatPromptQueue.canEnqueue<String>(queue.size))
            assertTrue(ChatPromptQueue.enqueue(queue, "msg-$i"))
        }
        assertFalse(ChatPromptQueue.canEnqueue<String>(queue.size))
        assertEquals(ChatPromptQueue.MAX_SIZE, queue.size)
        assertFalse(ChatPromptQueue.enqueue(queue, "overflow"))
        assertEquals("msg-1", queue.first())
        assertEquals("msg-${ChatPromptQueue.MAX_SIZE}", queue.last())
    }

    @Test
    fun dequeueOnlyWhenIdleNotStoppedAndSameContext() {
        val queue = mutableListOf("first", "second")

        // Busy -> waits
        assertNull(ChatPromptQueue.dequeueIfReady(queue, isBusy = true, wasStoppedByUser = false, isSameContext = true))
        assertEquals(listOf("first", "second"), queue)

        // Stopped by user -> pauses auto-dispatch
        assertNull(ChatPromptQueue.dequeueIfReady(queue, isBusy = false, wasStoppedByUser = true, isSameContext = true))
        assertEquals(listOf("first", "second"), queue)

        // Different chat/context -> keeps queued items
        assertNull(ChatPromptQueue.dequeueIfReady(queue, isBusy = false, wasStoppedByUser = false, isSameContext = false))
        assertEquals(listOf("first", "second"), queue)

        // Normal completion -> pops FIFO head
        assertEquals("first", ChatPromptQueue.dequeueIfReady(queue, isBusy = false, wasStoppedByUser = false, isSameContext = true))
        assertEquals(listOf("second"), queue)
    }

    @Test
    fun compactDisplayLabelHandlesBlankMultilineAndLongText() {
        assertEquals("Anexo", ChatPromptQueue.compactDisplayLabel("   ", "Anexo"))
        assertEquals("primeira linha segunda", ChatPromptQueue.compactDisplayLabel("  primeira   linha\nsegunda  ", "Anexo"))
        val long = "a".repeat(80)
        val label = ChatPromptQueue.compactDisplayLabel(long, "Anexo", maxChars = 20)
        assertTrue(label.length <= 20)
        assertTrue(label.endsWith("…"))
    }
}
