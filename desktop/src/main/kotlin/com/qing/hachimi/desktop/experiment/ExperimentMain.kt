package com.qing.hachimi.desktop.experiment

import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.data.api.SongApi
import com.qing.hachimi.desktop.APP_VERSION
import com.qing.hachimi.util.AppLogger
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * `--experiment` 的无界面入口。
 *
 * - 普通运行：串行 1 req/s 取链，CDN 下载并发 <= 3，JSONL + summary 落盘；
 * - `--dry-run`：只校验参数/文件/目录并打印计划，不联网；
 * - `--self-test`：离线自检，不联网。
 */
object ExperimentMain {

    fun run(args: Array<String>): Int {
        val parsed = try {
            ExperimentArgs.parse(args)
        } catch (e: UsageException) {
            System.err.println("参数错误：${e.message}")
            System.err.println(ExperimentArgs.usage())
            return 2
        }

        if (parsed.selfTest) {
            return ExperimentSelfTest.run()
        }

        return try {
            runNormal(parsed)
        } catch (e: UsageException) {
            System.err.println("参数错误：${e.message}")
            System.err.println(ExperimentArgs.usage())
            2
        } catch (e: Exception) {
            System.err.println("运行失败：${e.message ?: e.javaClass.simpleName}")
            e.printStackTrace()
            1
        }
    }

    private fun runNormal(args: ExperimentArgs): Int {
        args.validateFiles()
        val songsFile = requireNotNull(args.songsFile)
        val outDir = requireNotNull(args.outDir)

        val songs = try {
            SongListFile.read(songsFile)
        } catch (e: Exception) {
            throw UsageException("songs 文件无法解析：${e.message}")
        }
        if (songs.isEmpty()) throw UsageException("songs 文件里没有有效 songId：${songsFile.absolutePath}")
        val planned = args.limit?.let { songs.take(it) } ?: songs

        val cookies = args.cookiesFile?.let {
            try {
                CookieFile.read(it)
            } catch (e: Exception) {
                throw UsageException("cookies 文件无法解析：${e.message}")
            }
        } ?: emptyMap()

        val audioDir = File(outDir, "audio")
        val eventsFile = File(outDir, "events.jsonl")
        val summaryFile = File(outDir, "summary.json")

        ensureWritable(outDir)

        val loggedIn = cookies.containsKey("MUSIC_U") || cookies.containsKey("MUSIC_A")
        val config = ExperimentRunConfig(
            songs = planned,
            audioDir = audioDir,
            eventsFile = eventsFile,
            summaryFile = summaryFile,
            label = args.label,
            quality = ExperimentArgs.QUALITY,
            intervalMs = args.intervalMs,
            maxConsecutive460 = args.maxConsecutive460,
            stopOnLoginRequired = loggedIn,
        )

        printPlan(args, planned.size, songs.size, cookies, loggedIn, audioDir, eventsFile, summaryFile)
        if (args.dryRun) {
            println("dry-run：未联网，未下载。")
            return 0
        }

        audioDir.mkdirs()
        AppLogger.init(outDir, APP_VERSION, "desktop-experiment", "Windows (desktop experiment)")

        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // 实验要数请求次数，传输层失败也不让 OkHttp 偷偷重试
            .retryOnConnectionFailure(false)
            .build()
        val songApi = SongApi(NeteaseApi(client))
        val journal = ExperimentJournal(eventsFile)
        try {
            ExperimentRunner(
                config = config,
                fetcher = CoreLinkFetcher(songApi, cookies, ExperimentArgs.QUALITY),
                downloader = HttpSongDownloader(),
                journal = journal,
            ).run()
        } finally {
            journal.close()
        }
        return 0
    }

    private fun ensureWritable(dir: File) {
        if (!dir.exists() && !dir.mkdirs()) {
            throw UsageException("无法创建 --out 目录：${dir.absolutePath}")
        }
        val probe = File(dir, ".hachimi_experiment_probe")
        try {
            probe.writeText("ok", Charsets.UTF_8)
        } catch (e: Exception) {
            throw UsageException("--out 目录不可写：${dir.absolutePath}（${e.message}）")
        } finally {
            probe.delete()
        }
    }

    private fun printPlan(
        args: ExperimentArgs,
        plannedCount: Int,
        fileCount: Int,
        cookies: Map<String, String>,
        loggedIn: Boolean,
        audioDir: File,
        eventsFile: File,
        summaryFile: File,
    ) {
        println("Hachimi 桌面实验下载器")
        println("  label: ${args.label ?: "(未设置)"}")
        println("  songs: $plannedCount 首" + if (args.limit != null) "（文件共 $fileCount 首，--limit ${args.limit}）" else "")
        println(
            "  cookies: " + if (args.cookiesFile == null) {
                "未提供，按未登录跑"
            } else {
                "已读取 ${cookies.size} 个字段（MUSIC_U=${if (loggedIn) "有" else "无"}），按${if (loggedIn) "已登录" else "未登录"}跑"
            }
        )
        println("  quality: ${ExperimentArgs.QUALITY}")
        println("  interval-ms: ${args.intervalMs}（串行取链，相邻请求至少间隔 ${args.intervalMs}ms）")
        println("  max-consecutive-460: ${args.maxConsecutive460}")
        println("  out: ${requireNotNull(args.outDir).absolutePath}")
        println("  audio: ${audioDir.absolutePath}")
        println("  events: ${eventsFile.absolutePath}")
        println("  summary: ${summaryFile.absolutePath}")
        println("  logs: ${File(requireNotNull(args.outDir), "logs").absolutePath}")
    }
}
