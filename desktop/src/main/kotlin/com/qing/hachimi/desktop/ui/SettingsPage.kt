@file:OptIn(ExperimentalLayoutApi::class)

package com.qing.hachimi.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qing.hachimi.data.local.FolderNamingFormat
import com.qing.hachimi.data.local.NamingFormat
import com.qing.hachimi.desktop.data.AppSettings
import com.qing.hachimi.desktop.data.AppSettingsStore
import com.qing.hachimi.desktop.data.CloseBehavior
import com.qing.hachimi.desktop.data.DuplicatePolicy
import com.qing.hachimi.desktop.data.ThemeMode
import java.io.File
import javax.swing.JFileChooser

@Composable
internal fun SettingsPage(store: AppSettingsStore) {
    val settings by store.settings.collectAsState()
    var downloadDir by remember(settings) { mutableStateOf(settings.downloadDir) }
    var concurrency by remember(settings) { mutableStateOf(settings.concurrentDownloads) }
    var speedLimit by remember(settings) { mutableStateOf(settings.speedLimitKBps.toString()) }
    var quality by remember(settings) { mutableStateOf(settings.quality) }
    var namingFormat by remember(settings) { mutableStateOf(settings.namingFormat) }
    var customTemplate by remember(settings) { mutableStateOf(settings.customNamingTemplate) }
    var folderFormat by remember(settings) { mutableStateOf(settings.folderNamingFormat) }
    var duplicatePolicy by remember(settings) { mutableStateOf(settings.duplicatePolicy) }
    var folderByQuality by remember(settings) { mutableStateOf(settings.folderByQuality) }
    var closeBehavior by remember(settings) { mutableStateOf(settings.closeBehavior) }
    var themeMode by remember(settings) { mutableStateOf(settings.themeMode) }
    var saved by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text("设置", style = MaterialTheme.typography.headlineSmall)
        Text(
            "下载目录、并发、限速与命名规则。目录 / 音质 / 命名对下一次取链生效；并发数在重启应用后生效。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )

        SettingCard("下载目录") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = downloadDir,
                    onValueChange = { downloadDir = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("保存位置") },
                )
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = {
                    chooseDirectory(downloadDir)?.let { downloadDir = it }
                }) {
                    Text("选择…")
                }
            }
        }

        SettingCard("下载") {
            Text("同时下载歌曲数（1–3）", style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = concurrency.toFloat(),
                    onValueChange = { concurrency = it.toInt().coerceIn(1, 3) },
                    valueRange = 1f..3f,
                    steps = 1,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text("$concurrency", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = speedLimit,
                onValueChange = { value -> speedLimit = value.filter(Char::isDigit).take(6) },
                label = { Text("限速（KB/s，0 表示不限速）") },
                singleLine = true,
                modifier = Modifier.width(260.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text("音质", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                QUALITY_OPTIONS.forEach { (value, label) ->
                    FilterChip(
                        selected = quality == value,
                        onClick = { quality = value },
                        label = { Text(label) },
                    )
                }
            }
        }

        SettingCard("命名") {
            Text("文件名格式", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                NamingFormat.entries.forEach { format ->
                    FilterChip(
                        selected = namingFormat == format,
                        onClick = { namingFormat = format },
                        label = { Text(format.label) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = customTemplate,
                onValueChange = { customTemplate = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("自定义模板（留空则用上面的格式）") },
                supportingText = {
                    Text("可用变量：\${name} \${artists} \${album} \${quality}")
                },
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Text("子目录", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FolderNamingFormat.entries.forEach { format ->
                    FilterChip(
                        selected = folderFormat == format,
                        onClick = { folderFormat = format },
                        label = { Text(format.label) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = folderByQuality, onCheckedChange = { folderByQuality = it })
                Text("再按音质分子目录（无损 / 极高 …）", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(12.dp))
            Text("同名文件", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DuplicatePolicy.entries.forEach { policy ->
                    FilterChip(
                        selected = duplicatePolicy == policy,
                        onClick = { duplicatePolicy = policy },
                        label = { Text(policy.label) },
                    )
                }
            }
            Text(
                "下载前检查目标文件：跳过已存在 / 覆盖 / 自动追加 (2)(3) 后缀。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        SettingCard("窗口") {
            Text("关闭窗口时", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CloseBehavior.entries.forEach { behavior ->
                    FilterChip(
                        selected = closeBehavior == behavior,
                        onClick = { closeBehavior = behavior },
                        label = { Text(behavior.label) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("主题", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = themeMode == mode,
                        onClick = { themeMode = mode },
                        label = { Text(mode.label) },
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                val limit = speedLimit.toIntOrNull()?.coerceAtLeast(0) ?: 0
                store.update {
                    AppSettings(
                        downloadDir = downloadDir.trim(),
                        concurrentDownloads = concurrency.coerceIn(1, 3),
                        speedLimitKBps = limit,
                        quality = quality,
                        namingFormat = namingFormat,
                        customNamingTemplate = customTemplate,
                        folderNamingFormat = folderFormat,
                        duplicatePolicy = duplicatePolicy,
                        folderByQuality = folderByQuality,
                        closeBehavior = closeBehavior,
                        themeMode = themeMode,
                    )
                }
                saved = "已保存。并发数改动在重启应用后生效。"
            }) {
                Text("保存设置")
            }
            saved?.let {
                Spacer(Modifier.width(12.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
    Scrollbar(scrollState)
    }
}

@Composable
private fun SettingCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

private fun chooseDirectory(initial: String): String? {
    val chooser = JFileChooser().apply {
        dialogTitle = "选择下载目录"
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        currentDirectory = initial.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isDirectory }
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else {
        null
    }
}

private val QUALITY_OPTIONS = listOf(
    "standard" to "标准",
    "higher" to "较高",
    "exhigh" to "极高",
    "lossless" to "无损",
)
