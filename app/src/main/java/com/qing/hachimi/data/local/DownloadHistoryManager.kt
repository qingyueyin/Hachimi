package com.qing.hachimi.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.qing.hachimi.util.AppLogger
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json


class DownloadHistoryManager(context: Context) : DownloadHistoryStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("download_history", Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun save(record: DownloadRecord) {
        val list = loadAll().toMutableList()
        val existingIndex = list.indexOfFirst { it.songId == record.songId }
        if (existingIndex >= 0) {
            list[existingIndex] = record
        } else {
            list.add(0, record)
        }
        val encoded = json.encodeToString(list)
        prefs.edit { putString(KEY_HISTORY, encoded) }
        AppLogger.debug("DownloadHistory: saved record for songId=${record.songId}, total=${list.size}")
    }

    override fun remove(songId: Long) {
        val list = loadAll().toMutableList()
        val removed = list.removeAll { it.songId == songId }
        if (removed) {
            val encoded = json.encodeToString(list)
            prefs.edit { putString(KEY_HISTORY, encoded) }
            AppLogger.debug("DownloadHistory: removed songId=$songId, remaining=${list.size}")
        }
    }

    override fun loadAll(): List<DownloadRecord> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<DownloadRecord>>(raw)
        } catch (e: Exception) {
            AppLogger.error("DownloadHistory: failed to load", e)
            emptyList()
        }
    }

    fun clear() {
        prefs.edit { remove(KEY_HISTORY) }
        AppLogger.debug("DownloadHistory: cleared")
    }

    companion object {
        private const val KEY_HISTORY = "downloads"
    }
}
