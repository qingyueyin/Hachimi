package com.qing.hachimi.desktop.experiment

import com.qing.hachimi.desktop.login.AccountBackup
import kotlinx.serialization.SerializationException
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

/** Cookie 文件：JSON 对象，或手机端「设置 → 账户 → 导出备份数据」的文本。 */
object CookieFile {

    private val json = Json { ignoreUnknownKeys = true }

    fun read(file: File): Map<String, String> {
        val text = file.readText(Charsets.UTF_8).trim()
        require(text.isNotEmpty()) { "cookies 文件为空" }
        val root = try {
            json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            return AccountBackup.parse(text).fold(
                onSuccess = { it.cookies },
                onFailure = { error ->
                    throw IllegalArgumentException(
                        "cookies 文件既不是 JSON 对象，也不是手机端导出文本：${error.message ?: "无法解析"}",
                        error,
                    )
                },
            )
        }
        require(root is JsonObject) {
            "cookies 文件必须是 JSON 对象，或手机端「设置 → 账户 → 导出备份数据」的文本"
        }
        return root.mapValues { (key, value) ->
            val primitive = value as? JsonPrimitive
                ?: throw IllegalArgumentException("cookie $key 的值必须是字符串")
            primitive.content
        }
    }
}
