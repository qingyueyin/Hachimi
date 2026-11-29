package com.qing.hachimi.data.local

/** 文件名规则；纯字符串处理，桌面端可直接复用。 */
object DownloadNaming {

    fun sanitize(name: String): String {
        return name.replace(Regex("""[<>:"/\\|?*]"""), "_")
            .trim(' ', '.')
            .take(200)
            .ifEmpty { "unknown" }
    }

    fun buildFileName(
        format: NamingFormat,
        template: String,
        songName: String,
        artists: String,
        qualityLabel: String,
        album: String,
    ): String {
        if (template.isNotBlank()) {
            val result = template
                .replace("\${name}", songName)
                .replace("\${artists}", artists)
                .replace("\${album}", album)
                .replace("\${quality}", if (qualityLabel.isNotBlank() && qualityLabel != "标准") "[$qualityLabel]" else "")
            return sanitize(result)
        }
        val base = when (format) {
            NamingFormat.SONG_ARTIST -> "$songName - $artists"
            NamingFormat.ARTIST_SONG -> "$artists - $songName"
            NamingFormat.SONG_ARTIST_QUALITY -> "$songName - $artists [$qualityLabel]"
            NamingFormat.ARTIST_SONG_QUALITY -> "$artists - $songName [$qualityLabel]"
        }
        return sanitize(base)
    }
}
