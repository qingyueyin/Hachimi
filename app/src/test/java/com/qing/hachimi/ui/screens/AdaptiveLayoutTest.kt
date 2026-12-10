package com.qing.hachimi.ui.screens

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun `phone width is not wide screen`() {
        assertFalse(isWideScreen(360.dp))
        assertFalse(isWideScreen(411.dp))
        assertFalse(isWideScreen(839.dp))
    }

    @Test
    fun `tablet width is wide screen`() {
        assertTrue(isWideScreen(840.dp))
        assertTrue(isWideScreen(1280.dp))
    }

    @Test
    fun `landscape mid size screens use the navigation rail`() {
        // 宽 ≥600 且宽高比 <1.2 时按宽屏处理（参考 SukiSU）
        assertTrue(isNavigationRailScreen(700.dp, 500.dp))
        assertTrue(isNavigationRailScreen(600.dp, 480.dp))
        // 竖屏/方屏不动
        assertFalse(isNavigationRailScreen(700.dp, 840.dp))
        assertFalse(isNavigationRailScreen(411.dp, 300.dp))
        // 宽度不到 600 的横屏手机仍是底部悬浮栏
        assertFalse(isNavigationRailScreen(599.dp, 360.dp))
    }

    @Test
    fun `wide devices always use the navigation rail`() {
        assertTrue(isNavigationRailScreen(840.dp, 1200.dp))
        assertTrue(isNavigationRailScreen(1280.dp, 800.dp))
    }

    @Test
    fun `explicit columns are used as is`() {
        assertEquals(2, adaptiveGridColumns(2, 400.dp, isWide = false))
        assertEquals(4, adaptiveGridColumns(4, 400.dp, isWide = false))
        // 平板上明确选了 1/2 列就按选的来，不再自动加列
        assertEquals(1, adaptiveGridColumns(1, 1000.dp, isWide = true))
        assertEquals(2, adaptiveGridColumns(2, 1000.dp, isWide = true))
    }

    @Test
    fun `auto columns follow the width`() {
        // 手机固定 2 列
        assertEquals(2, adaptiveGridColumns(0, 400.dp, isWide = false))
        // 640dp 内容区 / 280dp 上限 → 2 列（整除向下取整）
        assertEquals(2, adaptiveGridColumns(0, 640.dp, isWide = true))
        // 900dp / 280dp → 3 列
        assertEquals(3, adaptiveGridColumns(0, 900.dp, isWide = true))
        // 再宽也不超过 4 列
        assertEquals(4, adaptiveGridColumns(0, 2000.dp, isWide = true))
    }

    @Test
    fun `list style content uses two columns only on very wide screens`() {
        // 手机横屏（600~839dp）与平板竖屏（840~1199dp）都保持单列，列表条目不会被挤压
        assertFalse(useTwoColumnListLayout(600.dp))
        assertFalse(useTwoColumnListLayout(839.dp))
        assertFalse(useTwoColumnListLayout(840.dp))
        assertFalse(useTwoColumnListLayout(1199.dp))
        // 平板横屏起才分两列
        assertTrue(useTwoColumnListLayout(1200.dp))
        assertTrue(useTwoColumnListLayout(1600.dp))
    }
}
