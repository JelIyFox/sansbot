package com.example.sansbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

// Координаты взяты со скриншота игры 2460x1080 (телефон держим в той же ориентации)
object Controls {
    val JOY = Pair(565f, 780f)
    const val JOY_R = 200f
    val Z = Pair(1725f, 875f)
    val X = Pair(1905f, 785f)
    val C = Pair(2090f, 700f)
}

class Act(val name: String, val dx: Float, val dy: Float, val ms: Long)

class BotAccessibilityService : AccessibilityService() {
    companion object { var instance: BotAccessibilityService? = null }

    @Volatile var autoWalk = false
    @Volatile var calib = false
    @Volatile var session = false
    private var calibIdx = 0
    private var menuTicks = 0
    private var lastReset = 0L
    private var notBattleSince = 0L
    private val main = Handler(Looper.getMainLooper())

    // Сценарий калибровки: движение для красной души, прыжки для синей
    private val redSeq = listOf(
        Act("L300", -1f, 0f, 300), Act("R300", 1f, 0f, 300),
        Act("U300", 0f, -1f, 300), Act("D300", 0f, 1f, 300),
        Act("L150", -1f, 0f, 150), Act("R150", 1f, 0f, 150))
    private val blueSeq = listOf(
        Act("U100", 0f, -1f, 100), Act("U200", 0f, -1f, 200),
        Act("U300", 0f, -1f, 300), Act("U450", 0f, -1f, 450),
        Act("L300", -1f, 0f, 300), Act("R300", 1f, 0f, 300))

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
        autoWalk = false
        calib = false
        session = false
        instance = null
        return super.onUnbind(intent)
    }

    fun tap(x: Float, y: Float, ms: Long = 100) {
        Recorder.add("A,${SystemClock.elapsedRealtime()},tap,${x.toInt()},${y.toInt()},$ms")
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
        Recorder.add("A,${SystemClock.elapsedRealtime()},hold,$dx,$dy,$ms")
        val x = Controls.JOY.first + dx * Controls.JOY_R * 0.9f
        val y = Controls.JOY.second + dy * Controls.JOY_R * 0.9f
        val p = Path().apply { moveTo(x, y); lineTo(x + 1f, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, ms)).build()
        dispatchGesture(g, null, null)
    }

    // Вернуть курсор меню боя на «БИТВА»: закрыть подменю кнопкой X и держать влево.
    // Новый жест заодно обрывает любой ещё идущий жест (например, ходьбу вправо).
    fun menuReset() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastReset < 2500) return
        lastReset = now
        Recorder.add("A,$now,menuReset")
        val lx = Controls.JOY.first - Controls.JOY_R * 0.9f
        val ly = Controls.JOY.second
        val b = GestureDescription.Builder()
        val holdPath = Path().apply { moveTo(lx, ly); lineTo(lx - 1f, ly) }
        b.addStroke(GestureDescription.StrokeDescription(holdPath, 0, 1500))
        for (t in listOf(0L, 400L, 800L)) {
            val p = Path().apply { moveTo(Controls.X.first, Controls.X.second) }
            b.addStroke(GestureDescription.StrokeDescription(p, t, 100))
        }
        dispatchGesture(b.build(), null, null)
    }

    // Автопилот до боя: держим вправо и нажимаем Z (пропуск диалогов и экрана
    // поражения), пока на экране не появится полоска здоровья боя
    fun startWalk() {
        if (autoWalk) return
        autoWalk = true
        walkStep()
    }

    fun stopWalk() { autoWalk = false }

    private fun walkStep() {
        if (!autoWalk) return
        if (CaptureService.inBattle) {
            // бой начался: прекращаем ходьбу и возвращаем курсор меню на «БИТВА»
            autoWalk = false
            if (CaptureService.soulMode == "нет") menuReset()
            return
        }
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

    // Калибровка: в бою выполняем заранее заданные движения, чтобы по записи
    // измерить скорость души и высоту прыжков; в меню жмём Z, чтобы шли ходы
    fun startCalib() {
        if (calib) return
        calib = true
        calibIdx = 0
        menuTicks = 0
        calibTick()
    }

    fun stopCalib() { calib = false }

    private fun calibTick() {
        if (!calib) return
        if (!CaptureService.inBattle) {
            menuTicks = 0
            main.postDelayed({ calibTick() }, 200)
            return
        }
        if (CaptureService.soulMode == "нет") {
            // Меню или диалог. В начале и затем примерно каждые 8 секунд без атаки
            // возвращаем курсор на «БИТВА», в остальное время жмём Z
            menuTicks++
            if (menuTicks % 12 == 1) {
                menuReset()
                main.postDelayed({ calibTick() }, 1700)
                return
            }
            tap(Controls.Z.first, Controls.Z.second)
            main.postDelayed({ calibTick() }, 700)
            return
        }
        menuTicks = 0
        val blue = CaptureService.soulMode == "синяя"
        // Прыжки меряем только в чистый момент: душа стоит на полу, платформ нет
        if (blue && (CaptureService.soulY < 840 || CaptureService.nPlat > 0)) {
            main.postDelayed({ calibTick() }, 150)
            return
        }
        val seq = if (blue) blueSeq else redSeq
        val a = seq[calibIdx % seq.size]
        calibIdx++
        Recorder.add("C,${SystemClock.elapsedRealtime()},${CaptureService.soulMode},${a.name}")
        hold(a.dx, a.dy, a.ms)
        main.postDelayed({ calibTick() }, a.ms + 900)
    }

    // Сессия: всё делается автоматически. Не в бою: идём к Сансу и жмём Z
    // (в том числе на экране поражения). В бою: калибровка. Лог сохраняется сам.
    fun startSession() {
        if (session) return
        session = true
        notBattleSince = SystemClock.elapsedRealtime()
        if (!Recorder.active) {
            Recorder.start()
            Recorder.add(Recorder.HEADER)
        }
        startCalib()
        sessionTick()
    }

    fun stopSession() {
        session = false
        stopWalk()
        stopCalib()
    }

    private fun sessionTick() {
        if (!session) return
        val now = SystemClock.elapsedRealtime()
        if (CaptureService.inBattle) {
            notBattleSince = now
        } else if (now - notBattleSince > 2000 && !autoWalk) {
            startWalk()
        }
        // автосохранение лога, когда он вырос
        if (Recorder.active && Recorder.size() > 5_000_000) {
            Recorder.stopAndSave(this)
            Recorder.start()
            Recorder.add(Recorder.HEADER)
        }
        main.postDelayed({ sessionTick() }, 500)
    }
}
