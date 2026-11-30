package com.qing.hachimi.desktop.platform

import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.User32
import com.sun.jna.ptr.PointerByReference

/**
 * Windows 任务栏进度（ITaskbarList3）。
 *
 * JNA 5.6 没有现成的 ITaskbarList3 包装，这里直接按 COM vtable 调：
 * IUnknown(0-2) → ITaskbarList(3-7) → ITaskbarList2(8) → ITaskbarList3(9=SetProgressValue, 10=SetProgressState)。
 * 任何一步失败都只关掉进度显示，不影响下载本身。
 */
internal object TaskbarProgress {

    private const val CLSCTX_INPROC_SERVER = 1

    const val STATE_NONE = 0x0
    const val STATE_NORMAL = 0x2
    const val STATE_ERROR = 0x4
    const val STATE_PAUSED = 0x8

    private val clsid = Guid.GUID("{56fdf344-fd6d-11d0-958a-006097c9a090}")
    private val iid = Guid.GUID("{ea1afb91-9e28-4b86-90e9-9e9f8a5eefaf}")

    private var instance: Pointer? = null
    private var vtable: Pointer? = null
    private var unavailable = false

    private fun ensureReady(): Boolean {
        if (instance != null) return true
        if (unavailable) return false
        return runCatching {
            runCatching { Ole32.INSTANCE.CoInitialize(null) }
            val ref = PointerByReference()
            val hr = Ole32.INSTANCE.CoCreateInstance(clsid, null, CLSCTX_INPROC_SERVER, iid, ref)
            if (hr == null || hr.toInt() != 0) {
                unavailable = true
                return false
            }
            val ptr = ref.value
            if (ptr == null) {
                unavailable = true
                return false
            }
            val vt = ptr.getPointer(0)
            // HrInit()
            functionAt(vt, 3).invokeVoid(arrayOf<Any>(ptr))
            instance = ptr
            vtable = vt
            true
        }.getOrElse {
            unavailable = true
            false
        }
    }

    private fun functionAt(vt: Pointer, index: Int): Function {
        val address = vt.getPointer(index.toLong() * Native.POINTER_SIZE)
        val flags = if (Native.POINTER_SIZE == 4) Function.ALT_CONVENTION else Function.C_CONVENTION
        return Function.getFunction(address, flags, "taskbar-$index")
    }

    fun windowHandle(title: String): Long? =
        runCatching {
            val hwnd = User32.INSTANCE.FindWindow(null, title) ?: return null
            Pointer.nativeValue(hwnd.pointer)
        }.getOrNull()

    fun setState(hwnd: Long, state: Int) {
        if (!ensureReady()) return
        val vt = vtable ?: return
        val self = instance ?: return
        runCatching { functionAt(vt, 10).invokeVoid(arrayOf<Any>(self, hwnd, state)) }
    }

    fun setProgress(hwnd: Long, completed: Long, total: Long) {
        if (!ensureReady() || total <= 0L) return
        val vt = vtable ?: return
        val self = instance ?: return
        runCatching {
            functionAt(vt, 9).invokeVoid(arrayOf<Any>(self, hwnd, completed.coerceAtLeast(0L), total))
        }
    }
}
