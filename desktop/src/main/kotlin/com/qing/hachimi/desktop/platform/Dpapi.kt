package com.qing.hachimi.desktop.platform

import com.sun.jna.platform.win32.Crypt32Util

/**
 * Windows DPAPI（当前用户作用域）薄封装。
 * 加密后的数据只能被同一 Windows 用户解开，换机器或换用户都读不出来。
 */
internal object Dpapi {

    fun protect(data: ByteArray): ByteArray = Crypt32Util.cryptProtectData(data)

    fun unprotect(data: ByteArray): ByteArray = Crypt32Util.cryptUnprotectData(data)
}
