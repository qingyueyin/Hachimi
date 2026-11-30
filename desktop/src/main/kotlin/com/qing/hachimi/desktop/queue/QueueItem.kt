package com.qing.hachimi.desktop.queue

import kotlinx.serialization.Serializable

@Serializable
internal enum class QueueStatus(val label: String) {
    WAITING("等待"),
    DOWNLOADING("下载中"),
    PAUSED("已暂停"),
    COMPLETED("完成"),
    FAILED("失败"),
}

@Serializable
internal enum class FailureCategory(val label: String) {
    NETWORK("网络错误"),
    LINK_EXPIRED("链接失效"),
    RISK_CONTROL("风控 -460"),
    NO_PERMISSION("无播放权限 404"),
    LOGIN_REQUIRED("需要登录"),
    OTHER("其他错误"),
}

@Serializable
internal data class QueueItem(
    val songId: Long,
    val name: String,
    val artists: String,
    val album: String = "",
    val coverUrl: String = "",
    val quality: String = "exhigh",
    val qualityLabel: String = "极高",
    val sourceTitle: String = "",
    val sourceKind: String = "",
    val status: QueueStatus = QueueStatus.WAITING,
    val progress: Float = 0f,
    val speedKBps: Float = 0f,
    val errorCategory: FailureCategory? = null,
    val errorMessage: String? = null,
    val filePath: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    /** 歌曲时长（毫秒），接口没给时为 0。 */
    val durationMs: Long = 0,
    /** 入队时按音质估算的占用（字节），0 表示时长未知。 */
    val estimatedBytes: Long = 0,
)

/** 失败原因归类，UI 按类别给不同文案；分类顺序有意从具体到笼统。 */
internal object FailureClassifier {
    fun classify(message: String?): FailureCategory {
        val text = message.orEmpty()
        return when {
            text.contains("-460") || text.contains("风控") -> FailureCategory.RISK_CONTROL
            text.contains("登录") || text.contains("301") -> FailureCategory.LOGIN_REQUIRED
            text.contains("404") || text.contains("无播放权限") -> FailureCategory.NO_PERMISSION
            text.contains("403") || text.contains("失效") -> FailureCategory.LINK_EXPIRED
            text.contains("网络") ||
                text.contains("超时") ||
                text.contains("连接") ||
                text.contains("中断") -> FailureCategory.NETWORK
            else -> FailureCategory.OTHER
        }
    }
}
