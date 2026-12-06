package com.example.sansbot

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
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

        fun btn(t: String, f: () -> Unit) {
            val b = Button(this)
            b.text = t
            b.setOnClickListener { f() }
            root.addView(b)
        }
        root.addView(status)
        btn("1. Специальные возможности") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        btn("2. Разрешить захват экрана") {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            startActivityForResult(mpm.createScreenCaptureIntent(), 100)
        }
        btn("СЕССИЯ: всё автоматически (через 5 сек)") {
            Handler(Looper.getMainLooper()).postDelayed({
                BotAccessibilityService.instance?.startSession()
            }, 5000)
            refresh()
        }
        btn("СЕССИЯ: стоп и сохранить лог") {
            BotAccessibilityService.instance?.stopSession()
            Thread {
                Recorder.stopAndSave(this)
                runOnUiThread { refresh() }
            }.start()
        }
        btn("Тест джойстика (через 5 сек)") {
            val s = BotAccessibilityService.instance
            val h = Handler(Looper.getMainLooper())
            if (s != null) {
                val dirs = listOf(1f, -1f, 1f, -1f)
                dirs.forEachIndexed { i, d ->
                    h.postDelayed({ s.joystick(d, 0f) }, 5000L + i * 1200L)
                }
            }
        }
        btn("Тест Z → X (через 5 сек)") {
            val s = BotAccessibilityService.instance
            val h = Handler(Looper.getMainLooper())
            h.postDelayed({ s?.tap(Controls.Z.first, Controls.Z.second) }, 5000)
            h.postDelayed({ s?.tap(Controls.X.first, Controls.X.second) }, 6500)
        }
        btn("Автопилот: идти к бою (через 5 сек)") {
            Handler(Looper.getMainLooper()).postDelayed({
                BotAccessibilityService.instance?.startWalk()
            }, 5000)
        }
        btn("Стоп автопилот") {
            BotAccessibilityService.instance?.stopWalk()
        }
        btn("Запись боя: старт") {
            Recorder.start()
            Recorder.add(Recorder.HEADER)
            refresh()
        }
        btn("Запись боя: стоп и сохранить в Загрузки") {
            Thread {
                Recorder.stopAndSave(this)
                runOnUiThread { refresh() }
            }.start()
        }
        btn("Калибровка (через 5 сек)") {
            Handler(Looper.getMainLooper()).postDelayed({
                BotAccessibilityService.instance?.startCalib()
            }, 5000)
        }
        btn("Стоп калибровка") {
            BotAccessibilityService.instance?.stopCalib()
        }
        btn("Обновить статус") { refresh() }
        btn("Остановить захват") {
            stopService(Intent(this, CaptureService::class.java))
            refresh()
        }
        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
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
        val svc = BotAccessibilityService.instance
        val acc = if (svc != null) "включена" else "выключена"
        val cap = if (CaptureService.running) CaptureService.lastInfo else "выключен"
        val rec = if (Recorder.active) "идёт, строк: ${Recorder.lines}" else "не идёт"
        val cal = if (svc?.calib == true) "идёт" else "выкл."
        val ses = if (svc?.session == true) "идёт" else "выкл."
        status.text = "Служба нажатий: $acc\nЗахват экрана: $cap\n" +
            "Сессия: $ses\nЗапись: $rec\nПоследний файл: ${Recorder.lastSaved}\n" +
            "Калибровка: $cal\n${CaptureService.lastSoul}\n${CaptureService.battleInfo}"
    }
}
