package com.qing.hachimi.data.local

enum class NamingFormat(val label: String) {
    SONG_ARTIST("歌曲名 - 艺术家"),
    ARTIST_SONG("艺术家 - 歌曲名"),
    SONG_ARTIST_QUALITY("歌曲名 - 艺术家 [音质]"),
    ARTIST_SONG_QUALITY("艺术家 - 歌曲名 [音质]")
}

enum class FolderNamingFormat(val label: String) {
    NONE("不使用"),
    PLAYLIST_NAME("按歌单名称"),
    ARTIST_NAME("按歌手名称"),
    ALBUM_NAME("按专辑名称"),
    ARTIST_ALBUM("歌手 - 专辑"),
}
