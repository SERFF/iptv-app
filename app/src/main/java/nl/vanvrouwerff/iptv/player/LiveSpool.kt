package nl.vanvrouwerff.iptv.player

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * First in, first out, on disk: one thread writes what a paused broadcast goes on sending, another
 * reads it later. Never holds more than [maxBytes]; what has been read is deleted right away.
 */
class LiveSpool(private val dir: File, private val maxBytes: Long, private val chunkBytes: Int = 8 * 1024 * 1024) {

    private class Chunk(val path: File) {
        val file = RandomAccessFile(path, "rw")
        var written = 0
        var read = 0

        fun delete() {
            runCatching { file.close() }
            path.delete()
        }
    }

    private val lock = Object()
    private val chunks = ArrayDeque<Chunk>()
    private var stored = 0L
    private var nextName = 0
    private var ended = false
    private var failure: IOException? = null
    private var closed = false

    /** Adds [length] bytes, waiting while it is full. False once nobody will read them any more. */
    fun write(buffer: ByteArray, length: Int): Boolean {
        var done = 0
        while (done < length) synchronized(lock) {
            while (!closed && !ended && stored >= maxBytes) lock.wait()
            if (closed || ended) return false
            val chunk = chunks.lastOrNull()?.takeIf { it.written < chunkBytes } ?: newChunk()
            val n = minOf(length - done, chunkBytes - chunk.written, (maxBytes - stored).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            chunk.file.seek(chunk.written.toLong())
            chunk.file.write(buffer, done, n)
            chunk.written += n
            stored += n
            done += n
            lock.notifyAll()
        }
        return true
    }

    /** No more will come. What is stored can still be read; after that [cause] is thrown, if any. */
    fun end(cause: IOException? = null): Unit = synchronized(lock) {
        if (ended) return
        ended = true
        failure = cause
        lock.notifyAll()
    }

    /** Waits for data. -1 at the end. */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int = synchronized(lock) {
        while (stored == 0L && !ended && !closed) lock.wait()
        if (closed) throw IOException("closed")
        if (stored == 0L) {
            failure?.let { throw it }
            return -1
        }
        val chunk = chunks.first()
        val n = minOf(length, chunk.written - chunk.read)
        chunk.file.seek(chunk.read.toLong())
        chunk.file.readFully(buffer, offset, n)
        chunk.read += n
        stored -= n
        if (chunk.read == chunk.written) {
            if (chunk.written == chunkBytes) {
                chunks.removeFirst().delete()
            } else {
                // Everything read: start this file from the beginning again.
                chunk.read = 0
                chunk.written = 0
            }
        }
        lock.notifyAll()
        n
    }

    fun close(): Unit = synchronized(lock) {
        closed = true
        chunks.forEach { it.delete() }
        chunks.clear()
        stored = 0L
        lock.notifyAll()
    }

    private fun newChunk(): Chunk {
        dir.mkdirs()
        return Chunk(File(dir, "${System.identityHashCode(this)}-${nextName++}")).also(chunks::addLast)
    }
}
