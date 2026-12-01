package com.qing.hachimi.desktop.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountBackupTest {

    @Test
    fun `分节格式支持 CRLF 空行 BOM 和带等号的值`() {
        val text = "\uFEFF=== Hachimi 账户数据 ===\r\n\r\n" +
            "[MUSIC_U]\r\nmusic-u\r\n\r\n" +
            "[__csrf]\r\ncsrf-token\r\n\r\n" +
            "[MUSIC_A]\r\nbase64==\r\n\r\n" +
            "[NMTID]\r\nnmtid\r\n\r\n" +
            "[WEVNSM]\r\nwevnsm\r\n\r\n" +
            "[WNMCID]\r\nwnmcid\r\n\r\n" +
            "[用户ID]\r\n123456\r\n\r\n" +
            "[完整Cookie]\r\nMUSIC_U=music-u; __csrf=csrf-token; extra=full\r\n"

        val session = AccountBackup.parse(text).getOrThrow()

        assertEquals("music-u", session.cookies["MUSIC_U"])
        assertEquals("csrf-token", session.cookies["__csrf"])
        assertEquals("base64==", session.cookies["MUSIC_A"])
        assertEquals("nmtid", session.cookies["NMTID"])
        assertEquals("wevnsm", session.cookies["WEVNSM"])
        assertEquals("wnmcid", session.cookies["WNMCID"])
        assertEquals("full", session.cookies["extra"])
        assertEquals(123456L, session.userId)
        assertTrue(session.isLoggedIn)
    }

    @Test
    fun `分节里的单项覆盖完整 Cookie 并补齐缺项`() {
        val text = """
            [完整Cookie]
            MUSIC_U=from-full; __csrf=c; MUSIC_A=keep==
            [MUSIC_U]
            from-section
        """.trimIndent()

        val session = AccountBackup.parse(text).getOrThrow()

        assertEquals("from-section", session.cookies["MUSIC_U"])
        assertEquals("c", session.cookies["__csrf"])
        assertEquals("keep==", session.cookies["MUSIC_A"])
    }

    @Test
    fun `只有完整 Cookie 分节也能登录`() {
        val text = """
            === Hachimi 账户数据 ===

            [完整Cookie]
            MUSIC_U=u; __csrf=c
        """.trimIndent()

        val session = AccountBackup.parse(text).getOrThrow()

        assertEquals(mapOf("MUSIC_U" to "u", "__csrf" to "c"), session.cookies)
        assertEquals(0L, session.userId)
    }

    @Test
    fun `纯 cookie header 支持分号和一行一个`() {
        val singleLine = AccountBackup.parse("MUSIC_U=u; __csrf=c; MUSIC_A=abc==").getOrThrow()
        assertEquals("u", singleLine.cookies["MUSIC_U"])
        assertEquals("c", singleLine.cookies["__csrf"])
        assertEquals("abc==", singleLine.cookies["MUSIC_A"])

        val onePerLine = AccountBackup.parse("MUSIC_U=u\n__csrf=c\nMUSIC_A=abc==").getOrThrow()
        assertEquals(singleLine.cookies, onePerLine.cookies)
    }

    @Test
    fun `JSON 对象按 cookie 表解析并忽略元数据字段`() {
        val session = AccountBackup.parse(
            """{"MUSIC_U":"u","__csrf":123,"userId":42,"nickname":"测试","avatarUrl":"http://x"}""",
        ).getOrThrow()

        assertEquals("u", session.cookies["MUSIC_U"])
        assertEquals("123", session.cookies["__csrf"])
        assertEquals(42L, session.userId)
        assertFalse(session.cookies.containsKey("userId"))
        assertFalse(session.cookies.containsKey("nickname"))
        assertFalse(session.cookies.containsKey("avatarUrl"))

        val withNull = AccountBackup.parse("""{"MUSIC_U":"u","MUSIC_A":null}""").getOrThrow()
        assertFalse(withNull.cookies.containsKey("MUSIC_A"))
    }

    @Test
    fun `兼容桌面旧版嵌套 cookies 的 JSON`() {
        val session = AccountBackup.parse(
            """{"cookies":{"MUSIC_U":"u"},"userId":7}""",
        ).getOrThrow()

        assertEquals(mapOf("MUSIC_U" to "u"), session.cookies)
        assertEquals(7L, session.userId)

        val mixed = AccountBackup.parse(
            """{"MUSIC_U":"root","cookies":{"__csrf":"nested"}}""",
        ).getOrThrow()
        assertEquals("root", mixed.cookies["MUSIC_U"])
        assertEquals("nested", mixed.cookies["__csrf"])
    }

    @Test
    fun `缺少 MUSIC_U 时返回中文原因`() {
        val result = AccountBackup.parse("[__csrf]\nc\n")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("MUSIC_U"))

        val empty = AccountBackup.parse("   ")
        assertTrue(empty.isFailure)
        assertTrue(empty.exceptionOrNull()?.message.orEmpty().contains("内容为空"))
    }

    @Test
    fun `用户ID 非法或缺失记为 0`() {
        assertEquals(99L, AccountBackup.parse("[MUSIC_U]\nu\n[用户ID]\n99\n").getOrThrow().userId)
        assertEquals(0L, AccountBackup.parse("[MUSIC_U]\nu\n[用户ID]\nabc\n").getOrThrow().userId)
        assertEquals(0L, AccountBackup.parse("[MUSIC_U]\nu\n").getOrThrow().userId)
    }

    @Test
    fun `非法 cookie 条目被跳过且不影响其他项`() {
        val text = "[完整Cookie]\n" +
            "MUSIC_U=u; bad key=x; __csrf=from-full; extra=ok\n" +
            "[__csrf]\nbad${'\u0001'}value\n" +
            "[MUSIC_A]\nhas;colon\n"

        val session = AccountBackup.parse(text).getOrThrow()

        assertEquals("u", session.cookies["MUSIC_U"])
        assertEquals("from-full", session.cookies["__csrf"])
        assertEquals("ok", session.cookies["extra"])
        assertFalse(session.cookies.containsKey("bad key"))
        assertFalse(session.cookies.containsKey("MUSIC_A"))
    }
}
