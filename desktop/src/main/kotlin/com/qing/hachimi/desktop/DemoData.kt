package com.qing.hachimi.desktop

import com.qing.hachimi.data.local.DownloadRecord
import com.qing.hachimi.data.model.Song
import com.qing.hachimi.desktop.queue.PreviewEntry
import com.qing.hachimi.desktop.queue.PreviewState

/**
 * 截图用的固定列表数据。只在 `--demo` 启动时使用：
 * 搜索页与下载历史页在没有真实结果时展示这些条目，方便检查布局；不参与下载，也不写用户目录。
 */
internal object DemoData {

    val songs: List<Song> = listOf(
        Song(id = 9001, name = "晴天", artists = "周杰伦", album = "叶惠美", coverUrl = "", duration = 269_000L),
        Song(id = 9002, name = "江南", artists = "林俊杰", album = "第二天堂", coverUrl = "", duration = 267_000L),
        Song(id = 9003, name = "稻香", artists = "周杰伦", album = "魔杰座", coverUrl = "", duration = 223_000L),
        Song(id = 9004, name = "起风了", artists = "买辣椒也用券", album = "", coverUrl = "", duration = 325_000L),
        Song(id = 9005, name = "七里香", artists = "周杰伦", album = "七里香", coverUrl = "", duration = 299_000L),
        Song(id = 9006, name = "夜曲", artists = "周杰伦", album = "十一月的萧邦", coverUrl = "", duration = 226_000L),
        Song(id = 9007, name = "修炼爱情", artists = "林俊杰", album = "因你而在", coverUrl = "", duration = 288_000L),
        Song(id = 9008, name = "光年之外", artists = "邓紫棋", album = "光年之外", coverUrl = "", duration = 235_000L),
        Song(id = 9009, name = "演员", artists = "薛之谦", album = "绅士", coverUrl = "", duration = 261_000L),
        Song(id = 9010, name = "平凡之路", artists = "朴树", album = "猎户星座", coverUrl = "", duration = 302_000L),
    )

    fun previewState(): PreviewState = PreviewState(
        entries = songs.map { PreviewEntry(it, "我喜欢的音乐", "歌单") },
    )

    fun history(): List<DownloadRecord> {
        val now = System.currentTimeMillis()
        val dir = "D:\\Music\\Hachimi"
        return listOf(
            DownloadRecord(
                songId = 9003,
                songName = "稻香",
                artists = "周杰伦",
                album = "魔杰座",
                qualityLabel = "极高",
                filePath = "$dir\\周杰伦\\稻香 - 周杰伦.flac",
                timestamp = now - 6 * 60_000,
            ),
            DownloadRecord(
                songId = 9001,
                songName = "晴天",
                artists = "周杰伦",
                album = "叶惠美",
                qualityLabel = "无损",
                filePath = "$dir\\周杰伦\\晴天 - 周杰伦.flac",
                timestamp = now - 42 * 60_000,
            ),
            DownloadRecord(
                songId = 9002,
                songName = "江南",
                artists = "林俊杰",
                album = "第二天堂",
                qualityLabel = "无损",
                filePath = "$dir\\林俊杰\\江南 - 林俊杰.flac",
                timestamp = now - 3 * 3600_000,
            ),
        )
    }
}
