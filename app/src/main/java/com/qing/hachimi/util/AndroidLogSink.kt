package com.qing.hachimi.util

import android.util.Log

/** 把纯 JVM 内核的日志出口接到 android.util.Log。 */
object AndroidLogSink : AppLogger.PlatformSink {
    override fun log(level: String, tag: String, message: String, error: Throwable?) {
        when (level) {
            "D" -> Log.d(tag, message)
            "I" -> Log.i(tag, message)
            "W" -> Log.w(tag, message, error)
            "E" -> Log.e(tag, message, error)
        }
    }
}
