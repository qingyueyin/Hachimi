package com.qing.hachimi.desktop.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** 窗口位置/大小/最大化记忆；值单位是 Compose 的 dp，跟窗口状态保持一致。 */
@Serializable
internal data class WindowBounds(
    val x: Float? = null,
    val y: Float? = null,
    val width: Float? = null,
    val height: Float? = null,
    val maximized: Boolean = false,
)

internal class WindowStateStore(
    private val file: Path = DesktopPaths.windowStateFile(),
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun load(): WindowBounds? {
        if (!Files.isRegularFile(file)) return null
        return runCatching {
            json.decodeFromString<WindowBounds>(Files.readString(file, StandardCharsets.UTF_8))
        }.getOrNull()
    }

    fun save(bounds: WindowBounds) {
        runCatching {
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(tmp, json.encodeToString(bounds), StandardCharsets.UTF_8)
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
