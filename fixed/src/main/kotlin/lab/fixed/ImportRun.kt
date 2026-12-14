package lab.fixed

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

enum class ImportStatus { IDLE, RUNNING, DONE, ERROR, CANCELLED }

data class ImportProgress(
    val status: ImportStatus = ImportStatus.IDLE,
    val files: Int = 0,
    val lines: Int = 0,
    val failedPage: Int? = null,
)

/** Холодный поток: ничего не грузит до collect, страницы читаются последовательно. */
fun fileEntries(client: PageClient, startPage: Int = 1, onRequest: (Int) -> Unit = {}): Flow<FileEntry> = flow {
    var page: Int? = startPage
    while (page != null) {
        onRequest(page)
        val p = client.loadPage(page)
        for (e in p.entries) emit(e)
        page = p.next
    }
}

class ImportRun(
    private val client: PageClient,
    val extension: String,
    val limit: Int,
) {
    init { require(limit > 0) { "limit must be positive" } }

    private val indexer = Indexer()
    private val _progress = MutableStateFlow(ImportProgress())
    val progress: StateFlow<ImportProgress> = _progress.asStateFlow()
    private var currentPage = 1

    /** Запуск в переданном scope; для остановки вызовите cancel() у Job. */
    fun start(scope: CoroutineScope): Job = scope.launch { run() }

    /** «Продолжить» после ошибки: тот же индексатор и прогресс, начинаем с сбойной страницы. */
    fun resume(scope: CoroutineScope): Job {
        val page = _progress.value.failedPage ?: 1
        return scope.launch { run(page) }
    }

    /** «Начать заново»: новый импорт с пустым индексатором. */
    fun restart(): ImportRun = ImportRun(client, extension, limit)

    suspend fun run(startPage: Int = 1) {
        _progress.update { it.copy(status = ImportStatus.RUNNING, failedPage = null) }
        try {
            val remaining = limit - indexer.totals().first
            if (remaining > 0) {
                fileEntries(client, startPage) { currentPage = it }
                    .filter { it.path.substringAfterLast('/').substringAfterLast('.', "") == extension }
                    .take(remaining)
                    .collect { e ->
                        indexer.record(e.path, e.lines)
                        val (f, l) = indexer.totals()
                        _progress.update { it.copy(files = f, lines = l) }
                    }
            }
            _progress.update { it.copy(status = ImportStatus.DONE) }
        } catch (e: CancellationException) {
            _progress.update { it.copy(status = ImportStatus.CANCELLED) }
            throw e
        } catch (e: Exception) {
            _progress.update { it.copy(status = ImportStatus.ERROR, failedPage = currentPage) }
        }
    }
}


private fun Indexer.totals(): Pair<Int, Int> {
    val s = snapshot()
    return s.filesByExtension.values.sum() to s.totalLines.toInt()
}