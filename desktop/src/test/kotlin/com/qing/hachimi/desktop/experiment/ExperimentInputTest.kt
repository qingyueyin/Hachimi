package com.qing.hachimi.desktop.experiment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ExperimentInputTest {

    @Test
    fun `song list skips blank lines and comments`() {
        val dir = tempDir()
        try {
            val file = File(dir, "songs.txt")
            file.writeText("# 实验组 A\n\n123\n456\n789\n", Charsets.UTF_8)
            assertEquals(listOf(123L, 456L, 789L), SongListFile.read(file))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `song list rejects non-numeric and non-positive ids`() {
        val dir = tempDir()
        try {
            val file = File(dir, "songs.txt")
            file.writeText("123\nabc\n", Charsets.UTF_8)
            expectBadInput { SongListFile.read(file) }
            file.writeText("-1\n", Charsets.UTF_8)
            expectBadInput { SongListFile.read(file) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `cookie file reads a flat json object`() {
        val dir = tempDir()
        try {
            val file = File(dir, "cookies.json")
            file.writeText("""{"MUSIC_U":"u","__csrf":"c"}""", Charsets.UTF_8)
            val cookies = CookieFile.read(file)
            assertEquals(mapOf("MUSIC_U" to "u", "__csrf" to "c"), cookies)

            file.writeText("""{"MUSIC_U":123}""", Charsets.UTF_8)
            assertEquals("123", CookieFile.read(file)["MUSIC_U"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `cookie file accepts phone export text`() {
        val dir = tempDir()
        try {
            val file = File(dir, "cookies.txt")
            file.writeText(
                "=== Hachimi 账户数据 ===\n\n" +
                    "[MUSIC_U]\nfake-u\n\n" +
                    "[真实账号]\n不存在的节会被忽略\n\n" +
                    "[完整Cookie]\nMUSIC_U=fake-u; __csrf=c\n",
                Charsets.UTF_8,
            )
            val cookies = CookieFile.read(file)
            assertEquals(mapOf("MUSIC_U" to "fake-u", "__csrf" to "c"), cookies)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `cookie file rejects non-object json`() {
        val dir = tempDir()
        try {
            val file = File(dir, "cookies.json")
            file.writeText("""["MUSIC_U"]""", Charsets.UTF_8)
            expectBadInput { CookieFile.read(file) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `cookie file rejects empty content`() {
        val dir = tempDir()
        try {
            val file = File(dir, "cookies.json")
            file.writeText("", Charsets.UTF_8)
            expectBadInput { CookieFile.read(file) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun expectBadInput(block: () -> Unit) {
        try {
            block()
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.isNotBlank() == true)
        }
    }
}
