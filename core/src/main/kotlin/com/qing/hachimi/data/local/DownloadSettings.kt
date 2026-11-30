package com.qing.hachimi.data.local

import java.io.File

/** 下载内核需要的设置项；Android 侧由 SettingsManager 实现。 */
interface DownloadSettings {
    val quality: String
    val downloadLyrics: Boolean
    val embedLyrics: Boolean
    val saveTlLrc: Boolean
    val saveRomaLrc: Boolean
    val saveYrc: Boolean
    val enableWriteTags: Boolean
    val artistDelimiter: String
    val concurrentDownloads: Int
    val folderNamingFormat: FolderNamingFormat

    /** 单条下载限速（KB/s），0 表示不限速。默认 0，Android 侧无需改动。 */
    val speedLimitKBps: Int
        get() = 0

    fun getEffectiveDownloadDir(): File

    fun buildFileName(
        songName: String,
        artists: String,
        qualityLabel: String,
        album: String,
    ): String
}
