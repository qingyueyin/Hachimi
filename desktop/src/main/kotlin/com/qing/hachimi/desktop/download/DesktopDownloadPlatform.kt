package com.qing.hachimi.desktop.download

import com.qing.hachimi.data.local.DownloadHistoryStore
import com.qing.hachimi.data.local.DownloadRecord
import com.qing.hachimi.desktop.data.DesktopPaths
import com.qing.hachimi.downloader.DownloadPlatform
import com.qing.hachimi.util.AppLogger
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** 桌面没有前台服务与媒体库；保留内核接口，只记日志。 */
internal class DesktopDownloadPlatform : DownloadPlatform {
    override fun startForegroundService() {
        AppLogger.debug("[Desktop] download started")
    }

    override fun stopForegroundService() {
        AppLogger.debug("[Desktop] download idle")
    }

    override fun scanDownloadedFile(file: File) {
        AppLogger.debug("[Desktop] downloaded: ${file.absolutePath}")
    }
}

internal class DesktopDownloadHistoryStore(
    private val file: Path = DesktopPaths.historyFile(),
) : DownloadHistoryStore {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val serializer = ListSerializer(DownloadRecord.serializer())

    @Synchronized
    override fun save(record: DownloadRecord) {
        val records = loadAll().filterNot { it.songId == record.songId } + record
        write(records)
    }

    @Synchronized
    override fun remove(songId: Long) {
        write(loadAll().filterNot { it.songId == songId })
    }

    @Synchronized
    override fun loadAll(): List<DownloadRecord> {
        if (!Files.isRegularFile(file)) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, Files.readString(file, StandardCharsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private fun write(records: List<DownloadRecord>) {
        runCatching {
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(tmp, json.encodeToString(serializer, records), StandardCharsets.UTF_8)
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
