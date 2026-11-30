package com.qing.hachimi.desktop.login

import com.qing.hachimi.data.local.CookieProvider

/** 把桌面端落盘的登录态接进 `:core` 的 CookieProvider；不碰 Android 的 CookieManager。 */
internal class DesktopCookieProvider(
    private val store: LoginStore,
) : CookieProvider {

    override fun getCookiesWithAnonFallback(): Map<String, String> =
        store.load()?.cookies ?: emptyMap()

    override fun isLoggedIn(): Boolean = store.load()?.isLoggedIn == true
}
