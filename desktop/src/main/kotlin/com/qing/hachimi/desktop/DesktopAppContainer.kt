package com.qing.hachimi.desktop

import com.qing.hachimi.data.api.AlbumApi
import com.qing.hachimi.data.api.ApiThrottle
import com.qing.hachimi.data.api.ArtistApi
import com.qing.hachimi.data.api.CloudApi
import com.qing.hachimi.data.api.CollectionApi
import com.qing.hachimi.data.api.DiscoveryApi
import com.qing.hachimi.data.api.ListenDataApi
import com.qing.hachimi.data.api.LoginApi
import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.data.api.PlaylistApi
import com.qing.hachimi.data.api.SearchApi
import com.qing.hachimi.data.api.SongApi
import com.qing.hachimi.data.repository.NeteaseRepository
import com.qing.hachimi.desktop.data.AppSettingsStore
import com.qing.hachimi.desktop.data.DesktopDownloadSettings
import com.qing.hachimi.desktop.data.DesktopPaths
import com.qing.hachimi.desktop.download.CoreDownloadBackend
import com.qing.hachimi.desktop.download.DesktopDownloadHistoryStore
import com.qing.hachimi.desktop.download.DesktopDownloadPlatform
import com.qing.hachimi.desktop.link.CoreSourceCatalog
import com.qing.hachimi.desktop.login.CoreQrTransport
import com.qing.hachimi.desktop.login.DesktopCookieProvider
import com.qing.hachimi.desktop.login.DesktopLoginStore
import com.qing.hachimi.desktop.login.QrLoginController
import com.qing.hachimi.desktop.queue.DemoQueueStore
import com.qing.hachimi.desktop.queue.DownloadQueueController
import com.qing.hachimi.desktop.queue.JsonQueueStore
import com.qing.hachimi.downloader.DownloadEngine
import com.qing.hachimi.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** 桌面端唯一的组装点：:core 的 API/仓库/下载引擎 + 桌面自己的设置与队列。 */
internal class DesktopAppContainer(
    val demoMode: Boolean = false,
    demoEmpty: Boolean = false,
    demoPreview: Boolean = false,
) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsStore = AppSettingsStore()
    val downloadSettings = DesktopDownloadSettings(settingsStore)

    private val loginStore = DesktopLoginStore()
    val cookieProvider = DesktopCookieProvider(loginStore)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val api = NeteaseApi(httpClient)
    private val loginApi = LoginApi(api)
    val repository = NeteaseRepository(
        api = api,
        cookieManager = cookieProvider,
        songApi = SongApi(api),
        playlistApi = PlaylistApi(api),
        searchApi = SearchApi(api),
        albumApi = AlbumApi(api),
        loginApi = loginApi,
        artistApi = ArtistApi(api),
        discoveryApi = DiscoveryApi(api),
        cloudApi = CloudApi(api),
        listenDataApi = ListenDataApi(api),
        collectionApi = CollectionApi(api),
    )

    val historyStore = DesktopDownloadHistoryStore()
    private val engine = DownloadEngine(
        settingsManager = downloadSettings,
        applicationScope = scope,
        historyManager = historyStore,
        platform = DesktopDownloadPlatform(),
        // 桌面验收要求 CDN 连接 <= 3；Android 不传这个参数，行为不变。
        cdnConcurrencyLimit = 3,
    )

    val queueController = DownloadQueueController(
        catalog = CoreSourceCatalog(repository),
        backend = CoreDownloadBackend(engine),
        settings = settingsStore,
        downloadSettings = downloadSettings,
        store = when {
            !demoMode -> JsonQueueStore()
            demoEmpty -> DemoQueueStore.empty()
            else -> DemoQueueStore.demo()
        },
        cookieProvider = cookieProvider,
        scope = scope,
    )

    val loginController = QrLoginController(
        transport = CoreQrTransport(api = api, loginApi = loginApi),
        store = loginStore,
    )

    init {
        // 接口 1 req/s；内核在 NeteaseApi 的出口统一串行，音质回退也算在内。
        ApiThrottle.minIntervalMillis = 1_000L
        if (demoPreview) queueController.seedPreview(DemoData.previewState())
        // 静态队列里有「下载中」的条目，状态标签也要跟着显示「运行中」，不能一边空闲一边 42%。
        if (demoMode && !demoEmpty) queueController.seedRunning(true)
        AppLogger.init(
            filesDir = DesktopPaths.ensureRoot().toFile(),
            versionName = APP_VERSION,
            deviceHeader = "Hachimi Desktop",
            deviceSysLine = "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
            debuggable = false,
        )
        AppLogger.info("[Desktop] app started, version=$APP_VERSION")
    }

    fun close() {
        queueController.shutdown()
        scope.cancel()
    }
}
