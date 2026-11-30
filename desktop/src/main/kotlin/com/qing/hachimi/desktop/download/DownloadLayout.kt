package com.qing.hachimi.desktop.download

import com.qing.hachimi.data.local.DownloadNaming
import com.qing.hachimi.data.local.FolderNamingFormat
import com.qing.hachimi.desktop.data.AppSettings
import java.io.File
import java.util.Locale

/**
 * 桌面端目录/重名/体积估算规则。纯函数，单测直接跑。
 *
 * 目录分组不再交给内核（内核的 buildTargetDirectory 不认「按音质分目录」），
 * 而是桌面先算好目标目录，再用 applyFolderGrouping=false 传给引擎。
 */
internal object DownloadLayout {

    /** 各音质的估算码率（kbps），只用于入队前预估占用，不代表真实文件大小。 */
    private val BITRATE_KBPS = mapOf(
        "standard" to 128,
        "higher" to 192,
        "exhigh" to 320,
        "lossless" to 900,
        "hires" to 1500,
        "jyeffect" to 320,
        "sky" to 320,
        "jymaster" to 1500,
    )

    fun estimateBytes(durationMs: Long, quality: String): Long {
        if (durationMs <= 0L) return 0L
        val kbps = BITRATE_KBPS[quality] ?: 320
        return durationMs / 1000L * kbps * 1000L / 8L
    }

    fun targetDir(
        base: File,
        settings: AppSettings,
        artists: String,
        album: String,
        qualityLabel: String,
        groupName: String?,
    ): File {
        val firstArtist = artists.split(",", "、", "/").firstOrNull()?.trim().orEmpty()
            .ifBlank { "未知歌手" }
        val albumName = album.ifBlank { "未知专辑" }
        var dir = when (settings.folderNamingFormat) {
            FolderNamingFormat.NONE -> base
            FolderNamingFormat.PLAYLIST_NAME -> File(base, sanitize(groupName?.ifBlank { null } ?: "未命名歌单"))
            FolderNamingFormat.ARTIST_NAME -> File(base, sanitize(firstArtist))
            FolderNamingFormat.ALBUM_NAME -> File(base, sanitize(albumName))
            FolderNamingFormat.ARTIST_ALBUM -> File(base, sanitize("$firstArtist - $albumName"))
        }
        if (settings.folderByQuality && qualityLabel.isNotBlank()) {
            dir = File(dir, sanitize(qualityLabel))
        }
        return dir
    }

    /** 自动重命名：返回要追加到文件名后的后缀（含前导空格），没有冲突时返回空串。 */
    fun resolveSuffix(dir: File, baseName: String, extension: String): String {
        if (!File(dir, baseName + extension).exists()) return ""
        var index = 2
        while (index < 1000) {
            val suffix = " ($index)"
            if (!File(dir, baseName + suffix + extension).exists()) return suffix
            index++
        }
        return " (${System.currentTimeMillis()})"
    }

    fun sanitize(name: String): String = DownloadNaming.sanitize(name)

    /** 与内核一致的扩展名推断：接口给了 type 就用它，否则从链接路径猜，最后兜底 .mp3。 */
    fun extensionFor(url: String, format: String?): String {
        val declared = format?.trim()?.lowercase()?.removePrefix(".")
        if (!declared.isNullOrBlank()) return ".$declared"
        val path = url.substringBefore('?').substringBefore('#')
        val candidate = path.substringAfterLast('.', "")
        if (candidate.length in 2..5 && candidate.all { it.isLetterOrDigit() }) {
            return ".${candidate.lowercase()}"
        }
        return ".mp3"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return if (unit == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    fun formatRemaining(seconds: Long): String {
        if (seconds <= 0L) return "—"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "%d:%02d:%02d".format(Locale.US, h, m, s)
            else -> "%d:%02d".format(Locale.US, m, s)
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "—"
        val total = durationMs / 1000
        return "%d:%02d".format(Locale.US, total / 60, total % 60)
    }
}
