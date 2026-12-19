package dev.dualscreen.client

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Cliente UDP. Usa UN solo socket: el host aprende nuestra IP:puerto del HELLO
 * y nos manda el video a ese mismo destino. Ver PROTOCOL.md.
 *
 * onFrame(data, len) se llama en el hilo de recepción con un frame H.264 completo
 * (Annex B). Debe devolver false si no pudo consumirlo (se pedirá un keyframe).
 */
class NetClient(
    private val host: String,
    private val onFrame: (data: ByteArray, len: Int) -> Boolean
) {
    companion object {
        const val HOST_PORT = 5001
        const val MAX_PAYLOAD = 1200
        const val HEADER = 9
        const val MAX_FRAGS = 200
        const val FRAME_BUF = MAX_FRAGS * MAX_PAYLOAD

        const val T_HELLO: Byte = 1
        const val T_TOUCH: Byte = 2
        const val T_REQ_IDR: Byte = 3
    }

    @Volatile private var running = false
    private var socket: DatagramSocket? = null
    private val outQueue = LinkedBlockingQueue<ByteArray>()
    private val threads = mutableListOf<Thread>()
    private var touchSeq = 0          // solo se toca desde el hilo de UI
    private var lastIdrReq = 0L       // solo se toca desde el hilo de recepción

    fun start() {
        running = true
        val s = DatagramSocket()
        try { s.receiveBufferSize = 1 shl 20 } catch (_: Exception) {}
        socket = s
        threads.add(thread(name = "net-recv", isDaemon = true) { recvLoop(s) })
        threads.add(thread(name = "net-send", isDaemon = true) { sendLoop(s) })
    }

    fun stop() {
        running = false
        socket?.close()
        threads.forEach { it.interrupt() }
        threads.clear()
    }

    /** x in 0..319, y in 0..239 (coordenadas de la pantalla táctil de la 3DS). */
    fun sendTouch(down: Boolean, x: Int, y: Int) {
        val seq = touchSeq++
        val b = ByteArray(10)
        b[0] = T_TOUCH
        b[1] = (seq ushr 24).toByte()
        b[2] = (seq ushr 16).toByte()
        b[3] = (seq ushr 8).toByte()
        b[4] = seq.toByte()
        b[5] = if (down) 1 else 0
        b[6] = (x ushr 8).toByte()
        b[7] = x.toByte()
        b[8] = (y ushr 8).toByte()
        b[9] = y.toByte()
        outQueue.offer(b)
    }

    private fun requestIdr() {
        val now = System.nanoTime()
        if (now - lastIdrReq > 100_000_000L) {   // máx. 10 pedidos/s
            lastIdrReq = now
            outQueue.offer(byteArrayOf(T_REQ_IDR))
        }
    }

    private fun sendLoop(s: DatagramSocket) {
        val addr = try { InetAddress.getByName(host) } catch (e: Exception) { return }
        val hello = byteArrayOf(T_HELLO)
        try { s.send(DatagramPacket(hello, hello.size, addr, HOST_PORT)) } catch (_: Exception) {}
        while (running) {
            // Si no hay nada que mandar en 500 ms, mandamos HELLO como keepalive.
            val b = (try {
                outQueue.poll(500, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                break
            }) ?: hello
            try { s.send(DatagramPacket(b, b.size, addr, HOST_PORT)) } catch (_: Exception) {}
        }
    }

    private fun recvLoop(s: DatagramSocket) {
        val buf = ByteArray(1500)
        val p = DatagramPacket(buf, buf.size)
        val frame = ByteArray(FRAME_BUF)
        val got = BooleanArray(MAX_FRAGS)

        var haveCur = false
        var curId = 0
        var count = 0
        var gotN = 0
        var isKey = false
        var total = 0
        var done = false
        var waitKey = true   // hasta recibir el primer keyframe completo

        while (running) {
            try {
                p.length = buf.size
                s.receive(p)
            } catch (e: Exception) {
                if (!running) break else continue
            }
            val n = p.length
            if (n <= HEADER) continue

            val id = ((buf[0].toInt() and 0xFF) shl 24) or ((buf[1].toInt() and 0xFF) shl 16) or
                    ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
            val idx = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
            val cnt = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
            val flags = buf[8].toInt() and 0xFF
            val len = n - HEADER
            if (cnt == 0 || cnt > MAX_FRAGS || idx >= cnt || len > MAX_PAYLOAD) continue

            if (!haveCur || id != curId) {
                if (haveCur && (id - curId) < 0) continue          // frame viejo, ignorar
                if (haveCur && !done) {                             // el anterior quedó incompleto
                    waitKey = true
                    requestIdr()
                }
                haveCur = true
                curId = id
                count = cnt
                gotN = 0
                total = 0
                done = false
                isKey = (flags and 1) != 0
                java.util.Arrays.fill(got, 0, cnt, false)
            }
            if (done || idx >= count || got[idx]) continue

            System.arraycopy(buf, HEADER, frame, idx * MAX_PAYLOAD, len)
            got[idx] = true
            gotN++
            if (idx == count - 1) total = idx * MAX_PAYLOAD + len

            if (gotN == count) {
                done = true
                if (waitKey && !isKey) {
                    requestIdr()
                    continue
                }
                if (isKey) waitKey = false
                if (!onFrame(frame, total)) {
                    waitKey = true
                    requestIdr()
                }
            }
        }
    }
}
