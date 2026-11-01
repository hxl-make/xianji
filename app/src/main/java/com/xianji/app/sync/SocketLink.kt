package com.xianji.app.sync

import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

/** Wi-Fi 下的 TCP 连接。 */
class SocketLink(private val socket: Socket) : Link {
    init {
        // 摇一摇加入时要等主人点「同意」（最多 60 秒），读超时要比它长
        socket.soTimeout = 75_000
        socket.tcpNoDelay = true
    }

    override val input: InputStream get() = socket.getInputStream()
    override val output: OutputStream get() = socket.getOutputStream()
    override fun close() = socket.close()
}
