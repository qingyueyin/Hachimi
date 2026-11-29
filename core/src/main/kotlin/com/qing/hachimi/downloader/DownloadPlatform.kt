package com.qing.hachimi.downloader

import java.io.File

/** 下载过程中必须由平台完成的三件事：前台服务、媒体库登记。 */
interface DownloadPlatform {
    fun startForegroundService()
    fun stopForegroundService()
    fun scanDownloadedFile(file: File)
}
