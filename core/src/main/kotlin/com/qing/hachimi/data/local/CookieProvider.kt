package com.qing.hachimi.data.local

/** 接口层需要的登录态来源；Android 侧由 CookieManager 实现。 */
interface CookieProvider {
    fun getCookiesWithAnonFallback(): Map<String, String>
    fun isLoggedIn(): Boolean
}
