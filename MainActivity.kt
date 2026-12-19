package dev.dualscreen.client

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val pad = (24 * resources.displayMetrics.density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val title = TextView(this).apply {
            text = "Pantalla táctil 3DS"
            textSize = 20f
        }
        val ip = EditText(this).apply {
            hint = "IP del host (ej. 192.168.43.1)"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(prefs.getString("host", "192.168.43.1"))
        }
        val go = Button(this).apply {
            text = "Conectar"
            setOnClickListener {
                val h = ip.text.toString().trim()
                if (h.isNotEmpty()) {
                    prefs.edit().putString("host", h).apply()
                    startActivity(
                        Intent(this@MainActivity, StreamActivity::class.java)
                            .putExtra("host", h)
                    )
                }
            }
        }
        layout.addView(title)
        layout.addView(ip)
        layout.addView(go)
        setContentView(layout)
    }
}
