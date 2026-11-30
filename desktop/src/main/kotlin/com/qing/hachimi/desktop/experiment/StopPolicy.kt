package com.qing.hachimi.desktop.experiment

/** 触发整体暂停的原因；写入 summary.stopReason。 */
enum class StopDecision(val wire: String) {
    CONSECUTIVE_RISK_CONTROL("consecutive_risk_control"),
    LOGIN_REQUIRED("login_required"),
}

/**
 * 停止条件：
 * - 连续 N 次 -460（N 可配）→ 整体暂停，报告剩余数量；
 * - 带 cookies 运行时，文案要求重新登录 / 账号异常 → 立即停。
 *
 * 任何非 -460 的取链结果都会清零连续计数；不自动重试 -460。
 */
class StopPolicy(
    private val maxConsecutive460: Int,
    private val stopOnLoginRequired: Boolean,
) {
    private var consecutive460 = 0

    fun evaluate(outcome: FetchOutcome): StopDecision? {
        if (stopOnLoginRequired && outcome.loginRequired) {
            return StopDecision.LOGIN_REQUIRED
        }
        if (outcome.is460) {
            consecutive460++
            if (consecutive460 >= maxConsecutive460) {
                return StopDecision.CONSECUTIVE_RISK_CONTROL
            }
        } else {
            consecutive460 = 0
        }
        return null
    }
}
