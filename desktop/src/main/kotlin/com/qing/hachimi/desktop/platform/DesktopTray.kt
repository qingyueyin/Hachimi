package com.qing.hachimi.desktop.platform

import java.awt.AWTException
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage

/**
 * 托盘图标：显示/隐藏主窗口、退出，以及下载完成/失败的系统气泡通知。
 * 用 AWT 而不是 Compose 的 Tray，是因为同一个图标还要发通知，两个托盘图标会重复。
 */
internal class DesktopTray(
    private val onShow: () -> Unit,
    private val onExit: () -> Unit,
) {
    private var icon: TrayIcon? = null

    fun install(tooltip: String) {
        if (!SystemTray.isSupported()) return
        if (icon != null) return
        runCatching {
            val tray = SystemTray.getSystemTray()
            val image = createIconImage()
            val popup = PopupMenu()
            val show = MenuItem("显示主窗口").apply { addActionListener { onShow() } }
            val exit = MenuItem("退出").apply { addActionListener { onExit() } }
            popup.add(show)
            popup.addSeparator()
            popup.add(exit)
            val trayIcon = TrayIcon(image, tooltip, popup).apply {
                isImageAutoSize = true
                addMouseListener(object : MouseAdapter() {
                    override fun mouseClicked(e: MouseEvent) {
                        if (e.clickCount >= 2 || e.button == MouseEvent.BUTTON1) onShow()
                    }
                })
            }
            tray.add(trayIcon)
            icon = trayIcon
        }.onFailure { error ->
            if (error is AWTException) {
                // 托盘不可用时只是没有托盘图标，不影响主窗口。
            }
        }
    }

    fun notify(title: String, body: String) {
        val trayIcon = icon ?: return
        runCatching {
            trayIcon.displayMessage(title, body, TrayIcon.MessageType.NONE)
        }
    }

    fun remove() {
        icon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        icon = null
    }

    private fun createIconImage(): BufferedImage {
        val size = 32
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g: Graphics2D = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0x2F, 0x6F, 0xE8)
        g.fillRoundRect(1, 1, size - 2, size - 2, 9, 9)
        g.color = Color.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 20)
        val text = "H"
        val metrics = g.fontMetrics
        g.drawString(text, (size - metrics.stringWidth(text)) / 2, (size - metrics.height) / 2 + metrics.ascent)
        g.dispose()
        return image
    }
}
