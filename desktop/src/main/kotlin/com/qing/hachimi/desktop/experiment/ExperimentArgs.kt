package com.qing.hachimi.desktop.experiment

import java.io.File

/** 参数错误：命令行用法问题，退出码 2。 */
class UsageException(message: String) : Exception(message)

/**
 * 实验下载器的命令行参数。
 *
 * 只做实验需要的最小集合；音质固定 lossless，避免一次实验里混入不同档位的请求。
 */
data class ExperimentArgs(
    val songsFile: File?,
    val cookiesFile: File?,
    val outDir: File?,
    val intervalMs: Long,
    val limit: Int?,
    val label: String?,
    val dryRun: Boolean,
    val selfTest: Boolean,
    val maxConsecutive460: Int,
) {

    /** 已通过语法解析、且不是 self-test 时，检查运行必需的文件。 */
    fun validateFiles() {
        if (selfTest) return
        val songs = songsFile ?: throw UsageException("缺少 --songs <file>")
        if (!songs.isFile) throw UsageException("songs 文件不存在：${songs.absolutePath}")
        outDir ?: throw UsageException("缺少 --out <dir>")
        cookiesFile?.let {
            if (!it.isFile) throw UsageException("cookies 文件不存在：${it.absolutePath}")
        }
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 1_000L
        const val DEFAULT_MAX_CONSECUTIVE_460 = 3
        const val QUALITY = "lossless"

        fun parse(args: Array<String>): ExperimentArgs {
            var songs: File? = null
            var cookies: File? = null
            var out: File? = null
            var intervalMs = DEFAULT_INTERVAL_MS
            var limit: Int? = null
            var label: String? = null
            var dryRun = false
            var selfTest = false
            var maxConsecutive460 = DEFAULT_MAX_CONSECUTIVE_460

            var i = 0
            while (i < args.size) {
                when (val arg = args[i]) {
                    "--experiment" -> Unit
                    "--dry-run" -> dryRun = true
                    "--self-test" -> selfTest = true
                    "--songs", "--cookies", "--out", "--interval-ms", "--limit", "--label",
                    "--max-consecutive-460" -> {
                        val value = args.getOrNull(i + 1)
                            ?: throw UsageException("$arg 缺少参数值")
                        if (value.startsWith("--")) {
                            throw UsageException("$arg 缺少参数值")
                        }
                        when (arg) {
                            "--songs" -> songs = File(value)
                            "--cookies" -> cookies = File(value)
                            "--out" -> out = File(value)
                            "--interval-ms" -> {
                                intervalMs = value.toLongOrNull()
                                    ?: throw UsageException("--interval-ms 必须是整数毫秒：$value")
                                if (intervalMs < 0) throw UsageException("--interval-ms 不能为负数")
                            }
                            "--limit" -> {
                                limit = value.toIntOrNull()
                                    ?: throw UsageException("--limit 必须是整数：$value")
                                if (limit < 1) throw UsageException("--limit 必须大于 0")
                            }
                            "--label" -> {
                                val trimmed = value.trim()
                                if (trimmed.isEmpty()) throw UsageException("--label 不能为空")
                                if (trimmed.length > 32) throw UsageException("--label 最长 32 个字符")
                                label = trimmed
                            }
                            "--max-consecutive-460" -> {
                                maxConsecutive460 = value.toIntOrNull()
                                    ?: throw UsageException("--max-consecutive-460 必须是整数：$value")
                                if (maxConsecutive460 < 1) {
                                    throw UsageException("--max-consecutive-460 必须大于 0")
                                }
                            }
                        }
                        i++
                    }
                    else -> throw UsageException("未知参数：$arg")
                }
                i++
            }

            if (!selfTest) {
                songs ?: throw UsageException("缺少 --songs <file>")
                out ?: throw UsageException("缺少 --out <dir>")
            }
            return ExperimentArgs(
                songsFile = songs,
                cookiesFile = cookies,
                outDir = out,
                intervalMs = intervalMs,
                limit = limit,
                label = label,
                dryRun = dryRun,
                selfTest = selfTest,
                maxConsecutive460 = maxConsecutive460,
            )
        }

        fun usage(): String = """
            |Hachimi 桌面实验下载器
            |
            |用法：
            |  Hachimi.exe --experiment --songs <file> --out <dir> [选项]
            |  Hachimi.exe --experiment --self-test
            |
            |必需：
            |  --songs <file>             一行一个 songId，# 开头为注释
            |  --out <dir>                下载目录与日志目录
            |
            |可选：
            |  --cookies <file>           JSON 对象，例如 {"MUSIC_U":"...","__csrf":"..."}
            |  --interval-ms <ms>         取链间隔，默认 1000（1 req/s）
            |  --limit <n>                最多处理多少首
            |  --label <A|B>              分组标签，写入每行日志与 summary
            |  --max-consecutive-460 <n>  连续多少次 -460 后暂停，默认 3
            |  --dry-run                  不联网，只校验参数/文件/目录并打印计划
            |  --self-test                离线自检，不访问网络
            |
            |退出码：0 正常 / 1 自检失败或运行出错 / 2 参数错误
        """.trimMargin()
    }
}
