package com.qing.hachimi.desktop.login

import com.qing.hachimi.data.api.LoginApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrLoginControllerTest {

    @Test
    fun `等待到待确认到成功并落盘`() = runTest {
        val transport = FakeTransport(
            keys = mutableListOf("key-1"),
            polls = mutableListOf(
                QrPollResponse(code = 801),
                QrPollResponse(code = 802),
                QrPollResponse(code = 803, cookies = mapOf("MUSIC_U" to "music-u", "__csrf" to "csrf")),
            ),
        )
        val store = FakeStore()
        val controller = QrLoginController(transport, store)

        controller.start()
        val waiting = controller.state.value as QrLoginState.Waiting
        assertEquals("key-1", waiting.key)
        assertEquals(QrPhase.WAITING, waiting.phase)

        controller.pollOnce()
        assertEquals(QrPhase.WAITING, (controller.state.value as QrLoginState.Waiting).phase)

        controller.pollOnce()
        assertEquals(QrPhase.SCANNED, (controller.state.value as QrLoginState.Waiting).phase)

        controller.pollOnce()
        val success = controller.state.value as QrLoginState.Success
        assertEquals("测试用户", success.session.nickname)
        assertEquals(42L, success.session.userId)
        assertEquals("music-u", store.session?.cookies?.get("MUSIC_U"))
    }

    @Test
    fun `过期后刷新拿到新 key 并可继续登录`() = runTest {
        val transport = FakeTransport(
            keys = mutableListOf("key-1", "key-2"),
            polls = mutableListOf(
                QrPollResponse(code = 800),
                QrPollResponse(code = 802),
                QrPollResponse(code = 803, cookies = mapOf("MUSIC_U" to "music-u")),
            ),
        )
        val store = FakeStore()
        val controller = QrLoginController(transport, store)

        controller.start()
        assertEquals("key-1", (controller.state.value as QrLoginState.Waiting).key)

        controller.pollOnce()
        val expired = controller.state.value as QrLoginState.Expired
        assertEquals("key-1", expired.key)

        controller.refresh()
        val refreshed = controller.state.value as QrLoginState.Waiting
        assertEquals("key-2", refreshed.key)
        assertEquals(QrPhase.WAITING, refreshed.phase)

        controller.pollOnce()
        assertEquals(QrPhase.SCANNED, (controller.state.value as QrLoginState.Waiting).phase)
        controller.pollOnce()
        assertTrue(controller.state.value is QrLoginState.Success)
        assertEquals(2, transport.fetchCount)
    }

    @Test
    fun `重启后直接用落盘登录态并核对昵称`() = runTest {
        val store = FakeStore(
            LoginSession(
                cookies = mapOf("MUSIC_U" to "saved"),
                userId = 1L,
                nickname = "旧昵称",
            ),
        )
        val transport = FakeTransport(
            keys = mutableListOf(),
            polls = mutableListOf(),
            profile = LoginApi.LoginStatus(true, userId = 7L, nickname = "云端昵称"),
        )
        val controller = QrLoginController(transport, store)

        controller.start()

        val success = controller.state.value as QrLoginState.Success
        assertEquals("云端昵称", success.session.nickname)
        assertEquals(7L, success.session.userId)
        assertEquals(0, transport.fetchCount)
    }

    @Test
    fun `核对昵称失败时仍保留本机登录态`() = runTest {
        val store = FakeStore(LoginSession(cookies = mapOf("MUSIC_U" to "saved"), nickname = "本机昵称"))
        val transport = FakeTransport(
            keys = mutableListOf(),
            polls = mutableListOf(),
            profileFails = true,
        )
        val controller = QrLoginController(transport, store)

        controller.start()

        val success = controller.state.value as QrLoginState.Success
        assertEquals("本机昵称", success.session.nickname)
    }

    @Test
    fun `803 缺少 MUSIC_U 时不落盘`() = runTest {
        val transport = FakeTransport(
            keys = mutableListOf("key-1"),
            polls = mutableListOf(QrPollResponse(code = 803, cookies = mapOf("__csrf" to "only"))),
        )
        val store = FakeStore()
        val controller = QrLoginController(transport, store)

        controller.start()
        controller.pollOnce()

        assertTrue(controller.state.value is QrLoginState.Failed)
        assertNull(store.session)
    }

    @Test
    fun `落盘失败时提示用户而不是静默成功`() = runTest {
        val transport = FakeTransport(
            keys = mutableListOf("key-1"),
            polls = mutableListOf(QrPollResponse(code = 803, cookies = mapOf("MUSIC_U" to "music-u"))),
        )
        val store = FakeStore(failSave = true)
        val controller = QrLoginController(transport, store)

        controller.start()
        controller.pollOnce()

        val failed = controller.state.value as QrLoginState.Failed
        assertTrue(failed.message.contains("保存登录态失败"))
        assertNull(store.session)
    }

    @Test
    fun `退出登录清空落盘并重新出码`() = runTest {
        val store = FakeStore(LoginSession(cookies = mapOf("MUSIC_U" to "saved")))
        val transport = FakeTransport(
            keys = mutableListOf("key-new"),
            polls = mutableListOf(),
        )
        val controller = QrLoginController(transport, store)

        controller.start()
        assertTrue(controller.state.first() is QrLoginState.Success)

        controller.logout()

        assertNull(store.session)
        assertEquals("key-new", (controller.state.value as QrLoginState.Waiting).key)
    }

    @Test
    fun `从手机备份导入后落盘并刷新昵称`() = runTest {
        val store = FakeStore()
        val controller = QrLoginController(FakeTransport(mutableListOf(), mutableListOf()), store)

        val result = controller.importBackup(
            "=== Hachimi 账户数据 ===\n" +
                "[MUSIC_U]\nmusic-u\n" +
                "[__csrf]\ncsrf\n" +
                "[用户ID]\n7\n",
        )

        assertTrue(result.isSuccess)
        val success = controller.state.value as QrLoginState.Success
        assertEquals("music-u", success.session.cookies["MUSIC_U"])
        assertEquals("测试用户", success.session.nickname)
        assertEquals(42L, success.session.userId)
        assertEquals("music-u", store.session?.cookies?.get("MUSIC_U"))
    }

    @Test
    fun `导入后刷新昵称失败仍保持已登录`() = runTest {
        val store = FakeStore()
        val controller = QrLoginController(
            FakeTransport(mutableListOf(), mutableListOf(), profileFails = true),
            store,
        )

        val result = controller.importBackup("[MUSIC_U]\nmusic-u\n[用户ID]\n7\n")

        assertTrue(result.isSuccess)
        val success = controller.state.value as QrLoginState.Success
        assertEquals(7L, success.session.userId)
        assertEquals("", success.session.nickname)
        assertEquals("music-u", store.session?.cookies?.get("MUSIC_U"))
    }

    @Test
    fun `导入无法解析的备份返回原因且不改登录态`() = runTest {
        val controller = QrLoginController(FakeTransport(mutableListOf(), mutableListOf()), FakeStore())

        val result = controller.importBackup("这里没有任何 cookie")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("MUSIC_U"))
        assertTrue(controller.state.value is QrLoginState.Preparing)
    }

    private class FakeTransport(
        private val keys: MutableList<String>,
        private val polls: MutableList<QrPollResponse>,
        private val profile: LoginApi.LoginStatus = LoginApi.LoginStatus(
            isLoggedIn = true,
            userId = 42L,
            nickname = "测试用户",
        ),
        private val profileFails: Boolean = false,
    ) : QrTransport {
        var fetchCount = 0
            private set

        override fun fetchKey(): String {
            fetchCount++
            return keys.removeAt(0)
        }

        override fun poll(key: String): QrPollResponse = polls.removeAt(0)

        override fun profile(cookies: Map<String, String>): LoginApi.LoginStatus {
            if (profileFails) error("offline")
            return profile
        }
    }

    private class FakeStore(
        var session: LoginSession? = null,
        private val failSave: Boolean = false,
    ) : LoginStore {
        override fun load(): LoginSession? = session

        override fun save(session: LoginSession) {
            if (failSave) error("磁盘已满")
            this.session = session
        }

        override fun clear() {
            session = null
        }
    }
}
