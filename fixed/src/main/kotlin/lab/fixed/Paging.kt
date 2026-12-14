package lab.fixed

import kotlinx.coroutines.CompletableDeferred

data class FileEntry(val path: String, val lines: Int)
data class Page(val entries: List<FileEntry>, val next: Int?)

interface PageClient {
    suspend fun loadPage(number: Int): Page
}

val DEFAULT_PAGES: Map<Int, Page> = mapOf(
    1 to Page(listOf(FileEntry("README.md", 30), FileEntry("src/Main.kt", 12)), 2),
    2 to Page(listOf(FileEntry("src/Parser.kt", 7), FileEntry("logo.svg", 40), FileEntry("src/Report.kt", 5)), 3),
    3 to Page(listOf(FileEntry("src/Cache.kt", 9), FileEntry("notes.txt", 4)), null),
)

/** Управляемый клиент: журнал запросов, сбой и ожидание на выбранной странице. */
class FakePageClient(private val pages: Map<Int, Page> = DEFAULT_PAGES) : PageClient {
    val requestedPages = mutableListOf<Int>()
    @Volatile var failOnPage: Int? = null
    @Volatile var gate: CompletableDeferred<Unit>? = null
    @Volatile var gatePage: Int = 2
    @Volatile var requested: CompletableDeferred<Unit> = CompletableDeferred()

    override suspend fun loadPage(number: Int): Page {
        requestedPages.add(number)
        if (number == failOnPage) throw java.io.IOException("page $number failed")
        val g = gate
        if (g != null && number == gatePage) {
            requested.complete(Unit)
            g.await()
        }
        return pages.getValue(number)
    }
}
