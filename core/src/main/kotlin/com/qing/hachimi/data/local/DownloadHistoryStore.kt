package com.qing.hachimi.data.local

/** 下载历史的读写契约；实现留在各平台。 */
interface DownloadHistoryStore {
    fun save(record: DownloadRecord)
    fun remove(songId: Long)
    fun loadAll(): List<DownloadRecord>
}
