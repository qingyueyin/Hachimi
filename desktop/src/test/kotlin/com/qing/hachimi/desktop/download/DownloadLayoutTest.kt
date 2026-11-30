package com.qing.hachimi.desktop.download

import com.qing.hachimi.data.local.FolderNamingFormat
import com.qing.hachimi.desktop.data.AppSettings
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadLayoutTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `预估占用随音质提高`() {
        val duration = 240_000L
        val standard = DownloadLayout.estimateBytes(duration, "standard")
        val lossless = DownloadLayout.estimateBytes(duration, "lossless")

        assertTrue(standard > 0L)
        assertTrue(lossless > standard)
        assertEquals(0L, DownloadLayout.estimateBytes(0L, "lossless"))
    }

    @Test
    fun `按歌手专辑分目录并可再按音质分层`() {
        val base = temporaryFolder.newFolder("base")
        val settings = AppSettings(
            folderNamingFormat = FolderNamingFormat.ARTIST_ALBUM,
            folderByQuality = true,
        )

        val dir = DownloadLayout.targetDir(
            base = base,
            settings = settings,
            artists = "周杰伦",
            album = "叶惠美",
            qualityLabel = "无损",
            groupName = null,
        )

        assertEquals(File(base, "周杰伦 - 叶惠美${File.separator}无损"), dir)
    }

    @Test
    fun `歌单分组用来源标题`() {
        val base = temporaryFolder.newFolder("base")
        val settings = AppSettings(folderNamingFormat = FolderNamingFormat.PLAYLIST_NAME)

        val dir = DownloadLayout.targetDir(
            base = base,
            settings = settings,
            artists = "周杰伦",
            album = "叶惠美",
            qualityLabel = "无损",
            groupName = "我喜欢的音乐",
        )

        assertEquals(File(base, "我喜欢的音乐"), dir)
    }

    @Test
    fun `同名文件自动追加序号`() {
        val dir = temporaryFolder.newFolder("files")
        val baseName = "晴天 - 周杰伦"
        val extension = ".flac"

        assertEquals("", DownloadLayout.resolveSuffix(dir, baseName, extension))

        File(dir, baseName + extension).writeText("x")
        assertEquals(" (2)", DownloadLayout.resolveSuffix(dir, baseName, extension))

        File(dir, "$baseName (2)$extension").writeText("x")
        assertEquals(" (3)", DownloadLayout.resolveSuffix(dir, baseName, extension))
    }

    @Test
    fun `扩展名优先用接口给的格式`() {
        assertEquals(".flac", DownloadLayout.extensionFor("https://cdn/x?songid=1", "flac"))
        assertEquals(".mp3", DownloadLayout.extensionFor("https://cdn/x?songid=1", null))
        assertEquals(".m4a", DownloadLayout.extensionFor("https://cdn/a/b.m4a?x=1", ""))
    }

    @Test
    fun `字节与时长格式化`() {
        assertEquals("—", DownloadLayout.formatBytes(0L))
        assertEquals("1.0 MB", DownloadLayout.formatBytes(1024L * 1024L))
        assertEquals("1:05", DownloadLayout.formatRemaining(65L))
        assertEquals("1:01:01", DownloadLayout.formatRemaining(3661L))
        assertEquals("4:29", DownloadLayout.formatDuration(269_000L))
    }
}
