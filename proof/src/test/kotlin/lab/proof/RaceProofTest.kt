package lab.proof

import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer
import org.jetbrains.lincheck.Lincheck
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread

@Tag("race-proof")
class RaceProofTest {
    companion object {
        /** First interleaving that violated the sequential statistics. */
        @Volatile
        var firstTrace: String? = null
    }

    @Test
    fun checkTarget() {
        val target = requireNotNull(System.getProperty("kfd.target"))
        require(target in setOf("given", "fixed")) { "Unknown target: $target" }
        val failures = (1..100).count { defectReproduced(target) }
        println("RACE-PROOF: $failures/100 runs failed on $target/")
        assertEquals(0, failures, "Counterexample found")
    }

    /**
     * Returns true when Lincheck produced a schedule that makes our statistics
     * assertion fail (i.e. the race was observed). Returns false when the
     * concurrent run matched the sequential expectation.
     *
     * Setup errors, instrument timeouts and unrelated exceptions propagate.
     */
    private fun defectReproduced(target: String): Boolean {
        return try {
            Lincheck.runConcurrentTest {
                val indexer: Any = when (target) {
                    "given" -> GivenIndexer()
                    "fixed" -> FixedIndexer()
                    else -> error("Unknown target: $target")
                }
                val record: (String, Int) -> Unit = when (target) {
                    "given" -> { path, lines -> (indexer as GivenIndexer).record(path, lines) }
                    "fixed" -> { path, lines -> (indexer as FixedIndexer).record(path, lines) }
                    else -> error("Unknown target: $target")
                }
                val snapshot: () -> Pair<Long, Map<String, Int>> = when (target) {
                    "given" -> {
                        {
                            val s = (indexer as GivenIndexer).snapshot()
                            s.totalLines to s.filesByExtension
                        }
                    }
                    "fixed" -> {
                        {
                            val s = (indexer as FixedIndexer).snapshot()
                            s.totalLines to s.filesByExtension
                        }
                    }
                    else -> error("Unknown target: $target")
                }

                val t1 = thread { record("A.kt", 3) }
                val t2 = thread { record("B.kt", 5) }
                t1.join()
                t2.join()

                val (totalLines, filesByExtension) = snapshot()
                val expectedLines = 8L
                val expectedFiles = mapOf("kt" to 2)
                check(totalLines == expectedLines && filesByExtension == expectedFiles) {
                    "Stats mismatch: expected totalLines=$expectedLines, files=$expectedFiles; " +
                        "got totalLines=$totalLines, files=$filesByExtension"
                }
            }
            false
        } catch (e: AssertionError) {
            val msg = e.message ?: e.toString()
            // Accept only failures that come from our statistics check.
            if (msg.contains("Stats mismatch") ||
                (msg.contains("totalLines") && msg.contains("expected"))
            ) {
                if (firstTrace == null) {
                    firstTrace = msg
                    // Also print so it appears in the raceProof console output.
                    System.err.println("=== FIRST RACE TRACE ===")
                    System.err.println(msg)
                    System.err.println("=== END FIRST RACE TRACE ===")
                }
                true
            } else {
                // Configuration / tool / unrelated assertion → abort the whole run.
                throw e
            }
        }
    }
}
