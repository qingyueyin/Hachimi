package com.qing.hachimi.desktop.link

internal enum class LinkKind(val label: String) {
    PLAYLIST("歌单"),
    ALBUM("专辑"),
    ARTIST("歌手"),
    SONG("单曲"),
}

internal data class LinkTarget(
    val kind: LinkKind,
    val id: Long,
)

internal data class LinkParseResult(
    val targets: List<LinkTarget>,
    val errors: List<String>,
)

/**
 * 只认网易云自己的链接：
 * - `playlist?id=123` / `playlist/123`
 * - `album?id=123` / `album/123`
 * - `artist?id=123` / `artist/123`
 * - `song?id=123` / `song/123`
 * 支持 `https://`、`y.music.163.com`、`#/` 路由与链接后面跟的额外参数。
 */
internal object LinkParser {

    private val urlRegex = Regex(
        """(?i)(?:https?://)?(?:y\.)?music\.163\.com/[^\s，,；;、]+""",
    )
    private val idQueryRegex = Regex("""[?&#]id=(\d+)""")
    private val pathIdRegex = Regex("""/(playlist|album|artist|song)/(\d+)""", RegexOption.IGNORE_CASE)
    private val anyUrlRegex = Regex("""(?i)https?://[^\s，,；;、]+""")

    fun parse(text: String): LinkParseResult {
        val matches = urlRegex.findAll(text).map { it.value }.toList()
        val foreign = anyUrlRegex.findAll(text)
            .map { it.value }
            .filterNot { it.lowercase().contains("music.163.com") }
            .toList()
        if (matches.isEmpty() && foreign.isEmpty()) {
            return LinkParseResult(emptyList(), listOf("没有找到网易云链接"))
        }
        val targets = mutableListOf<LinkTarget>()
        val errors = mutableListOf<String>()
        matches.forEach { raw ->
            val target = parseOne(raw)
            if (target == null) {
                errors += "链接不识别：$raw"
            } else if (targets.none { it.kind == target.kind && it.id == target.id }) {
                targets += target
            }
        }
        foreign.forEach { errors += "链接不识别：$it" }
        return LinkParseResult(targets, errors)
    }

    private fun parseOne(raw: String): LinkTarget? {
        val lower = raw.lowercase()
        val kind = when {
            "/playlist" in lower -> LinkKind.PLAYLIST
            "/album" in lower -> LinkKind.ALBUM
            "/artist" in lower -> LinkKind.ARTIST
            "/song" in lower -> LinkKind.SONG
            else -> return null
        }
        val id = idQueryRegex.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()
            ?: pathIdRegex.find(raw)?.groupValues?.getOrNull(2)?.toLongOrNull()
            ?: return null
        if (id <= 0L) return null
        return LinkTarget(kind, id)
    }
}
