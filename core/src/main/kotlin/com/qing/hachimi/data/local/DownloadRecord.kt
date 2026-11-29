package com.qing.hachimi.data.local

import kotlinx.serialization.Serializable

/** 已完成下载的持久化记录；纯数据，供内核与 Android 侧共用。 */
@Serializable
data class DownloadRecord(
    val songId: Long,
    val songName: String,
    val artists: String = "",
    val album: String = "",
    val coverUrl: String = "",
    val qualityLabel: String = "",
    val filePath: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
