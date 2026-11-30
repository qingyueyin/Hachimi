package com.qing.hachimi.desktop.queue

import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.data.local.CookieProvider
import com.qing.hachimi.data.model.Song
import com.qing.hachimi.desktop.data.AppSettingsStore
import com.qing.hachimi.desktop.data.DesktopDownloadSettings
import com.qing.hachimi.desktop.data.DuplicatePolicy
import com.qing.hachimi.desktop.download.DownloadBackend
import com.qing.hachimi.desktop.download.DownloadLayout
import com.qing.hachimi.desktop.download.DownloadRequest
import com.qing.hachimi.desktop.link.LinkParser
import com.qing.hachimi.desktop.link.SourceCatalog
import com.qing.hachimi.downloader.DownloadProgress
import com.qing.hachimi.downloader.DownloadStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** 解析出来、等待用户勾选的歌曲。 */
internal data class PreviewEntry(
    val song: Song,
    val sourceTitle: String,
    val sourceKind: String,
)

internal data class PreviewState(
    val loading: Boolean = false,
    val entries: List<PreviewEntry> = emptyList(),
    val errors: List<String> = emptyList(),
)

/** 一轮下载结束时的汇总，供系统通知使用。 */
internal data class RunSummary(
    val completed: Int,
    val failed: Int,
    val riskPaused: Boolean,
)

/**
 * 队列调度：取链接（:core 1 req/s 限流）→ 交给 DownloadEngine 下载 → 把引擎进度合并回队列。
 * 连续 3 次 -460 会整体暂停，剩余数量写在 [riskRemaining]。
 */
internal class DownloadQueueController(
    private val catalog: SourceCatalog,
    private val backend: DownloadBackend,
    private val settings: AppSettingsStore,
    private val downloadSettings: DesktopDownloadSettings,
    private val store: QueueStore,
    private val cookieProvider: CookieProvider,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Any()
    private val _items = MutableStateFlow(store.load())
    val items: StateFlow<List<QueueItem>> = _items.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _riskRemaining = MutableStateFlow<Int?>(null)
    val riskRemaining: StateFlow<Int?> = _riskRemaining.asStateFlow()

    private val _preview = MutableStateFlow<PreviewState?>(null)
    val preview: StateFlow<PreviewState?> = _preview.asStateFlow()

    private val _summaries = MutableSharedFlow<RunSummary>(extraBufferCapacity = 8)
    val summaries: SharedFlow<RunSummary> = _summaries.asSharedFlow()

    private val starting = mutableSetOf<Long>()
    private var schedulerJob: Job? = null
    private val persistMutex = Mutex()
    private var lastPersistAt = 0L
    private var consecutiveRisk = 0

    private var runCompleted = 0
    private var runFailed = 0

    private val progressJob = scope.launch {
        backend.progress.collect { mergeProgress(it) }
    }

    fun clearMessage() {
        _message.value = null
    }

    // ---------------------------------------------------------------- 入队预览

    /** 解析链接但先不入队；结果放在 [preview]，由 UI 勾选后调 [enqueuePreview]。 */
    suspend fun loadPreview(text: String) {
        val parsed = LinkParser.parse(text)
        if (parsed.targets.isEmpty()) {
            _preview.value = PreviewState(errors = parsed.errors.ifEmpty { listOf("没有识别到网易云链接") })
            return
        }
        _busy.value = true
        _preview.value = PreviewState(loading = true)
        try {
            val errors = parsed.errors.toMutableList()
            val entries = mutableListOf<PreviewEntry>()
            for (target in parsed.targets) {
                catalog.load(target).fold(
                    onSuccess = { source ->
                        source.songs.forEach { song ->
                            entries += PreviewEntry(song, source.title, source.kind.label)
                        }
                    },
                    onFailure = { error ->
                        errors += "${target.kind.label} ${target.id}：${friendlyError(error.message)}"
                    },
                )
            }
            val seen = mutableSetOf<Long>()
            val unique = entries.filter { seen.add(it.song.id) }
            _preview.value = PreviewState(
                loading = false,
                entries = unique,
                errors = errors,
            )
        } finally {
            _busy.value = false
        }
    }

    fun cancelPreview() {
        _preview.value = null
    }

    /** 截图用：直接塞一份预览数据，跳过网络解析。 */
    internal fun seedPreview(state: PreviewState) {
        _preview.value = state
    }

    /** 截图用：让顶部状态标签与队列里的「下载中」条目保持一致。 */
    internal fun seedRunning(value: Boolean) {
        _running.value = value
    }

    /** 拖拽/外部入口：异步解析并弹出预览。 */
    fun previewLinks(text: String) {
        scope.launch { loadPreview(text) }
    }

    /** 勾选确认后入队；quality 为空时用全局默认音质。 */
    fun enqueuePreview(selectedIds: Set<Long>, quality: String? = null) {
        val state = _preview.value ?: return
        val chosen = state.entries.filter { it.song.id in selectedIds }
        _preview.value = null
        if (chosen.isEmpty()) {
            _message.value = "没有勾选任何歌曲"
            return
        }
        val result = addSongs(chosen, quality)
        _message.value = result.summary
    }

    /** 搜索页 / 历史页直接入队。 */
    fun enqueueSongs(
        songs: List<Song>,
        sourceTitle: String = "",
        sourceKind: String = "搜索",
        quality: String? = null,
    ) {
        if (songs.isEmpty()) return
        val result = addSongs(songs.map { PreviewEntry(it, sourceTitle, sourceKind) }, quality)
        _message.value = result.summary
    }

    private data class AddResult(val added: Int, val skipped: Int, val summary: String)

    private fun addSongs(entries: List<PreviewEntry>, qualityOverride: String?): AddResult {
        val cfg = settings.settings.value
        val quality = qualityOverride ?: cfg.quality
        val qualityLabel = NeteaseApi.QUALITY_MAP[quality] ?: "标准"
        val additions = mutableListOf<QueueItem>()
        var skipped = 0
        entries.forEach { entry ->
            val song = entry.song
            val exists = synchronized(lock) {
                _items.value.any { it.songId == song.id } || additions.any { it.songId == song.id }
            }
            if (exists) {
                skipped++
            } else {
                additions += QueueItem(
                    songId = song.id,
                    name = song.name,
                    artists = song.artists,
                    album = song.album,
                    coverUrl = song.coverUrl,
                    quality = quality,
                    qualityLabel = qualityLabel,
                    sourceTitle = entry.sourceTitle,
                    sourceKind = entry.sourceKind,
                    durationMs = song.duration,
                    estimatedBytes = DownloadLayout.estimateBytes(song.duration, quality),
                )
            }
        }
        if (additions.isNotEmpty()) {
            mutateItems { it + additions }
            persist(force = true)
        }
        val summary = buildList {
            if (additions.isNotEmpty()) add("已加入 ${additions.size} 首")
            if (skipped > 0) add("跳过重复 $skipped 首")
            spaceWarning(additions)?.let(::add)
        }.joinToString("；").ifBlank { "没有新增歌曲" }
        return AddResult(additions.size, skipped, summary)
    }

    private fun spaceWarning(additions: List<QueueItem>): String? {
        val estimated = additions.sumOf { it.estimatedBytes }
        if (estimated <= 0L) return null
        val dir = downloadSettings.getEffectiveDownloadDir()
        val usable = runCatching { dir.usableSpace }.getOrDefault(0L)
        if (usable <= 0L) return null
        if (usable >= estimated) return null
        return "目标磁盘剩余 ${DownloadLayout.formatBytes(usable)}，预估需要 ${DownloadLayout.formatBytes(estimated)}，可能空间不足"
    }

    // ---------------------------------------------------------------- 批量操作

    fun startAll() {
        val waiting = _items.value.count { it.status == QueueStatus.WAITING }
        if (waiting == 0) {
            _message.value = if (_items.value.any { it.status == QueueStatus.PAUSED }) {
                "有暂停的任务，点「继续」恢复"
            } else {
                "队列里没有等待下载的歌曲"
            }
            return
        }
        resetRunCounters()
        _riskRemaining.value = null
        _running.value = true
        _message.value = "开始下载，等待 $waiting 首"
        ensureScheduler()
    }

    fun pauseAll() {
        _running.value = false
        val downloading = _items.value.filter { it.status == QueueStatus.DOWNLOADING }
        downloading.forEach { backend.pause(it.songId) }
        mutateItems { list ->
            list.map {
                if (it.status == QueueStatus.DOWNLOADING) {
                    it.copy(status = QueueStatus.PAUSED, speedKBps = 0f)
                } else {
                    it
                }
            }
        }
        persist(force = true)
    }

    fun resumeAll() {
        val paused = _items.value.filter { it.status == QueueStatus.PAUSED }
        if (paused.isEmpty()) {
            _message.value = "没有已暂停的任务"
            return
        }
        resetRunCounters()
        paused.forEach { resumeItemInternal(it) }
        consecutiveRisk = 0
        _riskRemaining.value = null
        _running.value = true
        _message.value = "继续下载，恢复 ${paused.size} 首"
        persist(force = true)
        ensureScheduler()
    }

    fun retryFailed() {
        val failed = _items.value.count { it.status == QueueStatus.FAILED }
        if (failed == 0) {
            _message.value = "没有失败的任务"
            return
        }
        resetRunCounters()
        mutateItems { list ->
            list.map {
                if (it.status == QueueStatus.FAILED) {
                    it.copy(
                        status = QueueStatus.WAITING,
                        errorMessage = null,
                        errorCategory = null,
                        speedKBps = 0f,
                    )
                } else {
                    it
                }
            }
        }
        consecutiveRisk = 0
        _riskRemaining.value = null
        _running.value = true
        _message.value = "重试 $failed 首"
        persist(force = true)
        ensureScheduler()
    }

    fun startItem(songId: Long) {
        val item = _items.value.firstOrNull { it.songId == songId } ?: return
        if (item.status == QueueStatus.WAITING) {
            _running.value = true
            ensureScheduler()
        }
    }

    fun pauseItem(songId: Long) {
        val item = _items.value.firstOrNull { it.songId == songId } ?: return
        if (item.status != QueueStatus.DOWNLOADING) return
        backend.pause(songId)
        updateItem(songId) { it.copy(status = QueueStatus.PAUSED, speedKBps = 0f) }
        persist(force = true)
    }

    fun resumeItem(songId: Long) {
        val item = _items.value.firstOrNull { it.songId == songId } ?: return
        if (item.status != QueueStatus.PAUSED) return
        resumeItemInternal(item)
        consecutiveRisk = 0
        _riskRemaining.value = null
        _running.value = true
        ensureScheduler()
        persist(force = true)
    }

    private fun resumeItemInternal(item: QueueItem) {
        val engineStatus = backend.progress.value[item.songId]?.status
        if (engineStatus == DownloadStatus.PAUSED) {
            backend.resume(item.songId)
            updateItem(item.songId) {
                it.copy(status = QueueStatus.DOWNLOADING, errorMessage = null, errorCategory = null)
            }
        } else {
            updateItem(item.songId) {
                it.copy(status = QueueStatus.WAITING, errorMessage = null, errorCategory = null)
            }
        }
    }

    fun retryItem(songId: Long) {
        val item = _items.value.firstOrNull { it.songId == songId } ?: return
        if (item.status != QueueStatus.FAILED) return
        updateItem(songId) {
            it.copy(
                status = QueueStatus.WAITING,
                errorMessage = null,
                errorCategory = null,
                speedKBps = 0f,
            )
        }
        consecutiveRisk = 0
        _riskRemaining.value = null
        _running.value = true
        ensureScheduler()
        persist(force = true)
    }

    fun remove(songId: Long) {
        val item = _items.value.firstOrNull { it.songId == songId } ?: return
        backend.remove(songId, keepFile = item.status == QueueStatus.COMPLETED)
        mutateItems { list -> list.filterNot { it.songId == songId } }
        persist(force = true)
    }

    fun clearCompleted() {
        val count = _items.value.count { it.status == QueueStatus.COMPLETED }
        if (count == 0) {
            _message.value = "没有已完成的任务"
            return
        }
        backend.clearCompleted()
        mutateItems { list -> list.filterNot { it.status == QueueStatus.COMPLETED } }
        persist(force = true)
        _message.value = "已清空 $count 首已完成记录（文件保留）"
    }

    // 多选批量操作：只对状态匹配的条目生效。
    fun pauseItems(ids: Set<Long>) {
        ids.forEach { id ->
            if (_items.value.firstOrNull { it.songId == id }?.status == QueueStatus.DOWNLOADING) {
                pauseItem(id)
            }
        }
    }

    fun resumeItems(ids: Set<Long>) {
        val paused = _items.value.filter { it.songId in ids && it.status == QueueStatus.PAUSED }
        if (paused.isEmpty()) return
        resetRunCounters()
        paused.forEach { resumeItemInternal(it) }
        consecutiveRisk = 0
        _riskRemaining.value = null
        _running.value = true
        _message.value = "继续下载，恢复 ${paused.size} 首"
        ensureScheduler()
        persist(force = true)
    }

    fun retryItems(ids: Set<Long>) {
        val failed = _items.value.filter { it.songId in ids && it.status == QueueStatus.FAILED }
        if (failed.isEmpty()) return
        resetRunCounters()
        mutateItems { list ->
            list.map {
                if (it.songId in ids && it.status == QueueStatus.FAILED) {
                    it.copy(
                        status = QueueStatus.WAITING,
                        errorMessage = null,
                        errorCategory = null,
                        speedKBps = 0f,
                    )
                } else {
                    it
                }
            }
        }
        consecutiveRisk = 0
        _riskRemaining.value = null
        _running.value = true
        _message.value = "重试 ${failed.size} 首"
        ensureScheduler()
        persist(force = true)
    }

    fun removeItems(ids: Set<Long>) {
        if (ids.isEmpty()) return
        _items.value.filter { it.songId in ids }.forEach { item ->
            backend.remove(item.songId, keepFile = item.status == QueueStatus.COMPLETED)
        }
        mutateItems { list -> list.filterNot { it.songId in ids } }
        persist(force = true)
        _message.value = "已移除 ${ids.size} 首"
    }

    /** 单曲音质覆盖；正在下载的条目先暂停再改。 */
    fun setQuality(songId: Long, quality: String) {
        val label = NeteaseApi.QUALITY_MAP[quality] ?: return
        val item = _items.value.firstOrNull { it.songId == songId } ?: return
        if (item.status == QueueStatus.DOWNLOADING) {
            pauseItem(songId)
        }
        updateItem(songId) {
            it.copy(
                quality = quality,
                qualityLabel = label,
                estimatedBytes = DownloadLayout.estimateBytes(it.durationMs, quality),
            )
        }
        persist(force = true)
        _message.value = "「${item.name}」音质改为 $label"
    }

    fun shutdown() {
        _running.value = false
        schedulerJob?.cancel()
        progressJob.cancel()
        persist(force = true)
    }

    // ---------------------------------------------------------------- 调度

    private fun ensureScheduler() {
        if (schedulerJob?.isActive == true) return
        schedulerJob = scope.launch { schedulerLoop() }
    }

    private fun resetRunCounters() {
        runCompleted = 0
        runFailed = 0
    }

    private fun finishRun(riskPaused: Boolean) {
        if (runCompleted == 0 && runFailed == 0) return
        _summaries.tryEmit(RunSummary(runCompleted, runFailed, riskPaused))
    }

    private suspend fun schedulerLoop() {
        while (scope.isActive && _running.value) {
            val snapshot = _items.value
            val active = snapshot.count { it.status == QueueStatus.DOWNLOADING }
            val limit = settings.settings.value.concurrentDownloads.coerceIn(1, 3)
            if (active >= limit) {
                delay(300)
                continue
            }
            val next = snapshot.firstOrNull {
                it.status == QueueStatus.WAITING && it.songId !in starting
            }
            if (next == null) {
                if (active == 0) {
                    _running.value = false
                    finishRun(riskPaused = false)
                    break
                }
                delay(300)
                continue
            }

            synchronized(lock) { starting += next.songId }
            val result = catalog.downloadUrl(next.songId, next.quality)
            synchronized(lock) { starting -= next.songId }

            if (!_running.value) {
                updateItem(next.songId) { it.copy(status = QueueStatus.PAUSED, speedKBps = 0f) }
                break
            }
            // 取链期间可能被移除
            if (_items.value.none { it.songId == next.songId }) continue

            result.fold(
                onSuccess = { download ->
                    val cfg = settings.settings.value
                    val base = downloadSettings.getEffectiveDownloadDir()
                    val targetDir = DownloadLayout.targetDir(
                        base = base,
                        settings = cfg,
                        artists = next.artists,
                        album = next.album,
                        qualityLabel = next.qualityLabel,
                        groupName = next.sourceTitle.takeIf { it.isNotBlank() },
                    )
                    targetDir.mkdirs()
                    val extension = DownloadLayout.extensionFor(download.url, download.format)
                    val baseName = downloadSettings.buildFileName(
                        next.name,
                        next.artists,
                        next.qualityLabel,
                        next.album,
                    )
                    val suffix = if (cfg.duplicatePolicy == DuplicatePolicy.RENAME) {
                        DownloadLayout.resolveSuffix(targetDir, baseName, extension)
                    } else {
                        ""
                    }
                    updateItem(next.songId) {
                        it.copy(
                            status = QueueStatus.DOWNLOADING,
                            progress = 0f,
                            errorMessage = null,
                            errorCategory = null,
                        )
                    }
                    runCatching {
                        backend.start(
                            DownloadRequest(
                                songId = next.songId,
                                name = next.name,
                                artists = next.artists,
                                album = next.album,
                                coverUrl = next.coverUrl,
                                url = download.url,
                                dir = targetDir,
                                qualityLabel = next.qualityLabel,
                                cookie = cookieHeader(),
                                format = download.format,
                                groupName = next.sourceTitle.takeIf { it.isNotBlank() },
                                overwrite = cfg.duplicatePolicy == DuplicatePolicy.OVERWRITE,
                                fileNameSuffix = suffix,
                            ),
                        )
                    }.onFailure { error ->
                        val message = error.message ?: error::class.simpleName ?: "启动下载失败"
                        updateItem(next.songId) {
                            it.copy(
                                status = QueueStatus.FAILED,
                                speedKBps = 0f,
                                errorCategory = FailureClassifier.classify(message),
                                errorMessage = message,
                            )
                        }
                        persist(force = true)
                    }
                    consecutiveRisk = 0
                },
                onFailure = { error ->
                    val message = error.message ?: error::class.simpleName ?: "获取下载链接失败"
                    val category = FailureClassifier.classify(message)
                    updateItem(next.songId) {
                        it.copy(
                            status = QueueStatus.FAILED,
                            speedKBps = 0f,
                            errorCategory = category,
                            errorMessage = message,
                        )
                    }
                    runFailed++
                    if (category == FailureCategory.RISK_CONTROL) {
                        consecutiveRisk++
                        if (consecutiveRisk >= RISK_LIMIT) {
                            pauseForRisk()
                            break
                        }
                    } else {
                        consecutiveRisk = 0
                    }
                    persist(force = true)
                },
            )
        }
    }

    private fun pauseForRisk() {
        _running.value = false
        val downloading = _items.value.filter { it.status == QueueStatus.DOWNLOADING }
        downloading.forEach { backend.pause(it.songId) }
        mutateItems { list ->
            list.map {
                if (it.status == QueueStatus.DOWNLOADING) {
                    it.copy(status = QueueStatus.PAUSED, speedKBps = 0f)
                } else {
                    it
                }
            }
        }
        val remaining = _items.value.count { it.status != QueueStatus.COMPLETED }
        _riskRemaining.value = remaining
        _message.value = "连续 $RISK_LIMIT 次风控拦截（-460），已暂停；剩余 $remaining 首"
        finishRun(riskPaused = true)
        persist(force = true)
    }

    private fun mergeProgress(progressMap: Map<Long, DownloadProgress>) {
        if (progressMap.isEmpty()) return
        var statusChanged = false
        mutateItems { list ->
            list.map { item ->
                val progress = progressMap[item.songId] ?: return@map item
                when (progress.status) {
                    DownloadStatus.COMPLETED -> {
                        if (item.status != QueueStatus.COMPLETED) {
                            statusChanged = true
                            runCompleted++
                        }
                        item.copy(
                            status = QueueStatus.COMPLETED,
                            progress = 1f,
                            speedKBps = 0f,
                            errorMessage = null,
                            errorCategory = null,
                            filePath = backend.completedPath(item.songId) ?: item.filePath,
                        )
                    }
                    DownloadStatus.FAILED -> {
                        if (item.status != QueueStatus.FAILED) {
                            statusChanged = true
                            runFailed++
                        }
                        item.copy(
                            status = QueueStatus.FAILED,
                            progress = progress.progress,
                            speedKBps = 0f,
                            errorCategory = FailureClassifier.classify(progress.errorMessage),
                            errorMessage = progress.errorMessage,
                        )
                    }
                    DownloadStatus.PAUSED -> {
                        if (item.status == QueueStatus.DOWNLOADING) statusChanged = true
                        if (item.status == QueueStatus.DOWNLOADING || item.status == QueueStatus.WAITING) {
                            item.copy(status = QueueStatus.PAUSED, speedKBps = 0f)
                        } else {
                            item
                        }
                    }
                    DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> {
                        if (item.status != QueueStatus.DOWNLOADING) statusChanged = true
                        if (item.status == QueueStatus.COMPLETED || item.status == QueueStatus.FAILED) {
                            item
                        } else {
                            item.copy(
                                status = QueueStatus.DOWNLOADING,
                                progress = progress.progress,
                                speedKBps = progress.speedKBps,
                            )
                        }
                    }
                    DownloadStatus.CANCELLED -> {
                        if (item.status == QueueStatus.DOWNLOADING) statusChanged = true
                        item.copy(status = QueueStatus.PAUSED, speedKBps = 0f)
                    }
                }
            }
        }
        persist(force = statusChanged)
    }

    private fun updateItem(songId: Long, transform: (QueueItem) -> QueueItem) {
        mutateItems { list ->
            list.map { if (it.songId == songId) transform(it) else it }
        }
    }

    /** 返回是否真的改了列表。 */
    private fun mutateItems(transform: (List<QueueItem>) -> List<QueueItem>): Boolean {
        synchronized(lock) {
            val old = _items.value
            val new = transform(old)
            if (new == old) return false
            _items.value = new
            return true
        }
    }

    private fun persist(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistAt < 1000L) return
        lastPersistAt = now
        val snapshot = _items.value
        scope.launch(ioDispatcher) {
            persistMutex.withLock { store.save(snapshot) }
        }
    }

    private fun cookieHeader(): String? =
        cookieProvider.getCookiesWithAnonFallback()
            .takeIf { it.isNotEmpty() }
            ?.entries
            ?.joinToString("; ") { "${it.key}=${it.value}" }

    private fun friendlyError(message: String?): String {
        val text = message.orEmpty()
        return when {
            text.isBlank() -> "解析失败"
            text.contains("登录") -> "需要登录：$text"
            text.contains("无法获取歌单") -> "歌单不存在或需要登录"
            text.contains("无法获取专辑") -> "专辑不存在或需要登录"
            else -> text
        }
    }

    private companion object {
        const val RISK_LIMIT = 3
    }
}
