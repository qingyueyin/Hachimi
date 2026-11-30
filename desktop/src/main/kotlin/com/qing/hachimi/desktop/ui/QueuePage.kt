package com.qing.hachimi.desktop.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.desktop.DesktopAppContainer
import com.qing.hachimi.desktop.download.DownloadLayout
import com.qing.hachimi.desktop.platform.DesktopFiles
import com.qing.hachimi.desktop.queue.DownloadQueueController
import com.qing.hachimi.desktop.queue.QueueItem
import com.qing.hachimi.desktop.queue.QueueStatus
import kotlinx.coroutines.launch
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

private enum class QueueFilter(val label: String) {
    ALL("全部"),
    DOWNLOADING("下载中"),
    COMPLETED("完成"),
    FAILED("失败"),
    PAUSED("已暂停"),
}

private val QUICK_QUALITIES = listOf("standard", "higher", "exhigh", "lossless")

@Composable
internal fun QueuePage(container: DesktopAppContainer) {
    val controller = container.queueController
    val items by controller.items.collectAsState()
    val running by controller.running.collectAsState()
    val message by controller.message.collectAsState()
    val busy by controller.busy.collectAsState()
    val riskRemaining by controller.riskRemaining.collectAsState()
    val preview by controller.preview.collectAsState()
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(QueueFilter.ALL) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var lastClickedIndex by remember { mutableStateOf(-1) }
    val listState = rememberLazyListState()

    val completed = items.count { it.status == QueueStatus.COMPLETED }
    val failed = items.count { it.status == QueueStatus.FAILED }
    val downloading = items.count { it.status == QueueStatus.DOWNLOADING }
    val visible = when (filter) {
        QueueFilter.ALL -> items
        QueueFilter.DOWNLOADING -> items.filter { it.status == QueueStatus.DOWNLOADING }
        QueueFilter.COMPLETED -> items.filter { it.status == QueueStatus.COMPLETED }
        QueueFilter.FAILED -> items.filter { it.status == QueueStatus.FAILED }
        QueueFilter.PAUSED -> items.filter { it.status == QueueStatus.PAUSED }
    }
    val selectedItems = items.filter { it.songId in selected }
    val pendingItems = items.filter { it.status != QueueStatus.COMPLETED }
    val estimatedTotal = pendingItems.sumOf { it.estimatedBytes }
    val totalSpeed = items.filter { it.status == QueueStatus.DOWNLOADING }.sumOf { it.speedKBps.toDouble() }
    val remainingSeconds = if (totalSpeed > 0.0) {
        val bytesLeft = pendingItems.sumOf {
            (it.estimatedBytes * (1f - it.progress.coerceIn(0f, 1f))).toDouble()
        }
        (bytesLeft / (totalSpeed * 1024.0)).toLong()
    } else {
        0L
    }

    preview?.let { state ->
        PreviewDialog(
            state = state,
            defaultQuality = container.settingsStore.settings.value.quality,
            themeMode = container.settingsStore.settings.value.themeMode,
            onCancel = controller::cancelPreview,
            onConfirm = { ids, quality -> controller.enqueuePreview(ids, quality) },
        )
    }

    var menuSongId by remember { mutableStateOf<Long?>(null) }
    var menuAnchor by remember { mutableStateOf(Offset.Zero) }
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    var pageSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                pageOrigin = it.positionInWindow()
                pageSize = it.size
            },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("下载队列", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (running) "运行中" else "空闲",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (running) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "共 ${items.size} 首 · 下载中 $downloading · 完成 $completed · 失败 $failed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Text(
                    buildString {
                        append("预估占用 ${DownloadLayout.formatBytes(estimatedTotal)}")
                        if (totalSpeed > 0.0) {
                            append(" · 总速度 ${formatSpeed(totalSpeed.toFloat())}")
                            append(" · 剩余 ${DownloadLayout.formatRemaining(remainingSeconds)}")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                label = { Text("粘贴网易云链接（歌单 / 专辑 / 歌手 / 单曲，可多行）") },
                placeholder = { Text("https://music.163.com/playlist?id=…") },
            )

            Spacer(Modifier.height(8.dp))

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Button(
                    onClick = { scope.launch { controller.loadPreview(input) } },
                    enabled = !busy && input.isNotBlank(),
                ) {
                    Text(if (busy) "解析中…" else "解析并预览")
                }
                TextButton(onClick = { input = "" }, enabled = input.isNotBlank()) {
                    Text("清空输入")
                }
                OutlinedButton(onClick = controller::startAll, enabled = items.any { it.status == QueueStatus.WAITING }) {
                    Text("开始")
                }
                OutlinedButton(onClick = controller::pauseAll, enabled = downloading > 0) {
                    Text("暂停")
                }
                OutlinedButton(onClick = controller::resumeAll, enabled = items.any { it.status == QueueStatus.PAUSED }) {
                    Text("继续")
                }
                OutlinedButton(onClick = controller::retryFailed, enabled = failed > 0) {
                    Text("重试失败")
                }
                OutlinedButton(onClick = controller::clearCompleted, enabled = completed > 0) {
                    Text("清空已完成")
                }
            }

            message?.let { text ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = controller::clearMessage) { Text("知道了") }
                }
            }

            riskRemaining?.let { remaining ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "连续 3 次风控拦截（-460），队列已暂停；剩余 $remaining 首。稍后再点「继续」。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = controller::resumeAll) {
                            Text("继续")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QueueFilter.entries.forEach { entry ->
                    val count = when (entry) {
                        QueueFilter.ALL -> items.size
                        QueueFilter.DOWNLOADING -> downloading
                        QueueFilter.COMPLETED -> completed
                        QueueFilter.FAILED -> failed
                        QueueFilter.PAUSED -> items.count { it.status == QueueStatus.PAUSED }
                    }
                    FilterChip(
                        selected = filter == entry,
                        onClick = { filter = entry },
                        label = { Text("${entry.label} $count") },
                    )
                }
            }

            if (selected.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "已选 ${selected.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    BatchAction("暂停", MaterialTheme.colorScheme.onPrimaryContainer, selectedItems.any { it.status == QueueStatus.DOWNLOADING }) {
                        controller.pauseItems(selected)
                    }
                    BatchAction("继续", MaterialTheme.colorScheme.onPrimaryContainer, selectedItems.any { it.status == QueueStatus.PAUSED }) {
                        controller.resumeItems(selected)
                    }
                    BatchAction("重试", MaterialTheme.colorScheme.onPrimaryContainer, selectedItems.any { it.status == QueueStatus.FAILED }) {
                        controller.retryItems(selected)
                    }
                    BatchAction("移除", MaterialTheme.colorScheme.onPrimaryContainer, true) {
                        controller.removeItems(selected)
                        selected = emptySet()
                    }
                    BatchAction("取消选择", MaterialTheme.colorScheme.onPrimaryContainer, true) {
                        selected = emptySet()
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            QueueHeader()
            HorizontalDivider()
            if (visible.isEmpty()) {
                EmptyQueue(filter)
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        itemsIndexed(visible, key = { _, item -> item.songId }) { index, item ->
                            val isSelected = item.songId in selected
                            QueueRow(
                                item = item,
                                controller = controller,
                                selected = isSelected,
                                onMenu = { anchor ->
                                    menuAnchor = anchor
                                    menuSongId = item.songId
                                },
                                onSelect = { ctrl, shift ->
                                    val id = item.songId
                                    selected = when {
                                        shift && lastClickedIndex >= 0 -> {
                                            val from = lastClickedIndex.coerceIn(0, visible.lastIndex)
                                            val range = if (from <= index) from..index else index..from
                                            selected + range.map { visible[it].songId }
                                        }
                                        ctrl -> if (id in selected) selected - id else selected + id
                                        else -> if (selected == setOf(id)) emptySet() else setOf(id)
                                    }
                                    lastClickedIndex = index
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                    ListScrollbar(listState)
                }
            }
        }

        // context menu drawn inside the window
        val menuItem = menuSongId?.let { id -> items.firstOrNull { it.songId == id } }
        if (menuItem != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(menuItem.songId) {
                        detectTapGestures { menuSongId = null }
                    },
            )
            RowContextMenu(
                item = menuItem,
                anchor = menuAnchor - pageOrigin,
                bounds = pageSize,
                controller = controller,
                onDismiss = { menuSongId = null },
            )
        }
    }
}

@Composable
private fun QueueHeader() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(34.dp))
        HeaderText("歌曲", Modifier.weight(2.2f))
        HeaderText("歌手", Modifier.weight(1.2f))
        HeaderText("音质", Modifier.width(48.dp))
        HeaderText("大小", Modifier.width(64.dp))
        HeaderText("状态", Modifier.width(56.dp))
        HeaderText("进度", Modifier.weight(2.4f))
        HeaderText("操作", Modifier.width(90.dp))
    }
}

@Composable
private fun HeaderText(text: String, modifier: Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    item: QueueItem,
    controller: DownloadQueueController,
    selected: Boolean,
    onMenu: (Offset) -> Unit,
    onSelect: (ctrl: Boolean, shift: Boolean) -> Unit,
) {
    var rowOrigin by remember { mutableStateOf(Offset.Zero) }
    val rowBackground = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .background(rowBackground)
                .onGloballyPositioned { rowOrigin = it.positionInWindow() }
                .onPointerEvent(PointerEventType.Press) { event ->
                    when (event.button) {
                        PointerButton.Secondary -> {
                            val local = event.changes.firstOrNull()?.position ?: Offset.Zero
                            onMenu(rowOrigin + local)
                        }
                        PointerButton.Primary -> {
                            onSelect(event.keyboardModifiers.isCtrlPressed, event.keyboardModifiers.isShiftPressed)
                        }
                        else -> Unit
                    }
                }
                .padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onSelect(true, false) },
                modifier = Modifier.width(34.dp),
            )
            Column(Modifier.weight(2.2f).padding(end = 8.dp)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.errorCategory?.let { category ->
                    Text(
                        "${category.label} · ${item.errorMessage.orEmpty()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                item.artists,
                modifier = Modifier.weight(1.2f).padding(end = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.qualityLabel,
                modifier = Modifier.width(48.dp),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                DownloadLayout.formatBytes(item.estimatedBytes),
                modifier = Modifier.width(64.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(Modifier.width(56.dp)) { StatusChip(item.status) }
            Column(Modifier.weight(2.4f).padding(end = 10.dp)) {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        progressPercent(item),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (item.speedKBps > 0f) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            formatSpeed(item.speedKBps),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                remainingLine(item)?.let { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(Modifier.width(90.dp)) {
                when (item.status) {
                    QueueStatus.WAITING -> {
                        CompactButton("开始") { controller.startItem(item.songId) }
                        CompactButton("移除") { controller.remove(item.songId) }
                    }
                    QueueStatus.DOWNLOADING -> {
                        CompactButton("暂停") { controller.pauseItem(item.songId) }
                    }
                    QueueStatus.PAUSED -> {
                        CompactButton("继续") { controller.resumeItem(item.songId) }
                        CompactButton("移除") { controller.remove(item.songId) }
                    }
                    QueueStatus.FAILED -> {
                        CompactButton("重试") { controller.retryItem(item.songId) }
                        CompactButton("移除") { controller.remove(item.songId) }
                    }
                    QueueStatus.COMPLETED -> {
                        CompactButton("打开") {
                            item.filePath?.let(DesktopFiles::revealFile)
                        }
                        CompactButton("移除") { controller.remove(item.songId) }
                    }
                }
            }
        }
    }
}

private val MENU_WIDTH = 200.dp
private val MENU_ROW_HEIGHT = 34.dp

/**
 * 队列行的右键菜单。
 * 直接画在窗口内（不用 DropdownMenu 的独立弹层窗口），深浅色下都是不透明底色。
 */
@Composable
private fun RowContextMenu(
    item: QueueItem,
    anchor: Offset,
    bounds: IntSize,
    controller: DownloadQueueController,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val widthPx = with(density) { MENU_WIDTH.toPx() }
    val heightPx = with(density) { (MENU_ROW_HEIGHT * 8 + 12.dp).toPx() }
    val maxX = (bounds.width - widthPx - 8f).coerceAtLeast(8f)
    val maxY = (bounds.height - heightPx - 8f).coerceAtLeast(8f)
    val x = anchor.x.coerceIn(8f, maxX)
    val y = anchor.y.coerceIn(8f, maxY)

    Surface(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .width(MENU_WIDTH)
            .shadow(14.dp, RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            MenuAction("打开所在文件夹", enabled = !item.filePath.isNullOrBlank()) {
                onDismiss()
                item.filePath?.let(DesktopFiles::revealFile)
            }
            MenuAction("复制歌曲链接") {
                onDismiss()
                copyToClipboard("https://music.163.com/song?id=${item.songId}")
            }
            QUICK_QUALITIES.forEach { quality ->
                val label = NeteaseApi.QUALITY_MAP[quality] ?: quality
                MenuAction(
                    text = if (quality == item.quality) "音质：$label（当前）" else "音质改为 $label",
                    enabled = item.status != QueueStatus.DOWNLOADING,
                ) {
                    onDismiss()
                    controller.setQuality(item.songId, quality)
                }
            }
            MenuAction("重试", enabled = item.status == QueueStatus.FAILED) {
                onDismiss()
                controller.retryItem(item.songId)
            }
            MenuAction("移除") {
                onDismiss()
                controller.remove(item.songId)
            }
        }
    }
}

@Composable
private fun MenuAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val color = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

private fun progressPercent(item: QueueItem): String = "${(item.progress * 100).toInt()}%"

private fun remainingLine(item: QueueItem): String? {
    if (item.status != QueueStatus.DOWNLOADING || item.speedKBps <= 0f) return null
    if (item.estimatedBytes <= 0L) return null
    val bytesLeft = (item.estimatedBytes * (1f - item.progress.coerceIn(0f, 1f))).toLong()
    val seconds = (bytesLeft / (item.speedKBps * 1024f)).toLong()
    return "剩余 " + DownloadLayout.formatRemaining(seconds)
}

private fun formatSpeed(kbps: Float): String =
    if (kbps >= 1024f) "%.1f MB/s".format(kbps / 1024f) else "%.0f KB/s".format(kbps)

@Composable
private fun StatusChip(status: QueueStatus) {
    val color = when (status) {
        QueueStatus.COMPLETED -> MaterialTheme.colorScheme.primary
        QueueStatus.FAILED -> MaterialTheme.colorScheme.error
        QueueStatus.DOWNLOADING -> MaterialTheme.colorScheme.tertiary
        QueueStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
        QueueStatus.WAITING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(status.label, style = MaterialTheme.typography.labelMedium, color = color)
}

@Composable
private fun EmptyQueue(filter: QueueFilter) {
    Column(
        Modifier.fillMaxSize().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            when (filter) {
                QueueFilter.ALL -> "队列是空的：把歌单 / 专辑 / 歌手 / 单曲链接粘贴到上面"
                else -> "「${filter.label}」里没有任务"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BatchAction(
    text: String,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = color,
            disabledContentColor = color.copy(alpha = 0.4f),
        ),
    ) {
        Text(text)
    }
}

@Composable
private fun CompactButton(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

private fun copyToClipboard(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}
