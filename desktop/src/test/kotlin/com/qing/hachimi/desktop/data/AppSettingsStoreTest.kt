package com.qing.hachimi.desktop.data

import com.qing.hachimi.data.local.FolderNamingFormat
import com.qing.hachimi.data.local.NamingFormat
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppSettingsStoreTest {

    @Test
    fun `defaults are usable and saved values reload`() {
        val file = Files.createTempFile("hachimi-settings", ".json")
        try {
            val store = AppSettingsStore(file)
            assertTrue(store.settings.value.downloadDir.endsWith("Hachimi"))
            assertEquals(1, store.settings.value.concurrentDownloads)

            store.update {
                it.copy(
                    downloadDir = "D:\\Music\\Test",
                    concurrentDownloads = 2,
                    speedLimitKBps = 512,
                    quality = "lossless",
                    namingFormat = NamingFormat.ARTIST_SONG,
                    customNamingTemplate = "\${artists} - \${name}",
                    folderNamingFormat = FolderNamingFormat.ARTIST_NAME,
                    duplicatePolicy = DuplicatePolicy.OVERWRITE,
                    folderByQuality = true,
                    closeBehavior = CloseBehavior.MINIMIZE_TO_TRAY,
                    themeMode = ThemeMode.DARK,
                )
            }

            val reloaded = AppSettingsStore(file).settings.value
            assertEquals("D:\\Music\\Test", reloaded.downloadDir)
            assertEquals(2, reloaded.concurrentDownloads)
            assertEquals(512, reloaded.speedLimitKBps)
            assertEquals("lossless", reloaded.quality)
            assertEquals(NamingFormat.ARTIST_SONG, reloaded.namingFormat)
            assertEquals(FolderNamingFormat.ARTIST_NAME, reloaded.folderNamingFormat)
            assertEquals(DuplicatePolicy.OVERWRITE, reloaded.duplicatePolicy)
            assertTrue(reloaded.folderByQuality)
            assertEquals(CloseBehavior.MINIMIZE_TO_TRAY, reloaded.closeBehavior)
            assertEquals(ThemeMode.DARK, reloaded.themeMode)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun `download settings adapt naming and limits`() {
        val file = Files.createTempFile("hachimi-settings-adapter", ".json")
        try {
            val store = AppSettingsStore(file)
            val settings = DesktopDownloadSettings(store)
            assertEquals("晴天 - 周杰伦", settings.buildFileName("晴天", "周杰伦", "无损", "叶惠美"))
            assertEquals(0, settings.speedLimitKBps)
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
