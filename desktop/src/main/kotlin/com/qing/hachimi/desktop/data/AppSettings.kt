package com.qing.hachimi.desktop.data

import com.qing.hachimi.data.local.DownloadNaming
import com.qing.hachimi.data.local.DownloadSettings
import com.qing.hachimi.data.local.FolderNamingFormat
import com.qing.hachimi.data.local.NamingFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

@Serializable
internal enum class DuplicatePolicy(val label: String) {
    SKIP("跳过已存在"),
    OVERWRITE("覆盖"),
    RENAME("自动重命名"),
}

@Serializable
internal enum class CloseBehavior(val label: String) {
    EXIT("退出程序"),
    MINIMIZE_TO_TRAY("最小化到托盘"),
}

@Serializable
internal enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

@Serializable
internal data class AppSettings(
    val downloadDir: String = DesktopPaths.defaultDownloadDir(),
    val concurrentDownloads: Int = 1,
    val speedLimitKBps: Int = 0,
    val quality: String = "exhigh",
    val namingFormat: NamingFormat = NamingFormat.SONG_ARTIST,
    val customNamingTemplate: String = "",
    val folderNamingFormat: FolderNamingFormat = FolderNamingFormat.NONE,
    val duplicatePolicy: DuplicatePolicy = DuplicatePolicy.RENAME,
    val folderByQuality: Boolean = false,
    val closeBehavior: CloseBehavior = CloseBehavior.EXIT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)

/** 设置的读写与内存态；UI 直接观察 [settings]，保存走 [update]。 */
internal class AppSettingsStore(
    private val file: Path = DesktopPaths.settingsFile(),
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
        return next
    }

    private fun load(): AppSettings {
        if (!Files.isRegularFile(file)) return AppSettings()
        return runCatching {
            json.decodeFromString<AppSettings>(Files.readString(file, StandardCharsets.UTF_8))
        }.getOrDefault(AppSettings())
    }

    private fun save(settings: AppSettings) {
        runCatching {
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(tmp, json.encodeToString(settings), StandardCharsets.UTF_8)
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}

/** 把桌面设置适配成 :core 的 DownloadSettings；内核只读，不反向依赖桌面模块。 */
internal class DesktopDownloadSettings(
    private val store: AppSettingsStore,
) : DownloadSettings {

    private val current: AppSettings get() = store.settings.value

    override val quality: String get() = current.quality
    override val downloadLyrics: Boolean get() = false
    override val embedLyrics: Boolean get() = false
    override val saveTlLrc: Boolean get() = false
    override val saveRomaLrc: Boolean get() = false
    override val saveYrc: Boolean get() = false
    override val enableWriteTags: Boolean get() = false
    override val artistDelimiter: String get() = "/"
    override val concurrentDownloads: Int get() = current.concurrentDownloads.coerceIn(1, 3)
    override val folderNamingFormat: FolderNamingFormat get() = current.folderNamingFormat
    override val speedLimitKBps: Int get() = current.speedLimitKBps.coerceAtLeast(0)

    override fun getEffectiveDownloadDir(): File {
        val dir = current.downloadDir.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(DesktopPaths.defaultDownloadDir())
        if (!dir.exists()) dir.mkdirs()
        return if (dir.canWrite()) dir else File(DesktopPaths.defaultDownloadDir()).also { it.mkdirs() }
    }

    override fun buildFileName(
        songName: String,
        artists: String,
        qualityLabel: String,
        album: String,
    ): String = DownloadNaming.buildFileName(
        format = current.namingFormat,
        template = current.customNamingTemplate,
        songName = songName,
        artists = artists,
        qualityLabel = qualityLabel,
        album = album,
    )
}
