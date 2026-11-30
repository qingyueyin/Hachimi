package com.qing.hachimi.desktop.login

import com.qing.hachimi.desktop.platform.Dpapi
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.Base64

/** 桌面端登录态；Cookie 与 Android 的 CookieManager 完全隔离。 */
internal data class LoginSession(
    val cookies: Map<String, String>,
    val userId: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
) {
    val isLoggedIn: Boolean
        get() = !cookies["MUSIC_U"].isNullOrBlank()
}

internal interface LoginStore {
    fun load(): LoginSession?
    fun save(session: LoginSession)
    fun clear()
}

/**
 * 落盘位置：`%APPDATA%\Hachimi\login.json`；没有 APPDATA 时退到 `~/.hachimi/login.json`。
 * 桌面与手机各存各的，不读也不写 Android 的 CookieManager。
 *
 * 内容用 Windows DPAPI（当前用户）加密，文件里只有密文：
 * `{"v":2,"dpapi":"<base64>"}`。读到旧版明文 `login.json` 时会自动加密覆盖一次。
 */
internal class DesktopLoginStore(
    private val file: Path = defaultLoginFile(),
) : LoginStore {

    override fun load(): LoginSession? {
        if (!Files.isRegularFile(file)) return null
        return runCatching {
            val wrapper = JSONObject(Files.readString(file, StandardCharsets.UTF_8))
            if (wrapper.optInt("v", 1) >= 2) {
                val encrypted = Base64.getDecoder().decode(wrapper.getString("dpapi"))
                parse(JSONObject(String(Dpapi.unprotect(encrypted), StandardCharsets.UTF_8)))
            } else {
                // 旧版明文：解析后立刻按加密格式重写一次。
                val session = parse(wrapper)
                save(session)
                session
            }
        }.getOrNull()
    }

    override fun save(session: LoginSession) {
        val payload = JSONObject()
            .put("cookies", JSONObject(session.cookies))
            .put("userId", session.userId)
            .put("nickname", session.nickname)
            .put("avatarUrl", session.avatarUrl)
            .toString()
        val encrypted = Dpapi.protect(payload.toByteArray(StandardCharsets.UTF_8))
        val wrapper = JSONObject()
            .put("v", 2)
            .put("dpapi", Base64.getEncoder().encodeToString(encrypted))
        writeAtomically(wrapper.toString(2))
    }

    override fun clear() {
        runCatching { Files.deleteIfExists(file) }
    }

    private fun parse(obj: JSONObject): LoginSession {
        val cookiesObj = obj.optJSONObject("cookies")
        val cookies = buildMap {
            cookiesObj?.keys()?.forEach { key ->
                val value = cookiesObj.optString(key)
                if (value.isNotEmpty()) put(key, value)
            }
        }
        return LoginSession(
            cookies = cookies,
            userId = obj.optLong("userId"),
            nickname = obj.optString("nickname"),
            avatarUrl = obj.optString("avatarUrl"),
        )
    }

    private fun writeAtomically(text: String) {
        val dir = file.parent ?: Paths.get(".")
        Files.createDirectories(dir)
        val tmp = Files.createTempFile(dir, "login", ".tmp")
        try {
            Files.writeString(tmp, text, StandardCharsets.UTF_8)
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    companion object {
        fun defaultLoginFile(): Path {
            val appData = System.getenv("APPDATA")
            val base = if (!appData.isNullOrBlank()) {
                Paths.get(appData, "Hachimi")
            } else {
                Paths.get(System.getProperty("user.home"), ".hachimi")
            }
            return base.resolve("login.json")
        }
    }
}
