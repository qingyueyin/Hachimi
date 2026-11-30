package com.qing.hachimi.desktop.data

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** 桌面端所有本地文件的落点：`%APPDATA%\Hachimi`，没有 APPDATA 时退到 `~/.hachimi`。 */
internal object DesktopPaths {

    val root: Path
        get() {
            val appData = System.getenv("APPDATA")
            return if (!appData.isNullOrBlank()) {
                Paths.get(appData, "Hachimi")
            } else {
                Paths.get(System.getProperty("user.home"), ".hachimi")
            }
        }

    fun ensureRoot(): Path = root.also { Files.createDirectories(it) }

    fun settingsFile(): Path = ensureRoot().resolve("settings.json")
    fun queueFile(): Path = ensureRoot().resolve("queue.json")
    fun historyFile(): Path = ensureRoot().resolve("download-history.json")
    fun windowStateFile(): Path = ensureRoot().resolve("window.json")
    fun lockFile(): Path = ensureRoot().resolve("app.lock")
    fun logsDir(): Path = ensureRoot().resolve("logs")

    fun defaultDownloadDir(): String {
        val home = System.getenv("USERPROFILE") ?: System.getProperty("user.home")
        return Paths.get(home, "Music", "Hachimi").toString()
    }
}
