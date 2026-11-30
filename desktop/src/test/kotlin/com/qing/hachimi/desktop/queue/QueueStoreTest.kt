package com.qing.hachimi.desktop.queue

import com.qing.hachimi.desktop.data.DesktopPaths
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class QueueStoreTest {

    @Test
    fun `round trips items and turns downloading into paused`() {
        val file = Files.createTempFile("hachimi-queue", ".json")
        try {
            val store = JsonQueueStore(file)
            store.save(
                listOf(
                    QueueItem(
                        songId = 1,
                        name = "晴天",
                        artists = "周杰伦",
                        status = QueueStatus.DOWNLOADING,
                        progress = 0.5f,
                    ),
                    QueueItem(
                        songId = 2,
                        name = "江南",
                        artists = "林俊杰",
                        status = QueueStatus.COMPLETED,
                        progress = 1f,
                    ),
                ),
            )

            val loaded = store.load()

            assertEquals(2, loaded.size)
            assertEquals(QueueStatus.PAUSED, loaded[0].status)
            assertEquals(0f, loaded[0].speedKBps)
            assertEquals(QueueStatus.COMPLETED, loaded[1].status)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun `missing file loads empty`() {
        val dir = Files.createTempDirectory("hachimi-queue-missing")
        try {
            val store = JsonQueueStore(DesktopPaths.root.resolve("not-there.json"))
            assertEquals(emptyList(), store.load())
        } finally {
            Files.deleteIfExists(dir)
        }
    }
}
