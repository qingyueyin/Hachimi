package com.qing.hachimi.desktop.login

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 扫码登录状态机。网络与落盘都走注入的 [QrTransport] / [LoginStore]，
 * 所以「等待 → 待确认 → 成功 / 过期 → 刷新」可以在单测里用假响应完整跑一遍。
 */
internal class QrLoginController(
    private val transport: QrTransport,
    private val store: LoginStore,
) {
    private val _state = MutableStateFlow<QrLoginState>(QrLoginState.Preparing)
    val state: StateFlow<QrLoginState> = _state.asStateFlow()

    private val mutex = Mutex()

    /** 启动时先用落盘登录态顶上来，再向服务器核对昵称；没有登录态就取新二维码。 */
    suspend fun start() {
        val saved = runCatching { withContext(Dispatchers.IO) { store.load() } }.getOrNull()
        if (saved != null && saved.isLoggedIn) {
            _state.value = QrLoginState.Success(saved)
            refreshProfile(saved)
        } else {
            refresh()
        }
    }

    /** 取新 key 并进入等待扫码；过期后点「刷新二维码」也走这里。 */
    suspend fun refresh() = mutex.withLock {
        _state.value = QrLoginState.Preparing
        runCatching { withContext(Dispatchers.IO) { transport.fetchKey() } }
            .onSuccess { key ->
                _state.value = QrLoginState.Waiting(key = key, qrUrl = qrLoginUrl(key))
            }
            .onFailure { error ->
                _state.value = QrLoginState.Failed(
                    "获取二维码失败：${error.message ?: error::class.simpleName}",
                )
            }
    }

    /** 2 秒一次的状态查询；只在等待/待确认阶段有意义，其余状态直接返回。 */
    suspend fun pollOnce() = mutex.withLock {
        val current = _state.value as? QrLoginState.Waiting ?: return@withLock
        val result = runCatching { withContext(Dispatchers.IO) { transport.poll(current.key) } }.getOrElse { error ->
            _state.value = current.copy(
                lastError = "状态查询失败，稍后重试：${error.message ?: error::class.simpleName}",
            )
            return@withLock
        }

        when (result.code) {
            801 -> _state.value = current.copy(phase = QrPhase.WAITING, lastError = null)
            802 -> _state.value = current.copy(phase = QrPhase.SCANNED, lastError = null)
            800 -> _state.value = QrLoginState.Expired(current.key)
            803 -> completeLogin(result.cookies)
            else -> _state.value = current.copy(
                lastError = "未知状态码 ${result.code}" + if (result.message.isBlank()) "" else "（${result.message}）",
            )
        }
    }

    /** 退出登录：清掉桌面端落盘的 Cookie，并立刻给出一张新二维码。 */
    suspend fun logout() {
        runCatching { withContext(Dispatchers.IO) { store.clear() } }
        refresh()
    }

    /**
     * 用手机端导出的账户文本登录：解析 → 落盘 → 进入已登录，再顺手刷新昵称头像。
     * 刷新失败只影响昵称头像，不影响已经生效的登录态。
     */
    suspend fun importBackup(text: String): Result<Unit> = mutex.withLock {
        val session = AccountBackup.parse(text).getOrElse { error ->
            return@withLock Result.failure(error)
        }
        val saveError = runCatching {
            withContext(Dispatchers.IO) { store.save(session) }
        }.exceptionOrNull()
        if (saveError != null) {
            return@withLock Result.failure(
                IllegalStateException(
                    "保存登录态失败：${saveError.message ?: saveError::class.simpleName}",
                    saveError,
                ),
            )
        }
        _state.value = QrLoginState.Success(session)
        refreshProfile(session)
        Result.success(Unit)
    }

    private suspend fun completeLogin(cookies: Map<String, String>) {
        if (cookies["MUSIC_U"].isNullOrBlank()) {
            _state.value = QrLoginState.Failed("登录成功但没拿到 MUSIC_U，未保存登录态")
            return
        }
        val profile = runCatching { withContext(Dispatchers.IO) { transport.profile(cookies) } }.getOrNull()
        val session = LoginSession(
            cookies = cookies,
            userId = profile?.userId ?: 0L,
            nickname = profile?.nickname.orEmpty(),
            avatarUrl = profile?.avatarUrl.orEmpty(),
        )
        // 落盘失败要让用户看见：登录态没写进本机，重启后就得重新扫码。
        val saveError = runCatching {
            withContext(Dispatchers.IO) { store.save(session) }
        }.exceptionOrNull()
        if (saveError != null) {
            _state.value = QrLoginState.Failed(
                "登录成功但保存登录态失败（${saveError.message ?: saveError::class.simpleName}），请重新扫码",
            )
            return
        }
        _state.value = QrLoginState.Success(session)
    }

    private suspend fun refreshProfile(saved: LoginSession) {
        val profile = runCatching { withContext(Dispatchers.IO) { transport.profile(saved.cookies) } }.getOrNull() ?: return
        if (!profile.isLoggedIn) return
        val session = saved.copy(
            userId = profile.userId,
            nickname = profile.nickname,
            avatarUrl = profile.avatarUrl,
        )
        runCatching { withContext(Dispatchers.IO) { store.save(session) } }
        _state.value = QrLoginState.Success(session)
    }
}
