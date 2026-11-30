package com.qing.hachimi.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qing.hachimi.data.local.DownloadRecord
import com.qing.hachimi.data.model.Song
import com.qing.hachimi.desktop.DemoData
import com.qing.hachimi.desktop.DesktopAppContainer
import com.qing.hachimi.desktop.platform.DesktopFiles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 下载历史：完成记录列表，可打开所在文件夹、重新下载、删记录、清空记录（都不删文件）。 */
/** 历史页只显示所在目录的尾部两级，避免长路径把整列挤爆。 */
private fun shortPath(filePath: String): String {
    val parts = filePath.split('\\').filter { it.isNotBlank() }
    val dirs = parts.dropLast(1)
    return when {
        dirs.isEmpty() -> filePath
        dirs.size <= 2 -> dirs.joinToString("\\")
        else -> "…\\" + dirs.takeLast(2).joinToString("\\")
    }
}

@Composable
internal fun HistoryPage(container: DesktopAppContainer) {
    val controller = container.queueController
    var records by remember { mutableStateOf<List<DownloadRecord>>(emptyList()) }
    val listState = rememberLazyListState()
    var message by remember { mutableStateOf<String?>(null) }
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        records = if (container.demoMode) {
            DemoData.history()
        } else {
            container.historyStore.loadAll().sortedByDescending { it.timestamp }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("下载历史", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Text(
                "共 ${records.size} 条",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = {
                records = container.historyStore.loadAll().sortedByDescending { it.timestamp }
            }) { Text("刷新") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    records.forEach { container.historyStore.remove(it.songId) }
                    records = emptyList()
                    message = "已清空历史记录（音频文件保留）"
                },
                enabled = records.isNotEmpty(),
            ) { Text("清空记录") }
        }

        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text("歌曲", Modifier.weight(3f), style = MaterialTheme.typography.labelMedium)
            Text("歌手", Modifier.weight(1.6f), style = MaterialTheme.typography.labelMedium)
            Text("音质", Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium)
            Text("完成时间", Modifier.width(120.dp), style = MaterialTheme.typography.labelMedium)
            Text("操作", Modifier.width(200.dp), style = MaterialTheme.typography.labelMedium)
        }
        HorizontalDivider()

        if (records.isEmpty()) {
            Text(
                "还没有下载完成的记录。下载完成后会自动出现在这里。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 36.dp),
            )
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                items(records, key = { it.songId }) { record ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(3f).padding(end = 8.dp)) {
                            Text(
                                record.songName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                shortPath(record.filePath),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            record.artists,
                            modifier = Modifier.weight(1.6f).padding(end = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            record.qualityLabel,
                            modifier = Modifier.width(56.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            formatter.format(Date(record.timestamp)),
                            modifier = Modifier.width(120.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.width(200.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(
                                onClick = { DesktopFiles.revealFile(record.filePath) },
                                enabled = record.filePath.isNotBlank(),
                            ) { Text("打开", style = MaterialTheme.typography.labelMedium) }
                            TextButton(onClick = {
                                controller.enqueueSongs(
                                    songs = listOf(
                                        Song(
                                            id = record.songId,
                                            name = record.songName,
                                            artists = record.artists,
                                            album = record.album,
                                            coverUrl = record.coverUrl,
                                        ),
                                    ),
                                    sourceTitle = "下载历史",
                                    sourceKind = "历史",
                                )
                                message = "已把「${record.songName}」重新加入队列"
                            }) { Text("重新下载", style = MaterialTheme.typography.labelMedium) }
                            TextButton(onClick = {
                                container.historyStore.remove(record.songId)
                                records = records.filterNot { it.songId == record.songId }
                            }) { Text("删记录", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            ListScrollbar(listState)
            }
        }
    }
}
