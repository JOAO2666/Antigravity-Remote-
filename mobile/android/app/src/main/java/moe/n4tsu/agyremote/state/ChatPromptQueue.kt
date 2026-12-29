package moe.n4tsu.agyremote.state

/**
 * Pure FIFO helper governing stacked prompt queueing in both main chat and Dots.
 */
object ChatPromptQueue {
    const val MAX_SIZE = 10

    fun <T> canEnqueue(currentSize: Int, maxSize: Int = MAX_SIZE): Boolean = currentSize < maxSize

    fun <T> enqueue(queue: MutableList<T>, item: T, maxSize: Int = MAX_SIZE): Boolean {
        if (queue.size >= maxSize) return false
        queue.add(item)
        return true
    }

    fun <T> dequeueIfReady(
        queue: MutableList<T>,
        isBusy: Boolean,
        wasStoppedByUser: Boolean,
        isSameContext: Boolean = true,
    ): T? {
        if (isBusy || wasStoppedByUser || !isSameContext || queue.isEmpty()) return null
        return queue.removeAt(0)
    }

    fun compactDisplayLabel(text: String, fallback: String, maxChars: Int = 34): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return fallback
        return if (clean.length <= maxChars) clean else clean.take(maxChars - 1).trimEnd() + "…"
    }
}
