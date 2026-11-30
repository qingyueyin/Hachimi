package com.qing.hachimi.desktop.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkParserTest {

    @Test
    fun `parses query and path links for all four kinds`() {
        val text = """
            https://music.163.com/playlist?id=111
            https://music.163.com/album/222
            https://y.music.163.com/m/artist?id=333
            https://music.163.com/#/song?id=444
        """.trimIndent()

        val result = LinkParser.parse(text)

        assertEquals(
            listOf(
                LinkTarget(LinkKind.PLAYLIST, 111),
                LinkTarget(LinkKind.ALBUM, 222),
                LinkTarget(LinkKind.ARTIST, 333),
                LinkTarget(LinkKind.SONG, 444),
            ),
            result.targets,
        )
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun `deduplicates repeated links and keeps extra query params`() {
        val result = LinkParser.parse(
            "https://music.163.com/playlist?id=123&userid=9 " +
                "music.163.com/playlist/123?from=share",
        )

        assertEquals(listOf(LinkTarget(LinkKind.PLAYLIST, 123)), result.targets)
    }

    @Test
    fun `reports unrecognised links`() {
        val result = LinkParser.parse("https://music.163.com/discover https://example.com/song?id=1")

        assertTrue(result.targets.isEmpty())
        assertEquals(2, result.errors.size)
        assertTrue(result.errors.all { it.startsWith("链接不识别") })
    }

    @Test
    fun `reports when no link is present`() {
        val result = LinkParser.parse("随便一段文字")

        assertTrue(result.targets.isEmpty())
        assertEquals(listOf("没有找到网易云链接"), result.errors)
    }
}
