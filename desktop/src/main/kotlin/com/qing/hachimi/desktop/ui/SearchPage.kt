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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qing.hachimi.desktop.DemoData
import com.qing.hachimi.desktop.DesktopAppContainer
import com.qing.hachimi.desktop.download.DownloadLayout
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** 搜索页：按歌名/歌手搜，结果直接入队（走默认音质）。 */
@Composable
internal fun SearchPage(container: DesktopAppContainer) {
    val controller = container.queueController
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    var results by remember {
        mutableStateOf(if (container.demoMode) DemoData.songs else emptyList())
    }
    var loading by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf(if (container.demoMode) "找到 ${DemoData.songs.size} 首" else null)
    }

    fun search() {
        val text = query.trim()
        if (text.isBlank() || loading) return
        loading = true
        status = null
        scope.launch {
            try {
                withTimeout(15_000L) {
                    container.repository.search(text, limit = 50).fold(
                        onSuccess = { songs ->
                            results = songs
                            status = if (songs.isEmpty()) "没有找到「$text」" else "找到 ${songs.size} 首"
                        },
                        onFailure = { error ->
                            status = "搜索失败：${error.message ?: error::class.simpleName}"
                        },
                    )
                }
            } catch (e: Exception) {
                status = "搜索超时，请检查网络后重试"
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Text("搜索", style = MaterialTheme.typography.headlineSmall)
        Text(
            "按歌名或歌手搜索，找到后可以直接加入下载队列。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("歌名 / 歌手") },
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = { search() }, enabled = !loading && query.isNotBlank()) {
                Text(if (loading) "搜索中…" else "搜索")
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    controller.enqueueSongs(results, sourceTitle = "搜索：${query.trim()}", sourceKind = "搜索")
                },
                enabled = results.isNotEmpty(),
            ) { Text("全部加入队列") }
        }

        status?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text("歌曲", Modifier.weight(3f), style = MaterialTheme.typography.labelMedium)
            Text("歌手", Modifier.weight(1.6f), style = MaterialTheme.typography.labelMedium)
            Text("专辑", Modifier.weight(1.8f), style = MaterialTheme.typography.labelMedium)
            Text("时长", Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
            Text("操作", Modifier.width(90.dp), style = MaterialTheme.typography.labelMedium)
        }
        HorizontalDivider()

        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(results, key = { it.id }) { song ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        song.name,
                        modifier = Modifier.weight(3f).padding(end = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artists,
                        modifier = Modifier.weight(1.6f).padding(end = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.album,
                        modifier = Modifier.weight(1.8f).padding(end = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        DownloadLayout.formatDuration(song.duration),
                        modifier = Modifier.width(60.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.width(90.dp), horizontalArrangement = Arrangement.Start) {
                        TextButton(onClick = {
                            controller.enqueueSongs(
                                songs = listOf(song),
                                sourceTitle = "搜索：${query.trim()}",
                                sourceKind = "搜索",
                            )
                        }) { Text("加入队列", style = MaterialTheme.typography.labelMedium) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        ListScrollbar(listState)
        }
    }
}
