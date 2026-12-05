package com.example.sansbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

// Координаты взяты со скриншота игры 2460x1080 (телефон держим в той же ориентации)
object Controls {
    val JOY = Pair(565f, 780f)
    const val JOY_R = 200f
    val Z = Pair(1725f, 875f)
    val X = Pair(1905f, 785f)
    val C = Pair(2090f, 700f)
}

class BotAccessibilityService : AccessibilityService() {
    companion object { var instance: BotAccessibilityService? = null }

    @Volatile var autoWalk = false
    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
        autoWalk = false
        instance = null
        return super.onUnbind(intent)
    }

    fun tap(x: Float, y: Float, ms: Long = 100) {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, ms)).build()
        dispatchGesture(g, null, null)
    }

    // Тянем джойстик от центра в сторону (dx, dy), значения от -1 до 1
    fun joystick(dx: Float, dy: Float, ms: Long = 800) {
        val p = Path().apply {
            moveTo(Controls.JOY.first, Controls.JOY.second)
            lineTo(Controls.JOY.first + dx * Controls.JOY_R,
                   Controls.JOY.second + dy * Controls.JOY_R)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, ms)).build()
        dispatchGesture(g, null, null)
    }

    // Держим джойстик в направлении (dx, dy) ровно ms миллисекунд
    fun hold(dx: Float, dy: Float, ms: Long) {
        val x = Controls.JOY.first + dx * Controls.JOY_R * 0.9f
        val y = Controls.JOY.second + dy * Controls.JOY_R * 0.9f
        val p = Path().apply { moveTo(x, y); lineTo(x + 1f, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, ms)).build()
        dispatchGesture(g, null, null)
    }

    // Автопилот до боя: держим вправо и нажимаем Z (пропуск диалогов),
    // пока на экране не появится полоска здоровья боя
    fun startWalk() {
        if (autoWalk) return
        autoWalk = true
        walkStep()
    }

    fun stopWalk() { autoWalk = false }

    private fun walkStep() {
        if (!autoWalk) return
        if (CaptureService.inBattle) { autoWalk = false; return }
        val x = Controls.JOY.first + Controls.JOY_R * 0.9f
        val y = Controls.JOY.second
        val b = GestureDescription.Builder()
        val holdPath = Path().apply { moveTo(x, y); lineTo(x + 1f, y) }
        b.addStroke(GestureDescription.StrokeDescription(holdPath, 0, 1200))
        for (t in listOf(0L, 400L, 800L)) {
            val p = Path().apply { moveTo(Controls.Z.first, Controls.Z.second) }
            b.addStroke(GestureDescription.StrokeDescription(p, t, 100))
        }
        val ok = dispatchGesture(b.build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { walkStep() }
            override fun onCancelled(g: GestureDescription?) {
                main.postDelayed({ walkStep() }, 100)
            }
        }, null)
        if (!ok) main.postDelayed({ walkStep() }, 300)
    }
}
