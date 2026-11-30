package com.qing.hachimi.desktop.experiment

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

data class DownloadOutcome(
    val ok: Boolean,
    val httpCode: Int?,
    val bytes: Long,
    val elapsedMs: Long,
    val file: File?,
    val error: String?,
    val category: String?,
)

fun interface SongDownloader {
    fun download(songId: Long, url: String, dir: File): DownloadOutcome
}

/**
 * CDN 单流下载：每个文件一条连接，由 runner 的信号量把并发压在 3 以内。
 *
 * 这里不传 Cookie（core 的注释也写明：CDN 只认 URL 里的 authSecret，带 Cookie 会 403）。
 */
class HttpSongDownloader(
    private val client: OkHttpClient = defaultClient(),
) : SongDownloader {

    override fun download(songId: Long, url: String, dir: File): DownloadOutcome {
        val startedAt = System.currentTimeMillis()
        fun elapsed() = System.currentTimeMillis() - startedAt

        if (!dir.exists() && !dir.mkdirs()) {
            return DownloadOutcome(false, null, 0, elapsed(), null, "无法创建下载目录", FailureCategories.DOWNLOAD_WRITE)
        }
        val extension = extensionOf(url)
        val target = File(dir, "$songId$extension")
        val part = File(dir, "$songId$extension.part")
        part.delete()

        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", DOWNLOAD_USER_AGENT)
                .header("Referer", "https://music.163.com/")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return DownloadOutcome(
                        ok = false,
                        httpCode = response.code,
                        bytes = 0,
                        elapsedMs = elapsed(),
                        file = null,
                        error = "HTTP ${response.code}",
                        category = FailureCategories.DOWNLOAD_HTTP,
                    )
                }
                part.outputStream().buffered(80 * 1024).use { output ->
                    response.body.byteStream().use { input ->
                        input.copyTo(output, 80 * 1024)
                    }
                }
                val bytes = part.length()
                if (bytes <= 0L) {
                    part.delete()
                    return DownloadOutcome(
                        ok = false,
                        httpCode = response.code,
                        bytes = 0,
                        elapsedMs = elapsed(),
                        file = null,
                        error = "CDN 返回空内容",
                        category = FailureCategories.DOWNLOAD_EMPTY,
                    )
                }
                Files.move(
                    part.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
                DownloadOutcome(
                    ok = true,
                    httpCode = response.code,
                    bytes = bytes,
                    elapsedMs = elapsed(),
                    file = target,
                    error = null,
                    category = null,
                )
            }
        } catch (e: IOException) {
            part.delete()
            DownloadOutcome(
                ok = false,
                httpCode = null,
                bytes = 0,
                elapsedMs = elapsed(),
                file = null,
                error = e.message ?: e.javaClass.simpleName,
                category = FailureCategories.DOWNLOAD_NETWORK,
            )
        } catch (e: Exception) {
            part.delete()
            DownloadOutcome(
                ok = false,
                httpCode = null,
                bytes = 0,
                elapsedMs = elapsed(),
                file = null,
                error = e.message ?: e.javaClass.simpleName,
                category = FailureCategories.DOWNLOAD_WRITE,
            )
        }
    }

    companion object {
        private const val DOWNLOAD_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/135.0.0.0 Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        fun extensionOf(url: String): String {
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return listOf(".flac", ".mp3", ".m4a", ".wav", ".ogg", ".ape")
                .firstOrNull { path.endsWith(it) }
                ?: ".bin"
        }
    }
}
