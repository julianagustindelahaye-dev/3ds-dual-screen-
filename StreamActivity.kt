package dev.dualscreen.client

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

class StreamActivity : Activity(), SurfaceHolder.Callback {
    private var net: NetClient? = null
    private var decoder: VideoDecoder? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var host: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = intent.getStringExtra("host") ?: run { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()

        // La pantalla táctil de la 3DS es 4:3 (320x240): la centramos con barras negras.
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(dm)
        val sw = maxOf(dm.widthPixels, dm.heightPixels)
        val sh = minOf(dm.widthPixels, dm.heightPixels)
        var w = sw
        var h = w * 3 / 4
        if (h > sh) { h = sh; w = h * 4 / 3 }

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        val sv = SurfaceView(this)
        root.addView(sv, FrameLayout.LayoutParams(w, h, Gravity.CENTER))
        setContentView(root)

        sv.holder.addCallback(this)
        sv.setOnTouchListener { v, e -> handleTouch(v, e) }
    }

    private fun handleTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.requestUnbufferedDispatch(e)   // sin agrupar eventos: menos latencia
                sendPoint(v, e, true)
            }
            MotionEvent.ACTION_MOVE -> sendPoint(v, e, true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> net?.sendTouch(false, 0, 0)
        }
        return true
    }

    private fun sendPoint(v: View, e: MotionEvent, down: Boolean) {
        val x = (e.getX(0) * 320f / v.width).toInt().coerceIn(0, 319)
        val y = (e.getY(0) * 240f / v.height).toInt().coerceIn(0, 239)
        net?.sendTouch(down, x, y)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        else
            @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = wm.createWifiLock(mode, "dualscreen").also { it.acquire() }

        val dec = VideoDecoder(holder.surface).also { it.start() }
        decoder = dec
        net = NetClient(host) { data, len -> dec.feed(data, len) }.also { it.start() }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        net?.stop(); net = null
        decoder?.stop(); decoder = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }
}
