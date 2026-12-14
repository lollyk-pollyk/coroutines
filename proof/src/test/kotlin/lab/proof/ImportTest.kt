package lab.proof

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import lab.fixed.*
import org.junit.Assert.*
import org.junit.Test

class ImportTest {
    private fun done(r: ImportRun) = r.progress.value

    @Test fun coldFlow() = runBlocking {
        val c = FakePageClient()
        val flow = fileEntries(c)
        assertEquals(emptyList<Int>(), c.requestedPages)
        flow.first(); flow.first()
        assertEquals(listOf(1, 1), c.requestedPages)
    }

    @Test fun loadPageTwo() = runBlocking {
        val c = FakePageClient()
        val p = c.loadPage(2)
        assertEquals(3, p.next)
        assertEquals(listOf(7, 40, 5), p.entries.map { it.lines })
        assertEquals(listOf(2), c.requestedPages)
    }

    @Test fun ktLimit3() = runBlocking {
        val c = FakePageClient(); val r = ImportRun(c, "kt", 3)
        r.run()
        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), done(r))
        assertEquals(listOf(1, 2), c.requestedPages)
    }

    @Test fun javaLimit3() = runBlocking {
        val c = FakePageClient(); val r = ImportRun(c, "java", 3)
        r.run()
        assertEquals(ImportProgress(ImportStatus.DONE, 0, 0), done(r))
        assertEquals(listOf(1, 2, 3), c.requestedPages)
    }

    @Test fun lateObserver() = runBlocking {
        val c = FakePageClient().apply { gate = CompletableDeferred() }
        val r = ImportRun(c, "kt", 3)
        val job = r.start(this)
        c.requested.await()
        assertEquals(ImportProgress(ImportStatus.RUNNING, 1, 12), r.progress.first())
        c.gate!!.complete(Unit)
        job.join()
        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), done(r))
        assertEquals(listOf(1, 2), c.requestedPages)
    }

    @Test fun pageError() = runBlocking {
        val c = FakePageClient().apply { failOnPage = 2 }
        val r = ImportRun(c, "kt", 3)
        r.start(this).join()
        assertEquals(ImportProgress(ImportStatus.ERROR, 1, 12, 2), done(r))
        assertEquals(listOf(1, 2), c.requestedPages)
    }

    @Test fun cancel() = runBlocking {
        val c = FakePageClient().apply { gate = CompletableDeferred() }
        val r = ImportRun(c, "kt", 3)
        val job = r.start(this)
        c.requested.await()
        job.cancelAndJoin()
        assertEquals(ImportProgress(ImportStatus.CANCELLED, 1, 12), done(r))
        assertEquals(listOf(1, 2), c.requestedPages)
        assertTrue(job.isCancelled)
    }

    @Test fun resumeAfterError() = runBlocking {
        val c = FakePageClient().apply { failOnPage = 2 }
        val r = ImportRun(c, "kt", 3)
        r.start(this).join()
        c.failOnPage = null
        r.resume(this).join()
        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), done(r))
        assertEquals(listOf(1, 2, 2), c.requestedPages)
    }

    @Test fun restartAfterInterruption() = runBlocking {
        val c = FakePageClient().apply { failOnPage = 2 }
        val r = ImportRun(c, "kt", 3)
        r.start(this).join()
        c.failOnPage = null
        val r2 = r.restart()
        assertEquals(ImportProgress(), r2.progress.value)
        r2.start(this).join()
        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), done(r2))
        assertEquals(listOf(1, 2, 1, 2), c.requestedPages)
    }

    @Test fun fewerThanLimit() = runBlocking {
        val pages = mapOf(
            1 to Page(listOf(FileEntry("a.kt", 3), FileEntry("x.txt", 1)), 2),
            2 to Page(listOf(FileEntry("b.kt", 4)), 3),
            3 to Page(listOf(FileEntry("c.md", 2)), null),
        )
        val expectedLines = 3 + 4
        val c = FakePageClient(pages); val r = ImportRun(c, "kt", 3)
        r.run()
        assertEquals(ImportProgress(ImportStatus.DONE, 2, expectedLines), done(r))
        assertEquals(pages.keys.toList(), c.requestedPages)
    }
}
