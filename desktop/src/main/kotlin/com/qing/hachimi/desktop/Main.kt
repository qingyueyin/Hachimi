package com.qing.hachimi.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.qing.hachimi.data.api.NeteaseCrypto
import com.qing.hachimi.data.local.DownloadNaming
import com.qing.hachimi.data.local.NamingFormat
import com.qing.hachimi.desktop.data.CloseBehavior
import com.qing.hachimi.desktop.data.ThemeMode
import com.qing.hachimi.desktop.data.WindowBounds
import com.qing.hachimi.desktop.data.WindowStateStore
import com.qing.hachimi.desktop.experiment.ExperimentMain
import com.qing.hachimi.desktop.login.CoreQrTransport
import com.qing.hachimi.desktop.login.LoginPage
import com.qing.hachimi.desktop.login.QrLoginState
import com.qing.hachimi.desktop.login.qrCodeImage
import com.qing.hachimi.desktop.login.qrLoginUrl
import com.qing.hachimi.desktop.platform.DesktopTray
import com.qing.hachimi.desktop.platform.SingleInstance
import com.qing.hachimi.desktop.platform.TaskbarProgress
import com.qing.hachimi.desktop.queue.QueueStatus
import com.qing.hachimi.desktop.ui.AboutPage
import com.qing.hachimi.desktop.ui.HachimiTheme
import com.qing.hachimi.desktop.ui.HistoryPage
import com.qing.hachimi.desktop.ui.QueuePage
import com.qing.hachimi.desktop.ui.SearchPage
import com.qing.hachimi.desktop.ui.SettingsPage
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import javax.swing.SwingUtilities
import kotlin.system.exitProcess
import org.jetbrains.skia.Image

internal const val WINDOW_TITLE = "Hachimi 桌面版"

/**
 * 从 :core 直接调用得到的真实结果，用来证明桌面端复用的就是同一份内核代码，
 * 而不是在桌面模块里另写一份。
 */
internal object CoreFacts {

    val fileName: String = DownloadNaming.buildFileName(
        format = NamingFormat.SONG_ARTIST_QUALITY,
        template = "",
        songName = "晴天",
        artists = "周杰伦",
        qualityLabel = "无损",
        album = "叶惠美",
    )

    val eapiPreview: String = NeteaseCrypto.encryptParams(
        "/eapi/song/enhance/player/url",
        """{"ids":"[1]","level":"lossless"}""",
    ).take(24)
}

/** 无窗口自检：真取一次二维码 key、查一次状态、生成二维码。 */
private suspend fun runLoginSmoke(): Int {
    return try {
        val transport = CoreQrTransport()
        val key = transport.fetchKey()
        val first = transport.poll(key)
        println("$WINDOW_TITLE $APP_VERSION")
        println("login.qrKey=${key.take(8)}…（共 ${key.length} 位）")
        println("login.qrUrl=" + qrLoginUrl(key))
        println("login.pollCode=${first.code} cookies=${first.cookies.keys}")
        val qr = runCatching { qrCodeImage(qrLoginUrl(key), 128) }
        println("login.qrImage=" + qr.fold({ "ok" }, { "failed: ${it.message}" }))
        0
    } catch (error: Exception) {
        println("login.failed=" + (error.message ?: error::class.simpleName))
        1
    }
}

fun main(args: Array<String>) {
    // 无界面实验下载器：`--experiment` 路由到 ExperimentMain，不创建窗口、不抢单实例锁。
    if (args.contains("--experiment")) {
        exitProcess(ExperimentMain.run(args))
    }

    // 供构建脚本与 CI 在无窗口环境验证 :core 能在桌面 classpath 上运行。
    if (args.contains("--smoke")) {
        println("$WINDOW_TITLE $APP_VERSION")
        println("core.fileName=" + CoreFacts.fileName)
        println("core.eapi=" + CoreFacts.eapiPreview)
        return
    }

    if (args.contains("--login-smoke")) {
        exitProcess(kotlinx.coroutines.runBlocking { runLoginSmoke() })
    }

    // 单实例：拿不到锁说明已有实例在跑，发一次 SHOW 就退出。
    val singleInstance = SingleInstance()
    if (!singleInstance.acquire()) {
        val signalled = singleInstance.signalExisting()
        println(if (signalled) "Hachimi 已在运行，已请求显示现有窗口" else "Hachimi 已在运行")
        return
    }

    val windowStore = WindowStateStore()
    val savedBounds = windowStore.load()

    application {
        val demo = args.contains("--demo")
        val container = remember {
            DesktopAppContainer(
                demoMode = demo,
                demoEmpty = demo && args.contains("--demo-empty"),
                demoPreview = demo && args.contains("--demo-preview"),
            )
        }
        val settings by container.settingsStore.settings.collectAsState()
        val queueItems by container.queueController.items.collectAsState()
        val queueRunning by container.queueController.running.collectAsState()

        val windowState = rememberWindowState(
            position = savedBounds?.let { bounds ->
                if (bounds.x != null && bounds.y != null) {
                    WindowPosition(bounds.x.dp, bounds.y.dp)
                } else {
                    WindowPosition(Alignment.Center)
                }
            } ?: WindowPosition(Alignment.Center),
            size = DpSize(
                (savedBounds?.width ?: defaultWindowWidth().value).dp,
                (savedBounds?.height ?: defaultWindowHeight().value).dp,
            ),
            placement = if (savedBounds?.maximized == true) WindowPlacement.Maximized else WindowPlacement.Floating,
        )

        val windowRef = remember { mutableStateOf<java.awt.Frame?>(null) }
        val showWindow = {
            SwingUtilities.invokeLater {
                windowRef.value?.let { window ->
                    window.isVisible = true
                    window.state = java.awt.Frame.NORMAL
                    window.toFront()
                    window.requestFocus()
                }
            }
        }
        val tray = remember {
            DesktopTray(onShow = { showWindow() }, onExit = { exitApplication() })
        }

        LaunchedEffect(Unit) {
            tray.install(WINDOW_TITLE)
            singleInstance.startServer { showWindow() }
        }

        LaunchedEffect(Unit) {
            container.queueController.summaries.collect { summary ->
                val title = when {
                    summary.failed == 0 -> "下载完成"
                    summary.completed == 0 -> "下载失败"
                    else -> "下载结束"
                }
                val body = buildString {
                    append("完成 ${summary.completed} 首")
                    if (summary.failed > 0) append("，失败 ${summary.failed} 首")
                    if (summary.riskPaused) append("；连续风控已暂停")
                }
                tray.notify(title, body)
            }
        }

        // 任务栏进度：只统计还在队列里的（等待/下载中/暂停）。
        LaunchedEffect(queueItems, queueRunning, windowRef.value) {
            val hwnd = TaskbarProgress.windowHandle(WINDOW_TITLE) ?: return@LaunchedEffect
            val active = queueItems.filter {
                it.status == QueueStatus.WAITING ||
                    it.status == QueueStatus.DOWNLOADING ||
                    it.status == QueueStatus.PAUSED
            }
            if (queueRunning && active.isNotEmpty()) {
                val total = active.size.toLong() * 1000L
                val done = active.sumOf { (it.progress.coerceIn(0f, 1f) * 1000f).toLong() }
                TaskbarProgress.setState(hwnd, TaskbarProgress.STATE_NORMAL)
                TaskbarProgress.setProgress(hwnd, done, total)
            } else {
                TaskbarProgress.setState(hwnd, TaskbarProgress.STATE_NONE)
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                saveWindow(windowStore, windowState)
                tray.remove()
                container.close()
                singleInstance.close()
            }
        }

        Window(
            onCloseRequest = {
                if (settings.closeBehavior == CloseBehavior.MINIMIZE_TO_TRAY) {
                    windowRef.value?.isVisible = false
                } else {
                    saveWindow(windowStore, windowState)
                    exitApplication()
                }
            },
            title = WINDOW_TITLE,
            state = windowState,
            icon = appIcon,
        ) {
            SideEffect { windowRef.value = window }
            HachimiTheme(settings.themeMode) {
                Surface(Modifier.fillMaxSize()) {
                    AppShell(container, window)
                }
            }
        }
    }
}

/** 窗口 / 任务栏图标，来自打包进 jar 的 PNG；读不到就退回系统默认图标。 */
private val appIcon: Painter? by lazy {
    runCatching {
        val bytes = object {}.javaClass.getResourceAsStream("/app-icon.png")?.readBytes()
            ?: return@runCatching null
        BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }.getOrNull()
}

private fun saveWindow(store: WindowStateStore, state: androidx.compose.ui.window.WindowState) {
    runCatching {
        store.save(
            WindowBounds(
                x = state.position.x.value,
                y = state.position.y.value,
                width = state.size.width.value,
                height = state.size.height.value,
                maximized = state.placement == WindowPlacement.Maximized,
            ),
        )
    }
}

private enum class ShellTab(val label: String) {
    QUEUE("下载队列"),
    SEARCH("搜索"),
    HISTORY("下载历史"),
    ACCOUNT("账号"),
    SETTINGS("设置"),
    ABOUT("关于"),
}

/** 按屏幕可用尺寸给默认窗口大小，避免在 1366×768 这类屏幕上窗口超出边界。 */
private fun screenSizeDp(): Pair<Double, Double> {
    val config = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
        .defaultScreenDevice.defaultConfiguration
    val scale = config.defaultTransform.scaleX.takeIf { it > 0.0 } ?: 1.0
    return config.bounds.width / scale to config.bounds.height / scale
}

private fun defaultWindowWidth(): Dp {
    val (width, _) = screenSizeDp()
    return (width - 60).coerceIn(720.0, 1120.0).dp
}

private fun defaultWindowHeight(): Dp {
    val (_, height) = screenSizeDp()
    return (height - 60).coerceIn(420.0, 760.0).dp
}

@Composable
private fun AppShell(container: DesktopAppContainer, window: java.awt.Window) {
    var tab by remember { mutableStateOf(ShellTab.QUEUE) }
    val loginState by container.loginController.state.collectAsState()
    val loggedIn = loginState is QrLoginState.Success

    // 拖链接进窗口 → 切到队列页并弹出预览。
    DisposableEffect(window) {
        val target = DropTarget(
            window,
            DnDConstants.ACTION_COPY,
            object : DropTargetAdapter() {
                override fun dragOver(event: DropTargetDragEvent) {
                    if (event.transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                        event.acceptDrag(DnDConstants.ACTION_COPY)
                    } else {
                        event.rejectDrag()
                    }
                }

                override fun dragEnter(event: DropTargetDragEvent) {
                    dragOver(event)
                }

                override fun drop(event: DropTargetDropEvent) {
                    event.acceptDrop(DnDConstants.ACTION_COPY)
                    val text = runCatching { extractDroppedText(event) }.getOrNull()
                    event.dropComplete(!text.isNullOrBlank())
                    if (!text.isNullOrBlank()) {
                        tab = ShellTab.QUEUE
                        container.queueController.previewLinks(text)
                    }
                }

                override fun dropActionChanged(event: DropTargetDragEvent) = Unit
                override fun dragExit(event: DropTargetEvent) = Unit
            },
            true,
        )
        window.dropTarget = target
        onDispose { window.dropTarget = null }
    }

    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(190.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 20.dp),
        ) {
            Text(
                "Hachimi",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Text(
                "桌面版 · 批量下载",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(20.dp))
            ShellTab.entries.forEach { item ->
                val selected = tab == item
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .clickable { tab = item }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                if (loggedIn) {
                    "已登录：" + (loginState as QrLoginState.Success).session.nickname.ifBlank { "账号" }
                } else {
                    "未登录 · 去「账号」扫码"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (loggedIn) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "v$APP_VERSION",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }

        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (tab) {
                ShellTab.QUEUE -> QueuePage(container)
                ShellTab.SEARCH -> SearchPage(container)
                ShellTab.HISTORY -> HistoryPage(container)
                ShellTab.ACCOUNT -> AccountPage(container)
                ShellTab.SETTINGS -> SettingsPage(container.settingsStore)
                ShellTab.ABOUT -> AboutPage()
            }
        }
    }
}

private fun extractDroppedText(event: DropTargetDropEvent): String? {
    val transferable = event.transferable
    val flavors = buildList {
        runCatching { DataFlavor("text/uri-list;class=java.lang.String") }.getOrNull()?.let(::add)
        runCatching { DataFlavor("text/plain;class=java.lang.String") }.getOrNull()?.let(::add)
        add(DataFlavor.stringFlavor)
    }
    flavors.firstOrNull { transferable.isDataFlavorSupported(it) }?.let { flavor ->
        val raw = runCatching { transferable.getTransferData(flavor) as? String }.getOrNull()
        if (!raw.isNullOrBlank()) return raw
    }
    return null
}

@Composable
private fun AccountPage(container: DesktopAppContainer) {
    val settings by container.settingsStore.settings.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Text(
            "账号",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp),
        )
        Text(
            "扫码登录后，VIP / 无损歌曲才能取到下载链接；登录态用 Windows DPAPI 加密后只保存在本机。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
        )
        LoginPage(container.loginController, settings.themeMode)
    }
}
