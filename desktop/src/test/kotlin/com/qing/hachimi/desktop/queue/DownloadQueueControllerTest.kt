package com.qing.hachimi.desktop.queue

import com.qing.hachimi.data.local.CookieProvider
import com.qing.hachimi.data.model.Song
import com.qing.hachimi.desktop.data.AppSettingsStore
import com.qing.hachimi.desktop.data.DesktopDownloadSettings
import com.qing.hachimi.desktop.download.DownloadBackend
import com.qing.hachimi.desktop.download.DownloadRequest
import com.qing.hachimi.desktop.link.DownloadUrl
import com.qing.hachimi.desktop.link.LinkKind
import com.qing.hachimi.desktop.link.LinkTarget
import com.qing.hachimi.desktop.link.LoadedSource
import com.qing.hachimi.desktop.link.SourceCatalog
import com.qing.hachimi.downloader.DownloadProgress
import com.qing.hachimi.downloader.DownloadStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadQueueControllerTest {

    private val songs = listOf(
        Song(id = 1, name = "晴天", artists = "周杰伦", album = "叶惠美", coverUrl = ""),
        Song(id = 2, name = "江南", artists = "林俊杰", album = "第二天堂", coverUrl = ""),
    )

    @Test
    fun `add links fills the queue and skips duplicates`() = runTest {
        val fixture = fixture()
        fixture.controller.addLinks("https://music.163.com/playlist?id=9")

        assertEquals(2, fixture.controller.items.value.size)
        assertEquals("歌单", fixture.controller.items.value.first().sourceKind)
        assertEquals(2, fixture.store.saved.size)

        fixture.controller.addLinks("https://music.163.com/playlist?id=9")
        assertEquals(2, fixture.controller.items.value.size)
        assertTrue(fixture.controller.message.value.orEmpty().contains("跳过重复 2 首"))
    }

    @Test
    fun `预览未勾选任何歌曲时不入队`() = runTest {
        val fixture = fixture()
        fixture.controller.loadPreview("https://music.163.com/playlist?id=9")

        assertEquals(2, fixture.controller.preview.value?.entries?.size)
        assertTrue(fixture.controller.items.value.isEmpty())

        fixture.controller.enqueuePreview(emptySet())

        assertTrue(fixture.controller.items.value.isEmpty())
        assertTrue(fixture.controller.message.value.orEmpty().contains("没有勾选"))
        assertNull(fixture.controller.preview.value)
    }

    @Test
    fun `预览确认后入队并记录时长与预估大小`() = runTest {
        val fixture = fixture(
            songs = listOf(
                Song(id = 1, name = "晴天", artists = "周杰伦", album = "叶惠美", coverUrl = "", duration = 269_000L),
            ),
        )
        fixture.controller.loadPreview("https://music.163.com/song?id=1")
        fixture.controller.enqueuePreview(setOf(1L))

        val item = fixture.controller.items.value.single()
        assertEquals(269_000L, item.durationMs)
        assertTrue(item.estimatedBytes > 0L)
    }

    @Test
    fun `单曲音质覆盖会重算预估大小`() = runTest {
        val fixture = fixture(
            songs = listOf(
                Song(id = 1, name = "晴天", artists = "周杰伦", album = "叶惠美", coverUrl = "", duration = 200_000L),
            ),
        )
        fixture.controller.loadPreview("https://music.163.com/song?id=1")
        fixture.controller.enqueuePreview(setOf(1L), quality = "standard")
        val before = fixture.controller.items.value.single().estimatedBytes

        fixture.controller.setQuality(1L, "lossless")

        val after = fixture.controller.items.value.single()
        assertEquals("lossless", after.quality)
        assertEquals("无损", after.qualityLabel)
        assertTrue(after.estimatedBytes > before)
    }

    @Test
    fun `多选批量暂停与移除`() = runTest {
        val fixture = fixture()
        fixture.controller.addLinks("https://music.163.com/playlist?id=9")
        fixture.controller.startAll()
        runCurrent()

        val downloading = fixture.controller.items.value.first { it.status == QueueStatus.DOWNLOADING }
        fixture.controller.pauseItems(setOf(downloading.songId))
        assertEquals(QueueStatus.PAUSED, fixture.controller.items.value.first { it.songId == downloading.songId }.status)
        assertTrue(fixture.backend.paused.contains(downloading.songId))

        fixture.controller.removeItems(setOf(1L, 2L))
        assertTrue(fixture.controller.items.value.isEmpty())
    }

    @Test
    fun `start and progress merge mark completed`() = runTest {
        val fixture = fixture()
        fixture.controller.addLinks("https://music.163.com/playlist?id=9")
        fixture.controller.startAll()
        runCurrent()

        assertEquals(1, fixture.backend.started.size)
        assertEquals(QueueStatus.DOWNLOADING, fixture.controller.items.value.first().status)

        fixture.backend.emit(
            DownloadProgress(
                songId = 1,
                songName = "晴天",
                artists = "周杰伦",
                progress = 1f,
                speedKBps = 0f,
                status = DownloadStatus.COMPLETED,
            ),
        )
        runCurrent()

        assertEquals(QueueStatus.COMPLETED, fixture.controller.items.value.first().status)
        assertEquals(1f, fixture.controller.items.value.first().progress)
    }

    @Test
    fun `three risk control failures pause the queue`() = runTest {
        val manySongs = (1L..4L).map { id ->
            Song(id = id, name = "歌 $id", artists = "歌手", album = "", coverUrl = "")
        }
        val fixture = fixture(
            songs = manySongs,
            urlResult = Result.failure(Exception("网易云风控拦截（-460），请切换网络")),
        )
        fixture.controller.addLinks("https://music.163.com/playlist?id=9")
        fixture.controller.startAll()
        runCurrent()

        assertFalse(fixture.controller.running.value)
        assertEquals(4, fixture.controller.riskRemaining.value)
        assertEquals(3, fixture.controller.items.value.count { it.status == QueueStatus.FAILED })
        assertEquals(
            FailureCategory.RISK_CONTROL,
            fixture.controller.items.value.first().errorCategory,
        )
    }

    @Test
    fun `pause and resume keep partial progress`() = runTest {
        val fixture = fixture()
        fixture.controller.addLinks("https://music.163.com/playlist?id=9")
        fixture.controller.startAll()
        runCurrent()

        fixture.controller.pauseItem(1)
        assertEquals(QueueStatus.PAUSED, fixture.controller.items.value.first().status)
        assertEquals(listOf(1L), fixture.backend.paused)

        fixture.backend.emit(
            DownloadProgress(
                songId = 1,
                songName = "晴天",
                artists = "周杰伦",
                progress = 0.4f,
                speedKBps = 0f,
                status = DownloadStatus.PAUSED,
            ),
        )
        runCurrent()

        fixture.controller.resumeItem(1)
        runCurrent()
        assertEquals(listOf(1L), fixture.backend.resumed)
        assertEquals(QueueStatus.DOWNLOADING, fixture.controller.items.value.first().status)
    }

    @Test
    fun `clear completed keeps files and removes rows`() = runTest {
        val fixture = fixture()
        fixture.controller.addLinks("https://music.163.com/playlist?id=9")
        fixture.controller.startAll()
        runCurrent()
        fixture.backend.emit(
            DownloadProgress(
                songId = 1,
                songName = "晴天",
                artists = "周杰伦",
                progress = 1f,
                speedKBps = 0f,
                status = DownloadStatus.COMPLETED,
            ),
        )
        runCurrent()

        fixture.controller.clearCompleted()

        assertEquals(1, fixture.controller.items.value.size)
        assertEquals(1, fixture.backend.clearCompletedCalls)
    }

    /** 走「解析 → 预览 → 全选入队」，与 UI 的实际路径一致。 */
    private suspend fun DownloadQueueController.addLinks(text: String) {
        loadPreview(text)
        val ids = preview.value?.entries?.map { it.song.id }?.toSet().orEmpty()
        enqueuePreview(ids)
    }

    private fun TestScope.fixture(
        songs: List<Song> = this@DownloadQueueControllerTest.songs,
        urlResult: Result<DownloadUrl> = Result.success(DownloadUrl("https://cdn/test.flac", "flac")),
    ): Fixture {
        val settingsFile = Files.createTempFile("hachimi-controller", ".json")
        val settingsStore = AppSettingsStore(settingsFile)
        val store = InMemoryQueueStore()
        val backend = FakeBackend()
        val catalog = FakeCatalog(songs, urlResult)
        val controller = DownloadQueueController(
            catalog = catalog,
            backend = backend,
            settings = settingsStore,
            downloadSettings = DesktopDownloadSettings(settingsStore),
            store = store,
            cookieProvider = object : CookieProvider {
                override fun getCookiesWithAnonFallback(): Map<String, String> = emptyMap()
                override fun isLoggedIn(): Boolean = false
            },
            scope = backgroundScope,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        return Fixture(controller, backend, store)
    }

    private data class Fixture(
        val controller: DownloadQueueController,
        val backend: FakeBackend,
        val store: InMemoryQueueStore,
    )

    private class FakeCatalog(
        private val songs: List<Song>,
        private val urlResult: Result<DownloadUrl>,
    ) : SourceCatalog {
        override suspend fun load(target: LinkTarget): Result<LoadedSource> =
            Result.success(LoadedSource("歌单", LinkKind.PLAYLIST, songs))

        override suspend fun downloadUrl(songId: Long, quality: String): Result<DownloadUrl> = urlResult
    }

    private class FakeBackend : DownloadBackend {
        private val flow = MutableStateFlow<Map<Long, DownloadProgress>>(emptyMap())
        override val progress: StateFlow<Map<Long, DownloadProgress>> = flow
        val started = mutableListOf<DownloadRequest>()
        val paused = mutableListOf<Long>()
        val resumed = mutableListOf<Long>()
        var clearCompletedCalls = 0

        override fun start(request: DownloadRequest) {
            started += request
        }

        override fun pause(songId: Long) {
            paused += songId
        }

        override fun resume(songId: Long) {
            resumed += songId
        }

        override fun remove(songId: Long, keepFile: Boolean) = Unit

        override fun clearCompleted() {
            clearCompletedCalls++
        }

        override fun completedPath(songId: Long): String? = "D:\\Music\\$songId.flac"

        fun emit(progress: DownloadProgress) {
            flow.value = flow.value + (progress.songId to progress)
        }
    }

    private class InMemoryQueueStore : QueueStore {
        var saved: List<QueueItem> = emptyList()
        override fun load(): List<QueueItem> = saved
        override fun save(items: List<QueueItem>) {
            saved = items
        }
    }
}
