package lab.fixed

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class Stats(val totalLines: Long, val filesByExtension: Map<String, Int>)

class Indexer {
    private val totalLines = AtomicLong(0)
    private val filesByExtension = ConcurrentHashMap<String, Int>()

    fun record(path: String, lines: Int) {
        totalLines.addAndGet(lines.toLong())
        val extension = path.substringAfterLast('.')
        filesByExtension.merge(extension, 1, Int::plus)
    }

    fun snapshot(): Stats = Stats(totalLines.get(), filesByExtension.toMap())
}
