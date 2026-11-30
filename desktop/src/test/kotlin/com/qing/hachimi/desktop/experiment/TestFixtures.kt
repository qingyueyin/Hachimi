package com.qing.hachimi.desktop.experiment

import java.io.File
import java.nio.file.Files

internal fun tempDir(): File = Files.createTempDirectory("hachimi-test-").toFile()

internal fun okOutcome(id: Long) = FetchOutcome(
    code = 200,
    dataCode = 200,
    url = "https://cdn.example/$id.flac",
    message = "",
    error = null,
    startedAtMillis = 0,
    elapsedMs = 1,
)

internal fun riskOutcome() = FetchOutcome(
    code = -460,
    dataCode = -460,
    url = null,
    message = "网络环境异常",
    error = null,
    startedAtMillis = 0,
    elapsedMs = 1,
)

internal fun loginOutcome() = FetchOutcome(
    code = 301,
    dataCode = 301,
    url = null,
    message = "账号异常，请重新登录",
    error = null,
    startedAtMillis = 0,
    elapsedMs = 1,
)

internal fun sampleRecord(
    seq: Int,
    ok: Boolean,
    is460: Boolean = false,
    category: String? = null,
    label: String? = "T",
) = SongRecord(
    seq = seq,
    songId = seq.toLong(),
    label = label,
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

internal fun runConfig(
    dir: File,
    songs: List<Long>,
    stopOnLoginRequired: Boolean = false,
    maxConsecutive460: Int = 3,
) = ExperimentRunConfig(
    songs = songs,
    audioDir = File(dir, "audio"),
    eventsFile = File(dir, "events.jsonl"),
    summaryFile = File(dir, "summary.json"),
    label = "T",
    quality = ExperimentArgs.QUALITY,
    intervalMs = 0,
    maxConsecutive460 = maxConsecutive460,
    stopOnLoginRequired = stopOnLoginRequired,
)

internal fun writingDownloader(): SongDownloader = SongDownloader { songId, url, dir ->
    if (!dir.exists()) dir.mkdirs()
    val file = File(dir, "$songId${HttpSongDownloader.extensionOf(url)}")
    file.writeText("x", Charsets.UTF_8)
    DownloadOutcome(true, 200, 1, 1, file, null, null)
}
