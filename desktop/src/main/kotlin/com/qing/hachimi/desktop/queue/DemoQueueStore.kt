package com.qing.hachimi.desktop.queue

import com.qing.hachimi.desktop.download.DownloadLayout

/**
 * 仅用于截图：`--demo` 启动时喂一份固定队列，让界面能看到下载中、等待、暂停、完成、失败五种状态。
 * 不读写真实的 queue.json，也不触发任何真实下载。
 */
internal class DemoQueueStore private constructor(
    private val items: List<QueueItem>,
) : QueueStore {

    override fun load(): List<QueueItem> = items

    override fun save(items: List<QueueItem>) = Unit

    companion object {
        /** 空队列：截图用，验证「队列是空的」这种状态。 */
        fun empty(): DemoQueueStore = DemoQueueStore(emptyList())

        fun demo(): DemoQueueStore {
            val now = System.currentTimeMillis()
            fun item(
                songId: Long,
                name: String,
                artists: String,
                album: String,
                quality: String,
                qualityLabel: String,
                durationMs: Long,
                status: QueueStatus,
                progress: Float = 0f,
                speedKBps: Float = 0f,
                filePath: String? = null,
                errorCategory: FailureCategory? = null,
                errorMessage: String? = null,
                addedAt: Long,
            ) = QueueItem(
                songId = songId,
                name = name,
                artists = artists,
                album = album,
                quality = quality,
                qualityLabel = qualityLabel,
                sourceTitle = "我喜欢的音乐",
                sourceKind = "歌单",
                status = status,
                progress = progress,
                speedKBps = speedKBps,
                filePath = filePath,
                errorCategory = errorCategory,
                errorMessage = errorMessage,
                durationMs = durationMs,
                estimatedBytes = DownloadLayout.estimateBytes(durationMs, quality),
                addedAt = addedAt,
            )

            return DemoQueueStore(
                listOf(
                    item(
                        songId = 9001,
                        name = "晴天",
                        artists = "周杰伦",
                        album = "叶惠美",
                        quality = "lossless",
                        qualityLabel = "无损",
                        durationMs = 269_000L,
                        status = QueueStatus.DOWNLOADING,
                        progress = 0.42f,
                        speedKBps = 1832f,
                        addedAt = now - 30_000,
                    ),
                    item(
                        songId = 9002,
                        name = "江南",
                        artists = "林俊杰",
                        album = "第二天堂",
                        quality = "lossless",
                        qualityLabel = "无损",
                        durationMs = 267_000L,
                        status = QueueStatus.WAITING,
                        addedAt = now - 20_000,
                    ),
                    item(
                        songId = 9005,
                        name = "七里香",
                        artists = "周杰伦",
                        album = "七里香",
                        quality = "hires",
                        qualityLabel = "Hi-Res",
                        durationMs = 299_000L,
                        status = QueueStatus.PAUSED,
                        progress = 0.18f,
                        addedAt = now - 15_000,
                    ),
                    item(
                        songId = 9003,
                        name = "稻香",
                        artists = "周杰伦",
                        album = "魔杰座",
                        quality = "exhigh",
                        qualityLabel = "极高",
                        durationMs = 223_000L,
                        status = QueueStatus.COMPLETED,
                        progress = 1f,
                        filePath = "D:\\Music\\Hachimi\\稻香 - 周杰伦.flac",
                        addedAt = now - 60_000,
                    ),
                    item(
                        songId = 9004,
                        name = "起风了",
                        artists = "买辣椒也用券",
                        album = "",
                        quality = "lossless",
                        qualityLabel = "无损",
                        durationMs = 325_000L,
                        status = QueueStatus.FAILED,
                        errorCategory = FailureCategory.RISK_CONTROL,
                        errorMessage = "网易云风控拦截（-460），请稍后再试",
                        addedAt = now - 50_000,
                    ),
                ),
            )
        }
    }
}
