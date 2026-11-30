package com.qing.hachimi.desktop.link

import com.qing.hachimi.data.model.Song
import com.qing.hachimi.data.repository.NeteaseRepository

internal data class LoadedSource(
    val title: String,
    val kind: LinkKind,
    val songs: List<Song>,
)

internal data class DownloadUrl(
    val url: String,
    val format: String?,
)

/** 队列只依赖这两个能力；生产实现走 :core 的 NeteaseRepository，单测可以喂假数据。 */
internal interface SourceCatalog {
    suspend fun load(target: LinkTarget): Result<LoadedSource>
    suspend fun downloadUrl(songId: Long, quality: String): Result<DownloadUrl>
}

internal class CoreSourceCatalog(
    private val repository: NeteaseRepository,
) : SourceCatalog {

    override suspend fun load(target: LinkTarget): Result<LoadedSource> = runCatching {
        when (target.kind) {
            LinkKind.PLAYLIST -> {
                val content = repository.getPlaylistDetail(target.id.toString()).getOrThrow()
                LoadedSource(
                    title = content.detail.title,
                    kind = target.kind,
                    songs = content.songs,
                )
            }
            LinkKind.ALBUM -> {
                val content = repository.getAlbumDetail(target.id.toString()).getOrThrow()
                LoadedSource(
                    title = content.detail.title,
                    kind = target.kind,
                    songs = content.songs,
                )
            }
            LinkKind.ARTIST -> {
                val songs = repository.getArtistTopSongs(target.id).getOrThrow()
                val name = repository.getArtistProfile(target.id).getOrNull()?.name
                    ?: "歌手 ${target.id}"
                LoadedSource(title = name, kind = target.kind, songs = songs)
            }
            LinkKind.SONG -> {
                val song = repository.getSingleSong(target.id.toString()).getOrThrow()
                LoadedSource(title = song.name, kind = target.kind, songs = listOf(song))
            }
        }
    }.mapCatching { source ->
        if (source.songs.isEmpty()) {
            throw IllegalStateException(
                when (source.kind) {
                    LinkKind.PLAYLIST -> "歌单为空"
                    LinkKind.ALBUM -> "专辑为空"
                    LinkKind.ARTIST -> "该歌手没有可下载歌曲"
                    LinkKind.SONG -> "没有拿到歌曲信息"
                },
            )
        }
        source
    }

    override suspend fun downloadUrl(songId: Long, quality: String): Result<DownloadUrl> =
        repository.getSongUrlWithType(songId.toString(), quality)
            .map { (url, format) -> DownloadUrl(url = url, format = format) }
}
