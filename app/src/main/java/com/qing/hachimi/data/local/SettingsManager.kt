package com.qing.hachimi.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import androidx.core.content.edit
import com.qing.hachimi.util.StoragePermissionManager
import java.io.File


/** 悬浮底栏的视觉效果。毛玻璃和液态玻璃互斥，所以用三选一菜单而不是两个开关。 */
enum class FloatingBarEffect(val label: String) {
    NONE("无"),
    FROSTED_GLASS("毛玻璃"),
    LIQUID_GLASS("液态玻璃");

    companion object {
        /** 宽松解析已保存的枚举名，未知值回退到 [FROSTED_GLASS]。 */
        fun fromName(name: String?): FloatingBarEffect =
            entries.firstOrNull { it.name == name } ?: FROSTED_GLASS
    }
}

class SettingsManager(context: Context) : DownloadSettings {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("hachimi_settings", Context.MODE_PRIVATE)

    // 兼容层（卓易通等）GPU 虚拟化，RenderEffect 模糊开销大，默认关闭
    private val compatibilityLayer: Boolean =
        StoragePermissionManager.isCompatibilityLayer(context)

    // Default download directory: /storage/emulated/0/Hachimi/
    // Public storage writes require MANAGE_EXTERNAL_STORAGE on Android 11+.
    val defaultDownloadDir: String
        get() = "${Environment.getExternalStorageDirectory().absolutePath}/Hachimi"

    override var quality: String
        get() = prefs.getString("quality", "exhigh") ?: "exhigh"
        set(value) = prefs.edit { putString("quality", value) }

    var downloadDir: String
        get() = prefs.getString("download_dir", "") ?: ""
        set(value) = prefs.edit { putString("download_dir", value) }

    /** 免责声明是否已确认（首次启动弹窗用） */
    var disclaimerAccepted: Boolean
        get() = prefs.getBoolean("disclaimer_accepted", false)
        set(value) = prefs.edit { putBoolean("disclaimer_accepted", value) }

    var unofficialBuildWarningDismissed: Boolean
        get() = prefs.getBoolean("unofficial_build_warning_dismissed", false)
        set(value) = prefs.edit { putBoolean("unofficial_build_warning_dismissed", value) }

    override fun getEffectiveDownloadDir(): File {
        val dir = downloadDir
        val effectiveDir = if (dir.isNotBlank()) File(dir) else File(defaultDownloadDir)
        // Try to create directory if it doesn't exist
        if (!effectiveDir.exists()) {
            effectiveDir.mkdirs()
        }
        // Validate directory is writable
        return if (effectiveDir.canWrite()) {
            effectiveDir
        } else {
            // Fallback to default
            val fallback = File(defaultDownloadDir)
            fallback.mkdirs()
            fallback
        }
    }

    var namingFormat: NamingFormat
        get() {
            val name = prefs.getString("naming_format", NamingFormat.SONG_ARTIST.name)
                ?: NamingFormat.SONG_ARTIST.name
            return try { NamingFormat.valueOf(name) } catch (_: Exception) { NamingFormat.SONG_ARTIST }
        }
        set(value) = prefs.edit { putString("naming_format", value.name) }

    override var concurrentDownloads: Int
        get() = prefs.getInt("concurrent_downloads", 3)
        set(value) = prefs.edit { putInt("concurrent_downloads", value.coerceIn(1, 5)) }

    var fuckAiMode: Boolean
        get() = prefs.getBoolean("fuck_ai_mode", false)
        set(value) = prefs.edit { putBoolean("fuck_ai_mode", value) }

    override var downloadLyrics: Boolean
        get() = prefs.getBoolean("download_lyrics", true)
        set(value) = prefs.edit { putBoolean("download_lyrics", value) }

    // --- Playlist Folder ---
    override var folderNamingFormat: FolderNamingFormat
        get() {
            val name = prefs.getString("folder_naming_format", FolderNamingFormat.NONE.name)
                ?: FolderNamingFormat.NONE.name
            return try { FolderNamingFormat.valueOf(name) } catch (_: Exception) { FolderNamingFormat.NONE }
        }
        set(value) = prefs.edit { putString("folder_naming_format", value.name) }

    // Legacy: kept for backward compatibility with old migrations
    var createPlaylistFolder: Boolean
        get() = folderNamingFormat != FolderNamingFormat.NONE
        set(value) = prefs.edit { putString("folder_naming_format", if (value) FolderNamingFormat.PLAYLIST_NAME.name else FolderNamingFormat.NONE.name) }

    override var enableWriteTags: Boolean
        get() = prefs.getBoolean("enable_write_tags", false)
        set(value) = prefs.edit { putBoolean("enable_write_tags", value) }

    override var embedLyrics: Boolean
        get() = prefs.getBoolean("embed_lyrics", true)
        set(value) = prefs.edit { putBoolean("embed_lyrics", value) }

    override var saveTlLrc: Boolean
        get() = prefs.getBoolean("save_tl_lrc", false)
        set(value) = prefs.edit { putBoolean("save_tl_lrc", value) }

    override var saveRomaLrc: Boolean
        get() = prefs.getBoolean("save_roma_lrc", false)
        set(value) = prefs.edit { putBoolean("save_roma_lrc", value) }

    override var saveYrc: Boolean
        get() = prefs.getBoolean("save_yrc", false)
        set(value) = prefs.edit { putBoolean("save_yrc", value) }

    var customNamingTemplate: String
        get() = prefs.getString("custom_naming_template", "") ?: ""
        set(value) = prefs.edit { putString("custom_naming_template", value) }

    override var artistDelimiter: String
        get() = prefs.getString("artist_delimiter", "/") ?: "/"
        set(value) = prefs.edit { putString("artist_delimiter", value.replace("\\", "/")) }

    // --- Album Grouping ---
    var albumGrouping: Boolean
        get() = prefs.getBoolean("album_grouping", false)
        set(value) = prefs.edit { putBoolean("album_grouping", value) }

    // --- Search History ---
    var searchHistory: List<String>
        get() = prefs.getString("search_history", "")
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?.take(20)
            ?: emptyList()
        set(value) = prefs.edit { putString("search_history", value.take(20).joinToString("\n")) }

    // --- Grid Columns (per page) ---
    private fun gridColumnsKey(page: String) = "grid_columns_$page"

    var gridColumns: Int
        get() = getGridColumns(GridPage.DEFAULT)
        set(value) = setGridColumns(GridPage.DEFAULT, value)

    /** 0 = 自动（按屏幕宽度分列），1..4 = 用户指定 */
    fun getGridColumns(page: String): Int =
        prefs.getInt(gridColumnsKey(page), 0).coerceIn(0, 4)

    fun setGridColumns(page: String, value: Int) =
        prefs.edit { putInt(gridColumnsKey(page), value.coerceIn(0, 4)) }

    object GridPage {
        const val DEFAULT = "default"
        const val PLAYLISTS = "playlists"
        const val PODCASTS = "podcasts"
        const val NEW_ALBUMS = "new_albums"
    }

    init {
        // 列数改成「0 = 自动」后，把老版本默认值 2 迁成自动；
        // 用户明确选过的 1/3/4 保持不动
        if (!prefs.getBoolean("grid_columns_auto_migrated", false)) {
            listOf(GridPage.DEFAULT, GridPage.PLAYLISTS, GridPage.PODCASTS, GridPage.NEW_ALBUMS)
                .forEach { page ->
                    val key = gridColumnsKey(page)
                    if (prefs.contains(key) && prefs.getInt(key, 0) == 2) {
                        prefs.edit { putInt(key, 0) }
                    }
                }
            prefs.edit { putBoolean("grid_columns_auto_migrated", true) }
        }
    }

    var themeColorMode: Int
        get() = prefs.getInt("theme_color_mode", 5)
        set(value) = prefs.edit { putInt("theme_color_mode", value) }

    var themeKeyColor: Int
        get() = prefs.getInt("theme_key_color", 0)
        set(value) = prefs.edit { putInt("theme_key_color", value) }

    var themePaletteStyle: String
        get() = prefs.getString("theme_palette_style", "TonalSpot") ?: "TonalSpot"
        set(value) = prefs.edit { putString("theme_palette_style", value) }

    var themeColorSpec: String
        get() = prefs.getString("theme_color_spec", "SPEC_2025") ?: "SPEC_2025"
        set(value) = prefs.edit { putString("theme_color_spec", value) }

    var blurEffect: Boolean
        get() = prefs.getBoolean("blur_effect", !compatibilityLayer)
        set(value) = prefs.edit { putBoolean("blur_effect", value) }

    var floatingBarEffect: FloatingBarEffect
        get() {
            val stored = prefs.getString("floating_bar_effect", null)
            if (stored != null) return FloatingBarEffect.fromName(stored)
            // 旧版只有 liquid_glass 开关，第一次读取时迁移过来
            return if (prefs.getBoolean("liquid_glass", false)) {
                FloatingBarEffect.LIQUID_GLASS
            } else {
                FloatingBarEffect.FROSTED_GLASS
            }
        }
        set(value) = prefs.edit { putString("floating_bar_effect", value.name) }

    var floatingNavigationBar: Boolean
        get() = prefs.getBoolean("floating_navigation_bar", true)
        set(value) = prefs.edit { putBoolean("floating_navigation_bar", value) }

    var navigationRailExpanded: Boolean
        get() = prefs.getBoolean("navigation_rail_expanded", false)
        set(value) = prefs.edit { putBoolean("navigation_rail_expanded", value) }

    fun getFilteredQualityKeys(): List<String> {
        val aiQualities = setOf("jymaster", "sky", "jyeffect")
        return com.qing.hachimi.data.api.NeteaseApi.QUALITY_MAP.keys
            .filter { !fuckAiMode || it !in aiQualities }
    }

    override fun buildFileName(songName: String, artists: String, qualityLabel: String, album: String): String =
        DownloadNaming.buildFileName(
            format = namingFormat,
            template = customNamingTemplate,
            songName = songName,
            artists = artists,
            qualityLabel = qualityLabel,
            album = album,
        )

    companion object {
        fun sanitize(name: String): String = DownloadNaming.sanitize(name)
    }
}
