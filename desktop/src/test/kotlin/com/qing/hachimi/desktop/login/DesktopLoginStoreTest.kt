package com.qing.hachimi.desktop.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class DesktopLoginStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `保存后重新加载得到同一份登录态`() {
        val file = temporaryFolder.newFolder().toPath().resolve("login.json")
        val store = DesktopLoginStore(file)
        val session = LoginSession(
            cookies = mapOf("MUSIC_U" to "music-u", "__csrf" to "csrf"),
            userId = 123L,
            nickname = "阿鱼",
            avatarUrl = "https://example.invalid/a.jpg",
        )

        store.save(session)

        assertTrue(Files.isRegularFile(file))
        val loaded = store.load()
        assertEquals(session, loaded)
        assertTrue(store.load()?.isLoggedIn == true)
    }

    @Test
    fun `清除后文件消失且加载为空`() {
        val file = temporaryFolder.newFolder().toPath().resolve("login.json")
        val store = DesktopLoginStore(file)
        store.save(LoginSession(cookies = mapOf("MUSIC_U" to "music-u")))

        store.clear()

        assertTrue(Files.notExists(file))
        assertNull(store.load())
    }

    @Test
    fun `损坏的 JSON 不会让启动崩溃`() {
        val file = temporaryFolder.newFolder().toPath().resolve("login.json")
        Files.writeString(file, "{not json", StandardCharsets.UTF_8)

        assertNull(DesktopLoginStore(file).load())
    }

    @Test
    fun `默认目录在 APPDATA 下的 Hachimi 文件夹`() {
        val path = DesktopLoginStore.defaultLoginFile()
        val appData = System.getenv("APPDATA")
        assertTrue(path.fileName.toString() == "login.json")
        if (!appData.isNullOrBlank()) {
            assertEquals("Hachimi", path.parent.fileName.toString())
            assertTrue(path.startsWith(appData))
        }
    }

    @Test
    fun `落盘内容是 DPAPI 密文不含明文 Cookie`() {
        val file = temporaryFolder.newFolder().toPath().resolve("login.json")
        DesktopLoginStore(file).save(
            LoginSession(cookies = mapOf("MUSIC_U" to "super-secret-cookie-value"), userId = 42),
        )

        val raw = Files.readString(file, StandardCharsets.UTF_8)

        assertFalse(raw.contains("super-secret-cookie-value"))
        assertFalse(raw.contains("MUSIC_U"))
        assertTrue(raw.contains("\"v\": 2"))
        assertTrue(raw.contains("dpapi"))
    }

    @Test
    fun `旧版明文登录态会被自动加密迁移`() {
        val file = temporaryFolder.newFolder().toPath().resolve("login.json")
        Files.writeString(
            file,
            """{"cookies":{"MUSIC_U":"legacy-cookie"},"userId":7,"nickname":"老账号"}""",
            StandardCharsets.UTF_8,
        )

        val session = DesktopLoginStore(file).load()

        assertEquals("legacy-cookie", session?.cookies?.get("MUSIC_U"))
        assertEquals(7L, session?.userId)
        val raw = Files.readString(file, StandardCharsets.UTF_8)
        assertFalse(raw.contains("legacy-cookie"))
        assertTrue(raw.contains("dpapi"))
    }

    @Test
    fun `CookieProvider 从落盘登录态取 cookie`() {
        val file = temporaryFolder.newFolder().toPath().resolve("login.json")
        val store = DesktopLoginStore(file)
        val provider = DesktopCookieProvider(store)

        assertTrue(!provider.isLoggedIn())
        assertEquals(emptyMap<String, String>(), provider.getCookiesWithAnonFallback())

        store.save(LoginSession(cookies = mapOf("MUSIC_U" to "music-u", "__csrf" to "csrf")))

        assertTrue(provider.isLoggedIn())
        assertEquals("music-u", provider.getCookiesWithAnonFallback()["MUSIC_U"])

        store.clear()
        assertTrue(!provider.isLoggedIn())
    }
}
