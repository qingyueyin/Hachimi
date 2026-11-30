package com.qing.hachimi.desktop.experiment

import com.qing.hachimi.data.api.SongApi

/** 一次取链的结果；url 为空时按 code/dataCode/message 归类失败原因。 */
data class FetchOutcome(
    val code: Long?,
    val dataCode: Long?,
    val url: String?,
    val message: String,
    val error: String?,
    val startedAtMillis: Long,
    val elapsedMs: Long,
) {
    val is460: Boolean
        get() = code == RISK_CONTROL || dataCode == RISK_CONTROL

    /** 只有带了 cookies 的运行才把「要求重新登录」当致命信号（未登录跑免费歌不算）。 */
    val loginRequired: Boolean
        get() = message.isNotBlank() && LOGIN_MARKERS.any { message.contains(it, ignoreCase = true) }

    companion object {
        const val RISK_CONTROL = -460L

        private val LOGIN_MARKERS = listOf(
            "账号异常",
            "重新登录",
            "登录失效",
            "登录已过期",
            "登录过期",
            "请先登录",
            "需要登录",
            "未登录",
            "not login",
            "login required",
            "please login",
            "relogin",
        )
    }
}

fun interface LinkFetcher {
    fun fetch(songId: Long): FetchOutcome
}

/**
 * 取链走 :core：SongApi -> NeteaseApi.eapiPost，桌面 UA 和 EAPI 加密都由 core 负责。
 * 直接用 SongApi.getUrl 而不是 UpgradeApi.getSongUrl，是因为后者内部会替 -460 再试一次，
 * 会掩盖「-460 次数」这个实验指标。
 */
class CoreLinkFetcher(
    private val songApi: SongApi,
    private val cookies: Map<String, String>,
    private val quality: String,
) : LinkFetcher {

    override fun fetch(songId: Long): FetchOutcome {
        val startedAt = System.currentTimeMillis()
        return try {
            val result = songApi.getUrl(songId.toString(), quality, cookies)
            if (result == null) {
                FetchOutcome(
                    code = null,
                    dataCode = null,
                    url = null,
                    message = "",
                    error = "接口无返回（异常已由 core 记录）",
                    startedAtMillis = startedAt,
                    elapsedMs = System.currentTimeMillis() - startedAt,
                )
            } else {
                FetchOutcome(
                    code = result.code,
                    dataCode = result.dataCode,
                    url = upgradeToHttps(result.url),
                    message = result.message,
                    error = null,
                    startedAtMillis = startedAt,
                    elapsedMs = System.currentTimeMillis() - startedAt,
                )
            }
        } catch (e: Exception) {
            FetchOutcome(
                code = null,
                dataCode = null,
                url = null,
                message = "",
                error = e.message ?: e.javaClass.simpleName,
                startedAtMillis = startedAt,
                elapsedMs = System.currentTimeMillis() - startedAt,
            )
        }
    }

    private fun upgradeToHttps(url: String?): String? = when {
        url.isNullOrBlank() -> null
        url.startsWith("http://") -> "https://${url.substring(7)}"
        else -> url
    }
}

/** 失败分类名写进 summary.failureCounts，保持稳定，便于 A/B 对比。 */
object FailureCategories {
    const val RISK_CONTROL = "risk_control"
    const val NO_URL = "no_url"
    const val API_ERROR = "api_error"
    const val LOGIN_REQUIRED = "login_required"
    const val DOWNLOAD_HTTP = "download_http"
    const val DOWNLOAD_NETWORK = "download_network"
    const val DOWNLOAD_WRITE = "download_write"
    const val DOWNLOAD_EMPTY = "download_empty"

    fun forFetch(outcome: FetchOutcome): String? = when {
        outcome.loginRequired -> LOGIN_REQUIRED
        outcome.is460 -> RISK_CONTROL
        outcome.error != null -> API_ERROR
        outcome.url == null -> NO_URL
        else -> null
    }
}
