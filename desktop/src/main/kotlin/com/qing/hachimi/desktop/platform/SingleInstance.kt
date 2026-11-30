package com.qing.hachimi.desktop.platform

import com.qing.hachimi.desktop.data.DesktopPaths
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock
import java.nio.file.Path

/**
 * 单实例锁：
 * - 主实例持有 `%APPDATA%\Hachimi\app.lock` 的文件锁，并监听本机端口；
 * - 重复启动时拿不到锁，连一次端口发 "SHOW" 就退出，由主实例把窗口拉到前台。
 */
internal class SingleInstance(
    private val lockFile: Path = DesktopPaths.lockFile(),
    private val port: Int = 47823,
) {
    private var raf: RandomAccessFile? = null
    private var lock: FileLock? = null
    private var server: ServerSocket? = null

    /** true = 本进程是主实例；false = 已经有实例在跑。 */
    fun acquire(): Boolean {
        return runCatching {
            DesktopPaths.ensureRoot()
            val file = RandomAccessFile(lockFile.toFile(), "rw")
            val fileLock = file.channel.tryLock()
            if (fileLock == null) {
                file.close()
                false
            } else {
                raf = file
                lock = fileLock
                true
            }
        }.getOrDefault(true)
    }

    fun startServer(onActivate: () -> Unit) {
        if (server != null) return
        runCatching {
            val socket = ServerSocket(port, 1, InetAddress.getLoopbackAddress())
            server = socket
            Thread({
                while (!socket.isClosed) {
                    runCatching {
                        socket.accept().use { client ->
                            client.soTimeout = 500
                            val command = client.getInputStream().bufferedReader().readLine()
                            if (command == "SHOW") onActivate()
                        }
                    }
                }
            }, "hachimi-single-instance").apply { isDaemon = true }.start()
        }
    }

    /** 通知已在运行的实例把窗口显示出来；失败说明对方没在监听，直接返回 false。 */
    fun signalExisting(): Boolean {
        return runCatching {
            Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
                socket.getOutputStream().bufferedWriter().apply {
                    write("SHOW\n")
                    flush()
                }
            }
            true
        }.getOrDefault(false)
    }

    fun close() {
        runCatching { server?.close() }
        server = null
        runCatching { lock?.release() }
        lock = null
        runCatching { raf?.close() }
        raf = null
    }
}
