package com.qing.hachimi.downloader

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

class AndroidDownloadPlatform(private val context: Context) : DownloadPlatform {

    override fun startForegroundService() {
        DownloadForegroundService.start(context)
    }

    override fun stopForegroundService() {
        DownloadForegroundService.stop(context)
    }

    override fun scanDownloadedFile(file: File) {
        // 登记到 MediaStore，其他应用（如 Lyrico）才能按媒体库访问到文件
        try {
            MediaScannerConnection.scanFile(
                context, arrayOf(file.absolutePath), null, null
            )
        } catch (_: Exception) {
        }
    }
}
