package com.qing.hachimi.desktop.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 列表滚动条。桌面端没有触摸惯性滚动，没有滚动条时用户看不出「下面还有内容」。
 * 默认样式是浅色主题的黑色半透明，深色界面上等于看不见，所以这里按当前主题取色。
 */
@Composable
private fun themedScrollbarStyle(): ScrollbarStyle {
    val ink = MaterialTheme.colorScheme.onSurface
    return ScrollbarStyle(
        minimalHeight = 20.dp,
        thickness = 8.dp,
        shape = RoundedCornerShape(4.dp),
        hoverDurationMillis = 300,
        unhoverColor = ink.copy(alpha = 0.22f),
        hoverColor = ink.copy(alpha = 0.5f),
    )
}

@Composable
internal fun BoxScope.ListScrollbar(state: LazyListState) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(state),
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        style = themedScrollbarStyle(),
    )
}

@Composable
internal fun BoxScope.Scrollbar(state: ScrollState) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(state),
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        style = themedScrollbarStyle(),
    )
}
