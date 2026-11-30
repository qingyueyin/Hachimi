package com.qing.hachimi.desktop.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.desktop.data.ThemeMode
import com.qing.hachimi.desktop.download.DownloadLayout
import com.qing.hachimi.desktop.queue.PreviewState

private val QUALITY_OPTIONS = listOf("standard", "higher", "exhigh", "lossless", "hires")

/**
 * 入队前预览：先看到歌名/歌手/时长/音质和预估占用，勾选确认后才进队列。
 * 单独开一个 Dialog 窗口，列表长了也不会挤压主界面。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreviewDialog(
    state: PreviewState,
    defaultQuality: String,
    themeMode: ThemeMode,
    onCancel: () -> Unit,
    onConfirm: (Set<Long>, String) -> Unit,
) {
    val entries = state.entries
    val listState = rememberLazyListState()
    var selected by remember(entries) { mutableStateOf(entries.map { it.song.id }.toSet()) }
    var quality by remember { mutableStateOf(defaultQuality) }
    val qualities = (QUALITY_OPTIONS + defaultQuality).distinct()
    val estimated = entries
        .filter { it.song.id in selected }
        .sumOf { DownloadLayout.estimateBytes(it.song.duration, quality) }

    val dialogState = rememberDialogState(size = DpSize(760.dp, 430.dp))

    DialogWindow(onCloseRequest = onCancel, state = dialogState, title = "入队预览") {
        HachimiTheme(themeMode) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(18.dp)) {
                    Text("入队预览", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "共 ${entries.size} 首，已勾选 ${selected.size} 首；预估占用 ${DownloadLayout.formatBytes(estimated)}（按音质估算，实际以文件为准）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (state.errors.isNotEmpty()) {
                        Text(
                            state.errors.joinToString("；"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("音质：", style = MaterialTheme.typography.bodySmall)
                        FlowRow(
                            Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            qualities.forEach { option ->
                                FilterChip(
                                    selected = quality == option,
                                    onClick = { quality = option },
                                    label = { Text(NeteaseApi.QUALITY_MAP[option] ?: option) },
                                )
                            }
                        }
                        TextButton(onClick = { selected = entries.map { it.song.id }.toSet() }) {
                            Text("全选")
                        }
                        TextButton(onClick = {
                            selected = entries.map { it.song.id }.toSet() - selected
                        }) {
                            Text("反选")
                        }
                    }

                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.width(40.dp))
                        Text("歌曲", Modifier.weight(3f), style = MaterialTheme.typography.labelMedium)
                        Text("歌手", Modifier.weight(1.6f), style = MaterialTheme.typography.labelMedium)
                        Text("时长", Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
                        Text("来源", Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium)
                        Text("预估", Modifier.width(78.dp), style = MaterialTheme.typography.labelMedium)
                    }
                    HorizontalDivider()

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        items(entries, key = { it.song.id }) { entry ->
                            val checked = entry.song.id in selected
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { value ->
                                        selected = if (value) selected + entry.song.id else selected - entry.song.id
                                    },
                                    modifier = Modifier.width(40.dp),
                                )
                                Text(
                                    entry.song.name,
                                    modifier = Modifier.weight(3f).padding(end = 6.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    entry.song.artists,
                                    modifier = Modifier.weight(1.6f).padding(end = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    DownloadLayout.formatDuration(entry.song.duration),
                                    modifier = Modifier.width(60.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    entry.sourceTitle.ifBlank { entry.sourceKind },
                                    modifier = Modifier.weight(1.4f).padding(end = 6.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    DownloadLayout.formatBytes(
                                        DownloadLayout.estimateBytes(entry.song.duration, quality),
                                    ),
                                    modifier = Modifier.width(78.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    ListScrollbar(listState)
                    }

                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onCancel) { Text("取消") }
                        Button(
                            onClick = { onConfirm(selected, quality) },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Text("加入队列（${selected.size} 首）")
                        }
                    }
                }
            }
        }
    }
}
