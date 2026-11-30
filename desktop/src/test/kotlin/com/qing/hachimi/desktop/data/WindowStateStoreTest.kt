package com.qing.hachimi.desktop.data

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowStateStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `窗口状态写入后可以读回`() {
        val file = temporaryFolder.newFolder().toPath().resolve("window.json")
        val store = WindowStateStore(file)
        assertNull(store.load())

        store.save(WindowBounds(x = 120f, y = 80f, width = 960f, height = 620f, maximized = true))

        val loaded = store.load()
        assertEquals(120f, loaded?.x)
        assertEquals(80f, loaded?.y)
        assertEquals(960f, loaded?.width)
        assertEquals(620f, loaded?.height)
        assertTrue(loaded?.maximized == true)
    }

    @Test
    fun `文件损坏时按没有记录处理`() {
        val file = temporaryFolder.newFolder().toPath().resolve("window.json")
        file.toFile().writeText("{ not json")

        assertNull(WindowStateStore(file).load())
    }
}
