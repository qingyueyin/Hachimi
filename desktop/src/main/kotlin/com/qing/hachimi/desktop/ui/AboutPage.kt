package com.qing.hachimi.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qing.hachimi.desktop.APP_VERSION
import com.qing.hachimi.desktop.data.DesktopPaths
import com.qing.hachimi.desktop.platform.DesktopFiles
import javax.swing.JFileChooser

private const val PROJECT_URL = "https://github.com/qingyueyin/Hachimi"

private val LICENSES = listOf(
    "Kotlin / kotlinx.coroutines / kotlinx.serialization — Apache License 2.0",
    "Jetpack Compose (Compose Multiplatform) — Apache License 2.0",
    "OkHttp — Apache License 2.0",
    "org.json — JSON License",
    "ZXing — Apache License 2.0",
    "JNA (jna-platform) — Apache License 2.0 / LGPL 2.1 双许可",
)

@Composable
internal fun AboutPage() {
    var message by remember { mutableStateOf<String?>(null) }
    val dataDir = remember { DesktopPaths.root.toString() }

    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text("关于", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Hachimi 桌面版 · 网易云音乐批量下载",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("版本 v$APP_VERSION", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "批量下载工具：歌单 / 专辑 / 歌手 / 单曲链接解析，多线程分片下载，断点续传。不含播放器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { DesktopFiles.openUrl(PROJECT_URL) }) {
                        Text("打开项目主页")
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        PROJECT_URL,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("数据与日志", style = MaterialTheme.typography.titleMedium)
                Text(
                    "配置、队列、登录态、日志都在 $dataDir（登录态用 Windows DPAPI 加密）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row {
                    OutlinedButton(onClick = { DesktopFiles.openFolder(DesktopPaths.root) }) {
                        Text("打开数据目录")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { DesktopFiles.openFolder(DesktopPaths.logsDir()) }) {
                        Text("打开日志目录")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        val chooser = JFileChooser().apply {
                            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                            dialogTitle = "选择日志导出位置"
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            val zip = DesktopFiles.exportLogs(chooser.selectedFile.toPath())
                            message = if (zip != null) {
                                "日志已导出到 $zip"
                            } else {
                                "导出失败：日志目录为空或没有写权限"
                            }
                        }
                    }) { Text("导出日志…") }
                }
                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("开源许可", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                LICENSES.forEach { line ->
                    Text(
                        "· $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "完整许可文本见各依赖仓库；本项目按原仓库许可分发。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Scrollbar(scrollState)
    }
}
