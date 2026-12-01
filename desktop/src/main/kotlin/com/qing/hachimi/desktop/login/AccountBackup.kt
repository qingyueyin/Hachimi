package com.qing.hachimi.desktop.login

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * 解析手机端「设置 → 账户 → 导出备份数据」复制出来的文本。
 *
 * 支持三种形态：
 * 1. Android 导出模板：`[MUSIC_U]` 等分节，`[完整Cookie]` 为 `k=v; k=v`；
 * 2. 裸 cookie 串：`k=v; k2=v2`，也允许一行一个 `k=v`；
 * 3. JSON 对象：`{"MUSIC_U":"..."}`（桌面/实验器旧格式，也兼容 `{"cookies":{...}}`）。
 *
 * 只保留凭据本身；昵称、头像由登录后向服务器刷新。
 */
internal object AccountBackup {

    private val cookieKey = Regex("[A-Za-z0-9_.-]+")
    private val sectionHeader = Regex("""^\[(.+)]$""")
    private val cookieSections = listOf("MUSIC_U", "__csrf", "MUSIC_A", "NMTID", "WEVNSM", "WNMCID")
    private val knownSections = cookieSections + listOf("用户ID", "完整Cookie")
    private val metadataKeys = setOf("userId", "nickname", "avatarUrl", "cookies")

    fun parse(text: String): Result<LoginSession> = runCatching {
        val normalized = normalize(text)
        require(normalized.isNotEmpty()) { "内容为空，请粘贴手机端导出的账户数据" }

        val session = when {
            normalized.startsWith("{") -> parseJson(normalized)
            hasSectionHeader(normalized) -> parseSections(normalized)
            else -> LoginSession(cookies = parseCookieHeader(normalized))
        }
        require(!session.cookies["MUSIC_U"].isNullOrBlank()) {
            "没有找到 MUSIC_U，请确认复制的是「设置 → 账户 → 导出备份数据」的完整内容"
        }
        session
    }

    /** CRLF/CR 统一成 LF，去掉 UTF-8 BOM，并 trim 掉首尾空白。 */
    private fun normalize(text: String): String =
        text.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()

    private fun hasSectionHeader(text: String): Boolean =
        text.lineSequence().any { line ->
            val name = sectionHeader.matchEntire(line.trim())?.groupValues?.get(1)?.trim()
            name != null && name in knownSections
        }

    private fun parseSections(text: String): LoginSession {
        val sections = linkedMapOf<String, MutableList<String>>()
        var current: String? = null
        for (line in text.lines()) {
            val name = sectionHeader.matchEntire(line.trim())?.groupValues?.get(1)?.trim()
            if (name != null) {
                current = name
                sections.getOrPut(name) { mutableListOf() }
            } else {
                current?.let { sections[it]?.add(line) }
            }
        }
        val values = sections.mapValues { (_, lines) -> lines.joinToString("\n").trim() }

        val cookies = linkedMapOf<String, String>()
        values["完整Cookie"]?.takeIf { it.isNotEmpty() }?.let { raw ->
            cookies.putAll(parseCookieHeader(raw))
        }
        // 分节里的单项值优先于完整 Cookie 里的同名项，缺的则从完整 Cookie 补齐。
        for (name in cookieSections) {
            val value = values[name]
            if (!value.isNullOrBlank()) putCookie(cookies, name, value)
        }

        val userId = values["用户ID"]?.toLongOrNull() ?: 0L
        return LoginSession(cookies = cookies, userId = userId)
    }

    private fun parseCookieHeader(text: String): Map<String, String> {
        val cookies = linkedMapOf<String, String>()
        for (line in text.lines()) {
            for (token in line.split(';')) {
                val trimmed = token.trim()
                if (trimmed.isEmpty()) continue
                val eq = trimmed.indexOf('=')
                if (eq <= 0) continue
                putCookie(cookies, trimmed.substring(0, eq), trimmed.substring(eq + 1))
            }
        }
        return cookies
    }

    /** 只接受合法 key 与非空、无控制字符/分号的值；非法条目直接跳过，不影响其他项。 */
    private fun putCookie(target: MutableMap<String, String>, rawKey: String, rawValue: String) {
        val key = rawKey.trim()
        val value = rawValue.trim()
        if (!cookieKey.matches(key)) return
        if (value.isEmpty()) return
        if (value.any { it.isISOControl() || it == ';' }) return
        target[key] = value
    }

    private fun parseJson(text: String): LoginSession {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw IllegalArgumentException("JSON 格式不正确：${e.message}", e)
        }
        val cookies = linkedMapOf<String, String>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key in metadataKeys) continue
            val raw = root.opt(key)
            if (raw == null || raw === JSONObject.NULL || raw is JSONObject || raw is JSONArray) continue
            putCookie(cookies, key, raw.toString())
        }
        // 旧版桌面备份把 cookie 放在 "cookies" 对象里，与扁平格式合并以兼容两种写法。
        root.optJSONObject("cookies")?.let { nested ->
            val nestedKeys = nested.keys()
            while (nestedKeys.hasNext()) {
                val key = nestedKeys.next()
                val raw = nested.opt(key)
                if (raw == null || raw === JSONObject.NULL || raw is JSONObject || raw is JSONArray) continue
                putCookie(cookies, key, raw.toString())
            }
        }

        val userId = when (val raw = root.opt("userId")) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull() ?: 0L
            else -> 0L
        }
        return LoginSession(cookies = cookies, userId = userId)
    }
}
