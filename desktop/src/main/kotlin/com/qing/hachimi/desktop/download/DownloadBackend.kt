package com.qing.hachimi.desktop.download

import com.qing.hachimi.downloader.DownloadEngine
import com.qing.hachimi.downloader.DownloadProgress
import kotlinx.coroutines.flow.StateFlow
import java.io.File

internal data class DownloadRequest(
    val songId: Long,
    val name: String,
    val artists: String,
    val album: String,
    val coverUrl: String,
    val url: String,
    /** 已经算好的目标目录（含分组/按音质子目录），引擎不再二次分组。 */
    val dir: File,
    val qualityLabel: String,
    val cookie: String?,
    val format: String?,
    val groupName: String?,
    /** 重名策略为「覆盖」时置 true。 */
    val overwrite: Boolean = false,
    /** 重名策略为「自动重命名」时追加的后缀，如 " (2)"。 */
    val fileNameSuffix: String = "",
)

/** 队列调度只依赖这几个动作，单测用假后端即可跑完整状态流转。 */
internal interface DownloadBackend {
    val progress: StateFlow<Map<Long, DownloadProgress>>
    fun start(request: DownloadRequest)
    fun pause(songId: Long)
    fun resume(songId: Long)
    fun remove(songId: Long, keepFile: Boolean)
    fun clearCompleted()
    fun completedPath(songId: Long): String?
}

internal class CoreDownloadBackend(
    private val engine: DownloadEngine,
) : DownloadBackend {

    override val progress: StateFlow<Map<Long, DownloadProgress>> = engine.progressMap

    override fun start(request: DownloadRequest) {
        engine.startDownload(
            songId = request.songId,
            name = request.name,
            artists = request.artists,
            album = request.album,
            coverUrl = request.coverUrl,
            url = request.url,
            dir = request.dir,
            qualityLabel = request.qualityLabel,
            cookie = request.cookie,
            overwrite = request.overwrite,
            groupName = request.groupName,
            expectedFormat = request.format,
            // 目录已经在桌面侧算好（含「按音质分目录」），不再让内核按歌手/专辑再分一次。
            applyFolderGrouping = false,
            persistHistory = true,
            fileNameSuffix = request.fileNameSuffix,
        )
    }

    override fun pause(songId: Long) = engine.pauseDownload(songId)

    override fun resume(songId: Long) = engine.resumeDownload(songId)

    override fun remove(songId: Long, keepFile: Boolean) {
        if (keepFile) engine.dismissCompletedRecord(songId) else engine.removeTask(songId)
    }

    override fun clearCompleted() = engine.dismissAllCompletedRecords()

    override fun completedPath(songId: Long): String? =
        engine.getCompletedFilePath(songId)?.absolutePath
}
