package com.qing.hachimi.desktop.experiment

import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.data.api.SongApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.serialization.decodeFromString
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * 离线自检：不访问网络，不读写真实账号数据。
 * 覆盖参数、输入文件、JSONL、summary、停止条件、core 调用链与下载并发上限。
 */
object ExperimentSelfTest {

    fun run(out: PrintStream = System.out): Int {
        val checks = Checker(out)

        checks.check("参数：默认值") {
            val args = ExperimentArgs.parse(arrayOf("--experiment", "--self-test"))
            assertEquals(1_000L, args.intervalMs, "intervalMs")
            assertEquals(3, args.maxConsecutive460, "maxConsecutive460")
            assertEquals(true, args.selfTest, "selfTest")
        }

        checks.check("参数：缺少必需项") {
            expectUsage { ExperimentArgs.parse(arrayOf("--experiment")) }
            expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--songs", "s.txt")) }
        }

        checks.check("参数：完整解析") {
            val args = ExperimentArgs.parse(
                arrayOf(
                    "--experiment", "--songs", "songs.txt", "--cookies", "cookies.json",
                    "--out", "out", "--interval-ms", "250", "--limit", "7", "--label", "A",
                    "--max-consecutive-460", "5", "--dry-run",
                )
            )
            assertEquals(250L, args.intervalMs, "intervalMs")
            assertEquals(7, args.limit, "limit")
            assertEquals("A", args.label, "label")
            assertEquals(5, args.maxConsecutive460, "maxConsecutive460")
            assertEquals(true, args.dryRun, "dryRun")
        }

        checks.check("参数：非法数值") {
            expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--interval-ms", "-1")) }
            expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--limit", "0")) }
            expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--max-consecutive-460", "x")) }
            expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--nope")) }
        }

        checks.check("输入：歌曲清单") {
            withTempDir { dir ->
                val file = File(dir, "songs.txt")
                file.writeText("# 注释\n\n123\n456\n", Charsets.UTF_8)
                assertEquals(listOf(123L, 456L), SongListFile.read(file), "songs")
                file.writeText("123\nabc\n", Charsets.UTF_8)
                expectIllegal { SongListFile.read(file) }
                file.writeText("0\n", Charsets.UTF_8)
                expectIllegal { SongListFile.read(file) }
            }
        }

        checks.check("输入：cookies JSON") {
            withTempDir { dir ->
                val file = File(dir, "cookies.json")
                file.writeText("""{"MUSIC_U":"abc","__csrf":"def"}""", Charsets.UTF_8)
                val cookies = CookieFile.read(file)
                assertEquals("abc", cookies["MUSIC_U"], "MUSIC_U")
                assertEquals(2, cookies.size, "size")
                file.writeText("""["not","object"]""", Charsets.UTF_8)
                expectIllegal { CookieFile.read(file) }
            }
        }

        checks.check("日志：每行立即落盘") {
            withTempDir { dir ->
                val file = File(dir, "events.jsonl")
                val journal = ExperimentJournal(file)
                journal.write(sampleRecord(1, ok = true))
                journal.write(sampleRecord(2, ok = false))
                val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
                assertEquals(2, lines.size, "flush 前的行数")
                val parsed = Json.decodeFromString<SongRecord>(lines[0])
                assertEquals(1, parsed.seq, "seq")
                assertEquals(2, journal.readAll().size, "readAll")
                journal.close()
                assertEquals(2, file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }.size, "close 后行数")
            }
        }

        checks.check("summary：计数与分类") {
            val records = listOf(
                sampleRecord(1, ok = true),
                sampleRecord(2, ok = false, is460 = true, category = FailureCategories.RISK_CONTROL),
                sampleRecord(3, ok = false, category = FailureCategories.DOWNLOAD_HTTP),
            )
            val summary = ExperimentSummaryCalculator.compute(
                records = records,
                plannedTotal = 5,
                label = "A",
                quality = ExperimentArgs.QUALITY,
                startedAt = "start",
                finishedAt = "finish",
                totalDurationMs = 10,
                pauseCount = 1,
                pauseDurationMs = 5,
                stopReason = StopDecision.CONSECUTIVE_RISK_CONTROL.wire,
            )
            assertEquals(5, summary.total, "total")
            assertEquals(3, summary.attempted, "attempted")
            assertEquals(1, summary.succeeded, "succeeded")
            assertEquals(2, summary.failed, "failed")
            assertEquals(1, summary.riskControlCount, "riskControlCount")
            assertEquals(2, summary.firstRiskControlSeq, "firstRiskControlSeq")
            assertEquals(2, summary.remaining, "remaining")
            assertEquals(
                mapOf(FailureCategories.RISK_CONTROL to 1, FailureCategories.DOWNLOAD_HTTP to 1),
                summary.failureCounts,
                "failureCounts",
            )
        }

        checks.check("停止条件：连续 -460 与重新登录") {
            val risk = FetchOutcome(-460, -460, null, "风控", null, 0, 1)
            val ok = FetchOutcome(200, 200, "https://cdn/1.flac", "", null, 0, 1)
            val login = FetchOutcome(301, 301, null, "账号异常，请重新登录", null, 0, 1)

            val policy = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = false)
            assertEquals(null, policy.evaluate(risk), "1 次 -460 不应停")
            assertEquals(null, policy.evaluate(risk), "2 次 -460 不应停")
            assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL, policy.evaluate(risk), "3 次 -460 应停")

            val reset = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = false)
            reset.evaluate(risk)
            reset.evaluate(risk)
            reset.evaluate(ok)
            assertEquals(null, reset.evaluate(risk), "非 -460 应清零")
            assertEquals(null, reset.evaluate(risk), "清零后 2 次不应停")
            assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL, reset.evaluate(risk), "清零后 3 次应停")

            val anonymous = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = false)
            assertEquals(null, anonymous.evaluate(login), "未登录跑不应因登录文案停")
            val loggedIn = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = true)
            assertEquals(StopDecision.LOGIN_REQUIRED, loggedIn.evaluate(login), "带 cookies 应停")
        }

        checks.check("runner：-460 暂停并报告剩余") {
            withTempDir { dir ->
                val outcomes = listOf(
                    okOutcome(1),
                    riskOutcome(2),
                    riskOutcome(3),
                    riskOutcome(4),
                    okOutcome(5),
                )
                val fetched = AtomicInteger(0)
                val config = runnerConfig(dir, songs = listOf(1L, 2L, 3L, 4L, 5L))
                val journal = ExperimentJournal(config.eventsFile)
                val result = try {
                    ExperimentRunner(
                        config = config,
                        fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                        downloader = okDownloader(),
                        journal = journal,
                        sleeper = {},
                        out = PrintStream(ByteArrayOutputStream()),
                    ).run()
                } finally {
                    journal.close()
                }
                assertEquals(4, result.summary.attempted, "attempted")
                assertEquals(1, result.summary.remaining, "remaining")
                assertEquals(3, result.summary.riskControlCount, "riskControlCount")
                assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL.wire, result.summary.stopReason, "stopReason")
                assertEquals(1, result.summary.pauseCount, "pauseCount")
                assertEquals(4, config.eventsFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() }.size, "JSONL 行数")
                assertEquals(true, config.summaryFile.isFile, "summary.json 存在")
            }
        }

        checks.check("runner：要求重新登录立即停") {
            withTempDir { dir ->
                val outcomes = listOf(
                    okOutcome(1),
                    FetchOutcome(301, 301, null, "账号异常，请重新登录", null, 0, 1),
                    okOutcome(3),
                )
                val fetched = AtomicInteger(0)
                val config = runnerConfig(
                    dir,
                    songs = listOf(1L, 2L, 3L),
                    stopOnLoginRequired = true,
                )
                val journal = ExperimentJournal(config.eventsFile)
                val result = try {
                    ExperimentRunner(
                        config = config,
                        fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                        downloader = okDownloader(),
                        journal = journal,
                        sleeper = {},
                        out = PrintStream(ByteArrayOutputStream()),
                    ).run()
                } finally {
                    journal.close()
                }
                assertEquals(2, result.summary.attempted, "attempted")
                assertEquals(1, result.summary.remaining, "remaining")
                assertEquals(StopDecision.LOGIN_REQUIRED.wire, result.summary.stopReason, "stopReason")
                assertEquals(0, result.summary.pauseCount, "pauseCount")
            }
        }

        checks.check("runner：CDN 下载并发 <= 3") {
            withTempDir { dir ->
                val songs = (1L..5L).toList()
                val outcomes = songs.map { okOutcome(it) }
                val fetched = AtomicInteger(0)
                val concurrent = AtomicInteger(0)
                val maxConcurrent = AtomicInteger(0)
                val config = runnerConfig(dir, songs = songs)
                val journal = ExperimentJournal(config.eventsFile)
                val result = try {
                    ExperimentRunner(
                        config = config,
                        fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                        downloader = SongDownloader { songId, url, audioDir ->
                            val now = concurrent.incrementAndGet()
                            maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                            try {
                                Thread.sleep(30)
                                if (!audioDir.exists()) audioDir.mkdirs()
                                val file = File(audioDir, "$songId${HttpSongDownloader.extensionOf(url)}")
                                file.writeText("x", Charsets.UTF_8)
                                DownloadOutcome(true, 200, 1, 30, file, null, null)
                            } finally {
                                concurrent.decrementAndGet()
                            }
                        },
                        journal = journal,
                        sleeper = {},
                        out = PrintStream(ByteArrayOutputStream()),
                    ).run()
                } finally {
                    journal.close()
                }
                assertEquals(5, result.summary.succeeded, "succeeded")
                assertEquals(true, maxConcurrent.get() <= 3, "并发峰值 ${maxConcurrent.get()} 超过 3")
                assertEquals(true, maxConcurrent.get() >= 2, "并发没有真正重叠，测不到上限")
            }
        }

        checks.check("core：EAPI 取链（假响应，不联网）") {
            withTempDir { dir ->
                val requests = mutableListOf<Request>()
                val bodies = ArrayDeque(
                    listOf(
                        """{"code":200,"data":[{"id":123,"url":"http://m701.music.126.net/a.flac","level":"lossless","size":1234,"type":"flac","code":200}]}""",
                        """{"code":-460,"message":"网络环境异常"}""",
                        """{"code":200,"data":[{"id":789,"url":"","level":"lossless","code":404,"message":"无播放权限"}]}""",
                    )
                )
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    val request = chain.request()
                    requests += request
                    val body = bodies.removeFirstOrNull() ?: "{}"
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }.build()
                val fetcher = CoreLinkFetcher(
                    SongApi(NeteaseApi(client)),
                    mapOf("MUSIC_U" to "selftest"),
                    ExperimentArgs.QUALITY,
                )

                val first = fetcher.fetch(123)
                assertEquals(200L, first.code, "code")
                assertEquals(200L, first.dataCode, "dataCode")
                assertEquals("https://m701.music.126.net/a.flac", first.url, "https 升级")
                assertEquals(false, first.is460, "is460")
                assertEquals("/eapi/song/enhance/player/url/v1", requests[0].url.encodedPath, "EAPI 路径")
                assertEquals(
                    true,
                    requests[0].header("User-Agent")?.contains("NeteaseMusicDesktop") == true,
                    "桌面 UA",
                )

                val second = fetcher.fetch(456)
                assertEquals(true, second.is460, "第二次 -460")
                assertEquals(null, second.url, "第二次无 url")

                val third = fetcher.fetch(789)
                assertEquals(404L, third.dataCode, "dataCode 404")
                assertEquals(null, third.url, "无链接")
                assertEquals(dir.exists(), true, "临时目录")
            }
        }

        checks.finish()
        return if (checks.failed == 0) 0 else 1
    }

    private fun runnerConfig(
        dir: File,
        songs: List<Long>,
        stopOnLoginRequired: Boolean = false,
    ) = ExperimentRunConfig(
        songs = songs,
        audioDir = File(dir, "audio"),
        eventsFile = File(dir, "events.jsonl"),
        summaryFile = File(dir, "summary.json"),
        label = "selftest",
        quality = ExperimentArgs.QUALITY,
        intervalMs = 0,
        maxConsecutive460 = 3,
        stopOnLoginRequired = stopOnLoginRequired,
    )

    private fun sampleRecord(
        seq: Int,
        ok: Boolean,
        is460: Boolean = false,
        category: String? = null,
    ) = SongRecord(
        seq = seq,
        songId = seq.toLong(),
        label = "T",
        quality = ExperimentArgs.QUALITY,
        startedAt = "1970-01-01T00:00:00Z",
        fetchMs = 1,
        code = if (is460) -460 else 200,
        dataCode = if (is460) -460 else 200,
        is460 = is460,
        urlHost = if (ok) "cdn.example" else null,
        downloadStatus = if (ok) "ok" else "failed",
        downloadBytes = if (ok) 1 else null,
        downloadMs = if (ok) 1 else null,
        failureCategory = category,
        totalMs = 2,
    )

    private fun okOutcome(id: Long) = FetchOutcome(
        code = 200,
        dataCode = 200,
        url = "https://cdn.example/$id.flac",
        message = "",
        error = null,
        startedAtMillis = 0,
        elapsedMs = 1,
    )

    private fun riskOutcome(id: Long) = FetchOutcome(
        code = -460,
        dataCode = -460,
        url = null,
        message = "网络环境异常",
        error = null,
        startedAtMillis = 0,
        elapsedMs = 1,
    )

    private fun okDownloader() = SongDownloader { songId, url, audioDir ->
        if (!audioDir.exists()) audioDir.mkdirs()
        val file = File(audioDir, "$songId${HttpSongDownloader.extensionOf(url)}")
        file.writeText("x", Charsets.UTF_8)
        DownloadOutcome(true, 200, 1, 1, file, null, null)
    }

    private class Checker(private val out: PrintStream) {
        var failed = 0
        private var total = 0

        fun check(name: String, block: () -> Unit) {
            total++
            try {
                block()
                out.println("ok   $name")
            } catch (t: Throwable) {
                failed++
                out.println("FAIL $name: ${t.message ?: t.javaClass.simpleName}")
            }
        }

        fun finish() {
            out.println(
                if (failed == 0) "self-test: ok ($total/$total)"
                else "self-test: FAILED ($failed/$total 项失败)"
            )
        }
    }

    private fun assertEquals(expected: Any?, actual: Any?, what: String) {
        if (expected != actual) {
            throw AssertionError("$what: 期望 <$expected>，实际 <$actual>")
        }
    }

    private fun expectUsage(block: () -> Unit) {
        try {
            block()
        } catch (_: UsageException) {
            return
        }
        throw AssertionError("应当抛出 UsageException")
    }

    private fun expectIllegal(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("应当抛出 IllegalArgumentException")
    }

    private fun <T> withTempDir(block: (File) -> T): T {
        val dir = Files.createTempDirectory("hachimi-selftest-").toFile()
        return try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
