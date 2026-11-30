package com.qing.hachimi.desktop.experiment

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.File
import java.io.PrintStream
import java.net.URI
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

data class ExperimentRunConfig(
    val songs: List<Long>,
    val audioDir: File,
    val eventsFile: File,
    val summaryFile: File,
    val label: String?,
    val quality: String,
    val intervalMs: Long,
    val maxConsecutive460: Int,
    val stopOnLoginRequired: Boolean,
    val downloadConcurrency: Int = 3,
)

data class RunResult(
    val summary: ExperimentSummary,
    val records: List<SongRecord>,
)

/**
 * 串行取链 + 最多 3 个 CDN 单流下载。
 *
 * 暂停语义：连续 N 次 -460 时整体停止取链，等在途下载收尾后写 summary；
 * summary.pauseDurationMs 是从暂停决定到本次运行结束的时间。CLI 一次运行最多暂停一次，
 * 续跑靠重新执行剩余 songId（本工具不做恢复）。
 */
class ExperimentRunner(
    private val config: ExperimentRunConfig,
    private val fetcher: LinkFetcher,
    private val downloader: SongDownloader,
    private val journal: ExperimentJournal,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleeper: (Long) -> Unit = { if (it > 0) Thread.sleep(it) },
    private val out: PrintStream = System.out,
) {

    fun run(): RunResult {
        val startedAtMillis = clock()
        val records = CopyOnWriteArrayList<SongRecord>()
        val policy = StopPolicy(config.maxConsecutive460, config.stopOnLoginRequired)
        var stopDecision: StopDecision? = null
        var pauseStartedAt: Long? = null
        var attempted = 0

        runBlocking {
            coroutineScope {
                val semaphore = Semaphore(config.downloadConcurrency)
                val jobs = mutableListOf<Job>()
                var nextFetchAt = startedAtMillis

                for ((index, songId) in config.songs.withIndex()) {
                    if (stopDecision != null) break

                    val waitMs = nextFetchAt - clock()
                    if (waitMs > 0) sleeper(waitMs)

                    // 先拿到下载槽再取链：最多 3 个「取链 + 下载」在途，
                    // 不会把下载链接提前取出来排队等下载，避免链接过期。
                    semaphore.acquire()
                    val seq = index + 1
                    val fetchStartedAt = clock()
                    nextFetchAt = fetchStartedAt + config.intervalMs
                    val outcome = try {
                        fetchSafely(songId, fetchStartedAt)
                    } catch (t: Throwable) {
                        semaphore.release()
                        throw t
                    }
                    attempted++

                    val fetchCategory = FailureCategories.forFetch(outcome)
                    val baseRecord = SongRecord(
                        seq = seq,
                        songId = songId,
                        label = config.label,
                        quality = config.quality,
                        startedAt = Instant.ofEpochMilli(fetchStartedAt).toString(),
                        fetchMs = outcome.elapsedMs,
                        code = outcome.code,
                        dataCode = outcome.dataCode,
                        is460 = outcome.is460,
                        urlHost = hostOf(outcome.url),
                        downloadStatus = "not_attempted",
                        failureCategory = fetchCategory,
                        failureReason = failureReasonOf(outcome),
                        totalMs = outcome.elapsedMs,
                    )

                    val url = outcome.url
                    if (url == null) {
                        try {
                            records += baseRecord
                            journal.write(baseRecord)
                            printRecord(baseRecord, config.songs.size)
                        } finally {
                            semaphore.release()
                        }
                    } else {
                        jobs += launch(Dispatchers.IO) {
                            try {
                                val download = downloader.download(songId, url, config.audioDir)
                                val record = baseRecord.copy(
                                    downloadStatus = if (download.ok) "ok" else "failed",
                                    downloadHttpCode = download.httpCode,
                                    downloadBytes = download.bytes,
                                    downloadMs = download.elapsedMs,
                                    file = download.file?.absolutePath,
                                    failureCategory = if (download.ok) null else download.category,
                                    failureReason = if (download.ok) null else download.error,
                                    totalMs = clock() - fetchStartedAt,
                                )
                                records += record
                                journal.write(record)
                                printRecord(record, config.songs.size)
                            } finally {
                                semaphore.release()
                            }
                        }
                    }

                    val decision = policy.evaluate(outcome)
                    if (decision != null) {
                        stopDecision = decision
                        if (decision == StopDecision.CONSECUTIVE_RISK_CONTROL) {
                            pauseStartedAt = clock()
                            out.println(
                                "PAUSED: 连续 ${config.maxConsecutive460} 次 -460，" +
                                    "剩余 ${config.songs.size - attempted} 首未取链"
                            )
                        } else {
                            out.println(
                                "STOPPED: 接口要求重新登录/账号异常，" +
                                    "剩余 ${config.songs.size - attempted} 首未取链"
                            )
                        }
                    }
                }

                jobs.joinAll()
            }
        }

        val pauseDurationMs = pauseStartedAt?.let { (clock() - it).coerceAtLeast(0) } ?: 0L
        val finishedAtMillis = clock()
        val summary = ExperimentSummaryCalculator.compute(
            records = records.toList(),
            plannedTotal = config.songs.size,
            label = config.label,
            quality = config.quality,
            startedAt = Instant.ofEpochMilli(startedAtMillis).toString(),
            finishedAt = Instant.ofEpochMilli(finishedAtMillis).toString(),
            totalDurationMs = finishedAtMillis - startedAtMillis,
            pauseCount = if (stopDecision == StopDecision.CONSECUTIVE_RISK_CONTROL) 1 else 0,
            pauseDurationMs = pauseDurationMs,
            stopReason = stopDecision?.wire ?: "completed",
        )
        SummaryWriter.write(config.summaryFile, summary)
        out.println(
            "完成：total=${summary.total} attempted=${summary.attempted} ok=${summary.succeeded} " +
                "failed=${summary.failed} -460=${summary.riskControlCount} remaining=${summary.remaining} " +
                "stop=${summary.stopReason}"
        )
        out.println("summary: ${config.summaryFile.absolutePath}")
        out.println("events: ${config.eventsFile.absolutePath}")
        return RunResult(summary, records.toList())
    }

    private suspend fun fetchSafely(songId: Long, startedAt: Long): FetchOutcome = try {
        withContext(Dispatchers.IO) { fetcher.fetch(songId) }
    } catch (e: Exception) {
        FetchOutcome(
            code = null,
            dataCode = null,
            url = null,
            message = "",
            error = e.message ?: e.javaClass.simpleName,
            startedAtMillis = startedAt,
            elapsedMs = (clock() - startedAt).coerceAtLeast(0),
        )
    }

    private fun failureReasonOf(outcome: FetchOutcome): String? {
        val text = outcome.message.ifBlank { outcome.error ?: "" }
        return text.take(500).ifBlank { null }
    }

    private fun hostOf(url: String?): String? = url?.let {
        runCatching { URI(it).host }.getOrNull()
    }

    private fun printRecord(record: SongRecord, total: Int) {
        val fetchPart = "fetch=${record.code ?: "-"}/${record.dataCode ?: "-"} ${record.fetchMs}ms"
        val flag = if (record.is460) " RISK-460" else ""
        val downloadPart = when (record.downloadStatus) {
            "ok" -> "dl=ok ${record.downloadBytes ?: 0}B ${record.downloadMs ?: 0}ms"
            "failed" -> "dl=failed ${record.failureCategory ?: ""} ${record.failureReason ?: ""}"
            else -> "dl=not_attempted ${record.failureCategory ?: ""}"
        }
        out.println("[${record.seq}/$total] ${record.songId} $fetchPart$flag $downloadPart")
    }
}
