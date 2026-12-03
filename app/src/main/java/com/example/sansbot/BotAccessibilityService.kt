package com.example.sansbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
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

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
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
}
