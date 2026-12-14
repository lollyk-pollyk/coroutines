package lab.proof

import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread
import kotlin.system.measureTimeMillis

/**
 * Measures wall-clock time of concurrent indexing for given/ and fixed/.
 * Input is built once outside the measured region.
 *
 * Run with:
 *   ./gradlew :proof:test --tests lab.proof.ThroughputTest
 * or the dedicated task if registered.
 */
@Tag("benchmark")
class ThroughputTest {

    @Test
    fun measureThroughput() {
        val parts = makeInput()
        require(parts.size == THREADS)
        require(parts.sumOf { it.size } == FILES)

        // Sequential reference for correctness.
        val sequential = sequentialStats(parts)
        println("Sequential reference: totalLines=${sequential.first}, files=${sequential.second}")

        // Correctness of fixed/ before timing.
        val fixedCheck = runIndexer(FixedIndexer(), parts, THREADS)
        assertEquals(sequential.first, fixedCheck.first, "fixed totalLines")
        assertEquals(sequential.second, fixedCheck.second, "fixed filesByExtension")

        // Warm-up
        repeat(3) {
            runIndexer(GivenIndexer(), parts, THREADS)
            runIndexer(FixedIndexer(), parts, THREADS)
            runIndexer(FixedIndexer(), parts, 1)
        }

        fun median(times: List<Long>): Long = times.sorted()[times.size / 2]

        val given8 = (1..5).map {
            measureTimeMillis { runIndexer(GivenIndexer(), parts, THREADS) }
        }
        val fixed8 = (1..5).map {
            measureTimeMillis { runIndexer(FixedIndexer(), parts, THREADS) }
        }
        val fixed1 = (1..5).map {
            measureTimeMillis { runIndexer(FixedIndexer(), parts, 1) }
        }

        val medGiven8 = median(given8)
        val medFixed8 = median(fixed8)
        val medFixed1 = median(fixed1)

        val deltaPct = (medFixed8 - medGiven8).toDouble() / medGiven8 * 100.0
        val scale = medFixed1.toDouble() / medFixed8

        val processors = Runtime.getRuntime().availableProcessors()

        println(
            """
            |Условия: availableProcessors=$processors, OS=${System.getProperty("os.name")}, JDK=${System.getProperty("java.version")}.
            |Вход: $FILES элементов, SEED=$SEED; генерация вне замера.
            |Прогрев: 3 запуска; далее 5 измерений, мс:
            |
            |given/, 8 потоков: ${given8.joinToString(" ")}; медиана $medGiven8
            |fixed/, 8 потоков: ${fixed8.joinToString(" ")}; медиана $medFixed8
            |
            |Изменение времени: ($medFixed8 − $medGiven8) / $medGiven8 × 100% ≈ ${"%.1f".format(deltaPct)}%.
            |fixed/, 1 поток: ${fixed1.joinToString(" ")}; медиана $medFixed1
            |Масштабирование fixed/: t_1 / t_8 = ${"%.2f".format(scale)}.
            """.trimMargin()
        )
    }

    private fun sequentialStats(parts: List<List<Pair<String, Int>>>): Pair<Long, Map<String, Int>> {
        var total = 0L
        val map = mutableMapOf<String, Int>()
        for (chunk in parts) {
            for ((path, lines) in chunk) {
                total += lines
                val ext = path.substringAfterLast('.')
                map[ext] = map.getOrDefault(ext, 0) + 1
            }
        }
        return total to map
    }

    private fun runIndexer(
        indexer: Any,
        parts: List<List<Pair<String, Int>>>,
        threads: Int
    ): Pair<Long, Map<String, Int>> {
        require(threads == 1 || threads == THREADS)
        val workers = if (threads == 1) {
            listOf(
                thread {
                    val all = parts.flatten()
                    when (indexer) {
                        is GivenIndexer -> all.forEach { (p, l) -> indexer.record(p, l) }
                        is FixedIndexer -> all.forEach { (p, l) -> indexer.record(p, l) }
                    }
                }
            )
        } else {
            parts.map { chunk ->
                thread {
                    when (indexer) {
                        is GivenIndexer -> chunk.forEach { (p, l) -> indexer.record(p, l) }
                        is FixedIndexer -> chunk.forEach { (p, l) -> indexer.record(p, l) }
                    }
                }
            }
        }
        workers.forEach { it.join() }
        return when (indexer) {
            is GivenIndexer -> {
                val s = indexer.snapshot()
                s.totalLines to s.filesByExtension
            }
            is FixedIndexer -> {
                val s = indexer.snapshot()
                s.totalLines to s.filesByExtension
            }
            else -> error("unknown indexer")
        }
    }
}
