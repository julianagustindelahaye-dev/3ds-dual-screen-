package dev.dualscreen.client

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import kotlin.concurrent.thread

/** Decodificador H.264 de baja latencia que dibuja directo en la Surface. */
class VideoDecoder(private val surface: Surface) {
    private var codec: MediaCodec? = null
    private var outThread: Thread? = null
    @Volatile private var running = false

    fun start() {
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 320, 240)
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, NetClient.FRAME_BUF)
        if (Build.VERSION.SDK_INT >= 30) fmt.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        if (Build.VERSION.SDK_INT >= 23) fmt.setInteger(MediaFormat.KEY_PRIORITY, 0) // tiempo real

        val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        c.configure(fmt, surface, null, 0)
        c.start()
        codec = c
        running = true
        outThread = thread(name = "decoder-out", isDaemon = true) { drain(c) }
    }

    /** No bloquea: si el decoder no tiene buffer libre, descarta el frame y devuelve false. */
    fun feed(data: ByteArray, len: Int): Boolean {
        val c = codec ?: return false
        return try {
            val i = c.dequeueInputBuffer(0)
            if (i < 0) return false
            val b = c.getInputBuffer(i) ?: return false
            b.clear()
            b.put(data, 0, len)
            c.queueInputBuffer(i, 0, len, System.nanoTime() / 1000, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun drain(c: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (running) {
            try {
                val i = c.dequeueOutputBuffer(info, 10_000)
                if (i >= 0) c.releaseOutputBuffer(i, true)   // render inmediato
            } catch (e: IllegalStateException) {
                break
            } catch (e: Exception) {
                if (!running) break
            }
        }
    }

    fun stop() {
        running = false
        try { outThread?.join(200) } catch (_: Exception) {}
        try { codec?.stop() } catch (_: Exception) {}
        try { codec?.release() } catch (_: Exception) {}
        codec = null
    }
}
