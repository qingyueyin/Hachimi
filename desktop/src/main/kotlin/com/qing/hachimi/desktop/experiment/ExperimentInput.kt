package com.qing.hachimi.desktop.experiment

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** 歌曲清单：一行一个 songId，空行与 # 注释忽略。 */
object SongListFile {

    fun read(file: File): List<Long> {
        val songs = mutableListOf<Long>()
        file.forEachLine(Charsets.UTF_8) { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            val id = line.toLongOrNull()
                ?: throw IllegalArgumentException("不是合法 songId：$line")
            require(id > 0) { "songId 必须为正数：$line" }
            songs += id
        }
        return songs
    }
}

/** Cookie 文件：JSON key-value，值与 :core 的 CookieProvider 对齐，原样交给接口层。 */
object CookieFile {

    private val json = Json { ignoreUnknownKeys = true }

    fun read(file: File): Map<String, String> {
        val text = file.readText(Charsets.UTF_8).trim()
        require(text.isNotEmpty()) { "cookies 文件为空" }
        val root = json.parseToJsonElement(text)
        require(root is JsonObject) { "cookies 文件必须是 JSON 对象" }
        return root.mapValues { (key, value) ->
            val primitive = value as? JsonPrimitive
                ?: throw IllegalArgumentException("cookie $key 的值必须是字符串")
            primitive.content
        }
    }
}
