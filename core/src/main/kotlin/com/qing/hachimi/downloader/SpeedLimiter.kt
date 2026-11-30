package com.qing.hachimi.downloader

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 所有分片共用的令牌时间表：按「字节数 / 限速」累加下一次可写时间，
 * 多分片并发时也能把总速度压在设定值附近。limitKBps <= 0 表示不限速。
 */
internal class SpeedLimiter(private val limitKBps: () -> Int) {

    private val mutex = Mutex()
    private var nextWriteNanos = 0L

    suspend fun acquire(bytes: Int) {
        val limit = limitKBps()
        if (limit <= 0 || bytes <= 0) return
        val bytesPerSecond = limit.toLong() * 1024L
        mutex.withLock {
            val now = System.nanoTime()
            if (nextWriteNanos < now) nextWriteNanos = now
            nextWriteNanos += bytes.toLong() * 1_000_000_000L / bytesPerSecond
            val waitNanos = nextWriteNanos - now
            if (waitNanos > 0L) delay(waitNanos / 1_000_000L)
        }
    }
}
