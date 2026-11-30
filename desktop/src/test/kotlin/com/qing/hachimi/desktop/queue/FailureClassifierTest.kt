package com.qing.hachimi.desktop.queue

import kotlin.test.Test
import kotlin.test.assertEquals

class FailureClassifierTest {

    @Test
    fun `classifies the four required failure kinds`() {
        assertEquals(FailureCategory.NETWORK, FailureClassifier.classify("网络中断，请重试"))
        assertEquals(FailureCategory.LINK_EXPIRED, FailureClassifier.classify("Chunk 0 failed: 403"))
        assertEquals(FailureCategory.RISK_CONTROL, FailureClassifier.classify("网易云风控拦截（-460），请切换网络"))
        assertEquals(FailureCategory.NO_PERMISSION, FailureClassifier.classify("该歌曲当前账号无播放权限（404）"))
    }

    @Test
    fun `login and unknown fall back sensibly`() {
        assertEquals(FailureCategory.LOGIN_REQUIRED, FailureClassifier.classify("登录已失效，请重新登录"))
        assertEquals(FailureCategory.OTHER, FailureClassifier.classify("something odd"))
    }
}
