package com.qing.hachimi.data.api

/**
 * 接口请求的最小间隔。桌面端把它设为 1000ms，满足「接口 1 req/s」；
 * Android 保持默认 0，行为不变。
 *
 * 所有 API 请求最终都会经过 [NeteaseApi] 的五个出口方法，在这里串行化比在调用方补丁可靠：
 * 音质回退、歌单补全这类内部多次请求也会被一起限速。
 */
object ApiThrottle {

    @Volatile
    var minIntervalMillis: Long = 0L

    private val lock = Any()
    private var lastRequestAt = 0L

    fun acquire() {
        val interval = minIntervalMillis
        if (interval <= 0L) return
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val wait = lastRequestAt + interval - now
            if (wait > 0L) Thread.sleep(wait)
            lastRequestAt = System.currentTimeMillis()
        }
    }
}
