package com.arcflow.archiver.engine

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Lock-free reusable byte buffer pool that dramatically reduces GC pressure
 * during multi-threaded archive extraction, compression, and hashing.
 */
object BufferPool {
    private const val MAX_BUFFERS_PER_BUCKET = 12
    private val buckets = ConcurrentHashMap<Int, ConcurrentLinkedQueue<ByteArray>>()

    fun acquire(size: Int): ByteArray {
        val normalized = size.coerceIn(16 * 1024, 2 * 1024 * 1024)
        val queue = buckets[normalized]
        return queue?.poll() ?: ByteArray(normalized)
    }

    fun release(buffer: ByteArray) {
        val queue = buckets.computeIfAbsent(buffer.size) { ConcurrentLinkedQueue() }
        if (queue.size < MAX_BUFFERS_PER_BUCKET) {
            queue.offer(buffer)
        }
    }

    inline fun <R> use(size: Int, block: (ByteArray) -> R): R {
        val buffer = acquire(size)
        return try {
            block(buffer)
        } finally {
            release(buffer)
        }
    }
}
