package com.qing.hachimi.desktop.queue

import com.qing.hachimi.desktop.data.DesktopPaths
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal interface QueueStore {
    fun load(): List<QueueItem>
    fun save(items: List<QueueItem>)
}

internal class JsonQueueStore(
    private val file: Path = DesktopPaths.queueFile(),
) : QueueStore {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val serializer: KSerializer<List<QueueItem>> = ListSerializer(QueueItem.serializer())

    override fun load(): List<QueueItem> {
        if (!Files.isRegularFile(file)) return emptyList()
        return runCatching<List<QueueItem>> {
            json.decodeFromString(serializer, Files.readString(file, StandardCharsets.UTF_8))
                // 上次退出时还在下载的任务，重启后只能算暂停；内核没有内存里的任务，需要重新取链。
                .map { item ->
                    when (item.status) {
                        QueueStatus.DOWNLOADING -> item.copy(status = QueueStatus.PAUSED, speedKBps = 0f)
                        else -> item.copy(speedKBps = 0f)
                    }
                }
        }.getOrDefault(emptyList())
    }

    override fun save(items: List<QueueItem>) {
        runCatching {
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(tmp, json.encodeToString(serializer, items), StandardCharsets.UTF_8)
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
