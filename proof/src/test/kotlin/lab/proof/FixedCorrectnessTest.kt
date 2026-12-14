package lab.proof

import lab.fixed.Indexer as FixedIndexer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Ordinary (non-Lincheck) test: fixed indexer on multi-extension data
 * must match a sequential reference for both total lines and extension counts.
 */
class FixedCorrectnessTest {
    @Test
    fun multiExtensionMatchesSequential() {
        val data = listOf(
            "a.kt" to 10,
            "b.java" to 20,
            "c.kt" to 5,
            "d.md" to 3,
            "e.java" to 7,
            "f.kts" to 1,
        )
        val expectedLines = data.sumOf { it.second.toLong() }
        val expectedFiles = data
            .groupingBy { it.first.substringAfterLast('.') }
            .eachCount()

        val indexer = FixedIndexer()
        data.forEach { (path, lines) -> indexer.record(path, lines) }
        val stats = indexer.snapshot()

        assertEquals(expectedLines, stats.totalLines)
        assertEquals(expectedFiles, stats.filesByExtension)
    }
}
