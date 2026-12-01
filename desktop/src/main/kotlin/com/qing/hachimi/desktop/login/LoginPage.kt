package com.qing.hachimi.desktop.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.qing.hachimi.desktop.data.ThemeMode
import com.qing.hachimi.desktop.ui.HachimiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import javax.imageio.ImageIO

internal const val POLL_INTERVAL_MS = 2_000L

/**
 * 「设置」页当前就是登录页：未登录出二维码并轮询，已登录显示昵称/头像。
 * 二维码只用 :core 拿到的 key 在本机渲染，不做接口层二次封装。
 */
@Composable
internal fun LoginPage(controller: QrLoginController, themeMode: ThemeMode) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showImport by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { controller.start() }

    // 每 2 秒查一次；controller 只在等待/待确认状态真正发请求。
    LaunchedEffect(Unit) {
        while (true) {
            delay(POLL_INTERVAL_MS)
            controller.pollOnce()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val current = state) {
            QrLoginState.Preparing -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("正在获取二维码…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            is QrLoginState.Waiting -> WaitingContent(
                waiting = current,
                onRefresh = { scope.launch { controller.refresh() } },
            )

            is QrLoginState.Expired -> {
                Text("二维码已过期", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "二维码有效期约 5 分钟，请刷新后重新扫码。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = { scope.launch { controller.refresh() } }) {
                    Text("刷新二维码")
                }
            }

            is QrLoginState.Success -> LoggedInContent(
                session = current.session,
                onLogout = { scope.launch { controller.logout() } },
            )

            is QrLoginState.Failed -> {
                Text("登录不可用", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(current.message, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(20.dp))
                Button(onClick = { scope.launch { controller.refresh() } }) {
                    Text("重试")
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        HorizontalDivider(Modifier.width(240.dp))
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { showImport = true }) {
            Text("从手机备份导入")
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "手机上「设置 → 账户 → 导出备份数据 → 复制」，然后粘到这里。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }

    if (showImport) {
        ImportBackupDialog(
            controller = controller,
            themeMode = themeMode,
            onClose = { showImport = false },
        )
    }
}

@Composable
private fun ImportBackupDialog(
    controller: QrLoginController,
    themeMode: ThemeMode,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val dialogState = rememberDialogState(size = DpSize(680.dp, 560.dp))

    DialogWindow(
        onCloseRequest = { if (!importing) onClose() },
        state = dialogState,
        title = "从手机备份导入",
    ) {
        HachimiTheme(themeMode) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(18.dp)) {
                    Text("从手机备份导入", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "手机端：设置 → 账户 → 导出备份数据 → 复制，然后把整段文本粘到下面。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp),
                        minLines = 6,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = { Text("=== Hachimi 账户数据 ===\n[MUSIC_U]\n…") },
                        enabled = !importing,
                    )
                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onClose, enabled = !importing) { Text("取消") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                importing = true
                                error = null
                                scope.launch {
                                    controller.importBackup(text).fold(
                                        onSuccess = { onClose() },
                                        onFailure = { error = it.message ?: "导入失败" },
                                    )
                                    importing = false
                                }
                            },
                            enabled = !importing && text.isNotBlank(),
                        ) {
                            if (importing) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (importing) "导入中…" else "导入")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaitingContent(waiting: QrLoginState.Waiting, onRefresh: () -> Unit) {
    val qr = remember(waiting.qrUrl) {
        runCatching { qrCodeImage(waiting.qrUrl) }.getOrNull()
    }
    Text("扫码登录网易云音乐", style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(20.dp))
    if (qr != null) {
        Image(
            bitmap = qr,
            contentDescription = "网易云音乐登录二维码",
            modifier = Modifier.size(240.dp),
        )
    } else {
        Text("二维码生成失败", color = MaterialTheme.colorScheme.error)
    }
    Spacer(Modifier.height(16.dp))
    val status = when (waiting.phase) {
        QrPhase.WAITING -> "等待扫码"
        QrPhase.SCANNED -> "已扫码，请在手机上确认登录"
    }
    Text(status, style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(4.dp))
    Text(
        "打开网易云音乐 App → 左上角扫一扫",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    waiting.lastError?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onRefresh) { Text("刷新二维码") }
}

@Composable
private fun LoggedInContent(session: LoginSession, onLogout: () -> Unit) {
    val avatar = rememberAvatar(session.avatarUrl)
    if (avatar != null) {
        Image(
            bitmap = avatar,
            contentDescription = "头像",
            modifier = Modifier.size(72.dp).clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(12.dp))
    }
    Text(
        session.nickname.ifBlank { "已登录" },
        style = MaterialTheme.typography.headlineSmall,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        if (session.userId > 0) "UID ${session.userId}" else "登录态已保存到本机",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
    TextButton(onClick = onLogout) { Text("退出登录") }
}

@Composable
private fun rememberAvatar(url: String): ImageBitmap? {
    var avatar by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isBlank()) {
            avatar = null
            return@LaunchedEffect
        }
        avatar = withContext(Dispatchers.IO) {
            runCatching {
                val connection = java.net.URI.create(url).toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.inputStream.use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
            }
        }
    }
    return avatar
}

/** 二维码在本机由 key 生成；zxing 只负责编码，不联网。 */
internal fun qrCodeImage(url: String, sizePx: Int = 480): ImageBitmap {
    val hints = mapOf(
        com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8",
        com.google.zxing.EncodeHintType.MARGIN to 4,
    )
    val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
        url,
        com.google.zxing.BarcodeFormat.QR_CODE,
        sizePx,
        sizePx,
        hints,
    )
    val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            image.setRGB(x, y, if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        }
    }
    val png = ByteArrayOutputStream().use { out ->
        ImageIO.write(image, "png", out)
        out.toByteArray()
    }
    return SkiaImage.makeFromEncoded(png).toComposeImageBitmap()
}
