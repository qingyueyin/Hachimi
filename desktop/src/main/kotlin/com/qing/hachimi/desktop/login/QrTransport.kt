package com.qing.hachimi.desktop.login

import com.qing.hachimi.data.api.LoginApi
import com.qing.hachimi.data.api.NeteaseApi
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 一次扫码状态查询的结果；cookies 只在 803（成功）时由 Set-Cookie 带回来。 */
internal data class QrPollResponse(
    val code: Int,
    val cookies: Map<String, String> = emptyMap(),
    val message: String = "",
)

/**
 * 扫码登录需要的三个网络动作。抽成接口是为了让状态流转能在单测里用假响应跑，
 * 生产实现只组合 `:core` 的公开 API，不另写一套 EAPI/WEAPI 封装。
 */
internal interface QrTransport {
    fun fetchKey(): String
    fun poll(key: String): QrPollResponse
    fun profile(cookies: Map<String, String>): LoginApi.LoginStatus
}

internal class CoreQrTransport(
    private val api: NeteaseApi = NeteaseApi(defaultClient()),
    private val loginApi: LoginApi = LoginApi(api),
) : QrTransport {

    override fun fetchKey(): String {
        val raw = api.eapiPost(UNIKEY_PATH, """{"type":1}""", emptyMap(), callTimeoutMs = TIMEOUT_MS)
        val obj = JSONObject(raw)
        val code = obj.optLong("code")
        val unikey = obj.optString("unikey")
        check(code == 200L && unikey.isNotBlank()) {
            "获取二维码失败：code=$code ${obj.optString("message").ifBlank { obj.optString("msg") }}"
        }
        return unikey
    }

    override fun poll(key: String): QrPollResponse {
        val payload = JSONObject().put("key", key).put("type", 1).toString()
        api.eapiPostRaw(CLIENT_LOGIN_PATH, payload, emptyMap()).use { response ->
            val obj = JSONObject(response.body.string())
            return QrPollResponse(
                code = obj.optLong("code").toInt(),
                cookies = parseSetCookies(response.headers("Set-Cookie")),
                message = obj.optString("message").ifBlank { obj.optString("msg") },
            )
        }
    }

    override fun profile(cookies: Map<String, String>): LoginApi.LoginStatus =
        loginApi.checkLoginStatus(cookies)

    private fun parseSetCookies(headers: List<String>): Map<String, String> = buildMap {
        headers.forEach { header ->
            val pair = header.substringBefore(';')
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) put(name, value)
            }
        }
    }

    companion object {
        private const val UNIKEY_PATH = "login/qrcode/unikey"
        private const val CLIENT_LOGIN_PATH = "login/qrcode/client/login"
        private const val TIMEOUT_MS = 15_000L

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
