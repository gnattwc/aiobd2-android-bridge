package dev.aiobd2.bridge

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** A pair of loopback-connected sockets: (connecting side, accepted side). */
fun socketPair(): Pair<Socket, Socket> {
    val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    val a = Socket(InetAddress.getLoopbackAddress(), server.localPort)
    val b = server.accept()
    server.close()
    return a to b
}

/** Blocking read of exactly [n] bytes (test sockets carry a soTimeout). */
fun Socket.readExactly(n: Int): ByteArray {
    val buf = ByteArray(n)
    var off = 0
    while (off < n) {
        val r = getInputStream().read(buf, off, n - off)
        check(r >= 0) { "EOF after $off of $n bytes" }
        off += r
    }
    return buf
}
