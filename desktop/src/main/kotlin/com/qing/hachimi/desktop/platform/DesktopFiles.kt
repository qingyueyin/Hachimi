package com.qing.hachimi.desktop.platform

import com.qing.hachimi.desktop.data.DesktopPaths
import java.awt.Desktop
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 桌面文件操作：打开目录、定位文件、打开链接、导出日志。全部吞异常，失败返回 false。 */
internal object DesktopFiles {

    fun openFolder(dir: Path): Boolean = runCatching {
        val folder = dir.toFile()
        if (!folder.exists()) return false
        if (!Desktop.isDesktopSupported()) return false
        Desktop.getDesktop().open(folder)
        true
    }.getOrDefault(false)

    /** 在资源管理器里选中某个文件；不是 Windows 时退回到打开父目录。 */
    fun revealFile(path: String): Boolean {
        val file = File(path)
        if (!file.exists()) return false
        val os = System.getProperty("os.name").orEmpty().lowercase()
        if (os.contains("win")) {
            return runCatching {
                ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
                true
            }.getOrDefault(false)
        }
        return openFolder(file.parentFile.toPath())
    }

    fun openUrl(url: String): Boolean = runCatching {
        if (!Desktop.isDesktopSupported()) return false
        Desktop.getDesktop().browse(java.net.URI(url))
        true
    }.getOrDefault(false)

    /** 把日志目录打成 zip 放到目标目录，返回 zip 路径。 */
    fun exportLogs(targetDir: Path): Path? = runCatching {
        val logs = DesktopPaths.logsDir()
        if (!Files.isDirectory(logs)) return null
        Files.createDirectories(targetDir)
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val zip = targetDir.resolve("Hachimi-logs-$stamp.zip")
        ZipOutputStream(Files.newOutputStream(zip)).use { out ->
            Files.walk(logs).use { stream ->
                stream.filter { Files.isRegularFile(it) }.forEach { file ->
                    val entryName = "logs/" + logs.relativize(file).toString().replace('\\', '/')
                    out.putNextEntry(ZipEntry(entryName))
                    Files.copy(file, out)
                    out.closeEntry()
                }
            }
        }
        zip
    }.getOrNull()
}
