package com.qing.hachimi.util

import java.io.File

/** 落盘能力探测：判断真实可写性的唯一可靠依据（兼容层开关状态可能失真）。 */
object StorageProbe {
    private const val TAG = "StoragePermission"

    fun probeCanWrite(dir: File): Boolean {
        return try {
            if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
                AppLogger.warn("[$TAG] probe: mkdirs failed ${dir.absolutePath}")
                return false
            }
            val probe = File(dir, ".hachimi_probe_${System.currentTimeMillis()}.tmp")
            probe.writeText("probe")
            val ok = probe.exists() && probe.length() > 0L
            probe.delete()
            if (!ok) AppLogger.warn("[$TAG] probe: write failed in ${dir.absolutePath}")
            ok
        } catch (e: Exception) {
            AppLogger.warn("[$TAG] probe write failed for ${dir.absolutePath}", e)
            false
        }
    }
}
