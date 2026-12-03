package com.example.sansbot

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(32, 64, 32, 32)

        status = TextView(this)
        status.textSize = 18f

        fun btn(t: String, f: () -> Unit): Button {
            val b = Button(this)
            b.text = t
            b.setOnClickListener { f() }
            root.addView(b)
            return b
        }
        root.addView(status)
        btn("1. Специальные возможности") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        btn("2. Разрешить захват экрана") {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            startActivityForResult(mpm.createScreenCaptureIntent(), 100)
        }
        btn("Тест: нажать в центр экрана") {
            val dm = resources.displayMetrics
            BotAccessibilityService.instance
                ?.tap(dm.widthPixels / 2f, dm.heightPixels / 2f)
        }
        btn("Обновить статус") { refresh() }
        btn("Остановить захват") {
            stopService(Intent(this, CaptureService::class.java))
            refresh()
        }
        setContentView(root)
        refresh()
    }

    override fun onResume() { super.onResume(); refresh() }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 100 && res == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java)
            i.putExtra("code", res)
            i.putExtra("data", data)
            startForegroundService(i)
            status.postDelayed({ refresh() }, 800)
        }
    }

    private fun refresh() {
        val acc = if (BotAccessibilityService.instance != null) "включена" else "выключена"
        val cap = if (CaptureService.running) CaptureService.lastInfo else "выключен"
        status.text = "Служба нажатий: $acc\nЗахват экрана: $cap"
    }
}
