package com.qing.hachimi.desktop.experiment

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream

/** 每首歌一行；字段够复盘一次实验，不记录带 authSecret 的完整下载 URL。 */
@Serializable
data class SongRecord(
    val seq: Int,
    val songId: Long,
    val label: String? = null,
    val quality: String,
    val startedAt: String,
    val fetchMs: Long,
    val code: Long? = null,
    val dataCode: Long? = null,
    val is460: Boolean = false,
    val urlHost: String? = null,
    /** ok / failed / not_attempted */
    val downloadStatus: String,
    val downloadHttpCode: Int? = null,
    val downloadBytes: Long? = null,
    val downloadMs: Long? = null,
    val file: String? = null,
    val failureCategory: String? = null,
    val failureReason: String? = null,
    val totalMs: Long,
)

/**
 * JSONL 日志：每行写完立即 flush + fsync，进程被中断时已写行仍然完整。
 * 每次运行会截断旧文件（A/B 两组请使用不同的 --out 目录）。
 */
class ExperimentJournal(private val file: File) : Closeable {

    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }
    private val stream = FileOutputStream(file, false)
    private val writer = stream.bufferedWriter(Charsets.UTF_8)
    private val lock = Any()

    @Volatile
    private var closed = false

    fun write(record: SongRecord) {
        val line = json.encodeToString(record)
        synchronized(lock) {
            check(!closed) { "journal 已关闭" }
            writer.write(line)
            writer.newLine()
            writer.flush()
            runCatching { stream.fd.sync() }
        }
    }

    fun readAll(): List<SongRecord> = synchronized(lock) {
        if (!closed) writer.flush()
        file
            .takeIf { it.isFile }
            ?.readLines(Charsets.UTF_8)
            ?.filter { it.isNotBlank() }
            ?.map { json.decodeFromString<SongRecord>(it) }
            ?: emptyList()
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            writer.flush()
            runCatching { stream.fd.sync() }
            writer.close()
            closed = true
        }
    }
}
