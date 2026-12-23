package com.nuvio.tv.livetv.data

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Reads on a thread of its own while the calling thread stores what's been read, instead of the
 * two taking turns. The storing stays on the calling thread because a database transaction
 * belongs to the thread that opened it.
 */
internal object ReadAhead {
    private object End
    private class Stopped : RuntimeException(null, null, false, false)

    /**
     * [read] hands over items in order; [store] gets each one here, in the same order. At most
     * [waiting] items are held in between, so a slow store holds the reading up rather than
     * filling the memory. Returns what [read] returned, once everything is stored. A failure on
     * either side ends both and is thrown here; the reading thread is always finished by then.
     * [prepareThread] runs first on the reading thread (its priority).
     */
    fun <T : Any, R> run(waiting: Int, prepareThread: () -> Unit = {}, read: (hand: (T) -> Unit) -> R, store: (T) -> Unit): R {
        val queue = ArrayBlockingQueue<Any>(waiting)
        val stopped = java.util.concurrent.atomic.AtomicBoolean(false)
        fun put(item: Any) {
            do { if (stopped.get()) throw Stopped() } while (!queue.offer(item, 100, TimeUnit.MILLISECONDS))
        }
        var result: Result<R>? = null
        val reader = Thread({
            result = runCatching { prepareThread(); read { put(it) } }
            runCatching { put(End) }
        }, "guide-read").apply { isDaemon = true }
        reader.start()
        try {
            while (true) {
                val item = queue.take()
                if (item === End) break
                @Suppress("UNCHECKED_CAST")
                store(item as T)
            }
        } finally {
            stopped.set(true)
            reader.join()
        }
        return result!!.getOrThrow()
    }
}
