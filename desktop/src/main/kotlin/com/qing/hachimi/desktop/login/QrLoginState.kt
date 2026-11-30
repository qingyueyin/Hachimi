package com.qing.hachimi.desktop.login

/** 设置页扫码区的四种主要状态；[Waiting.phase] 区分「未扫」与「已扫待确认」。 */
internal sealed interface QrLoginState {
    data object Preparing : QrLoginState
    data class Waiting(
        val key: String,
        val qrUrl: String,
        val phase: QrPhase = QrPhase.WAITING,
        val lastError: String? = null,
    ) : QrLoginState

    data class Expired(val key: String) : QrLoginState
    data class Success(val session: LoginSession) : QrLoginState
    data class Failed(val message: String) : QrLoginState
}

internal enum class QrPhase { WAITING, SCANNED }

internal fun qrLoginUrl(key: String): String = "https://music.163.com/login?codekey=$key"
