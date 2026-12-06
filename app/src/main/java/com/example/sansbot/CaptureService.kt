package com.example.sansbot

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Resources
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager

class CaptureService : Service() {
    companion object {
        var running = false
        var lastInfo = "кадров нет"
        var lastSoul = "душу ещё не видели"
        @Volatile var inBattle = false
        @Volatile var soulMode = "нет"
        @Volatile var soulY = 0
        @Volatile var nPlat = 0
        var battleInfo = "бой: нет данных"
    }
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private var vThread: HandlerThread? = null

    private var bytes = ByteArray(0)
    private val res = VisionResult()
    private var lastBattleSummary = "в бою ещё не были"
    private var lastLogT = 0L

    // Накопительная статистика за весь бой: что и в скольких кадрах бот видел
    private var battleFrames = 0
    private var blueFrames = 0
    private var orangeFrames = 0
    private var platFrames = 0
    private var maxBlue = 0
    private var maxOrange = 0
    private var lastBlue = "ещё не видел"
    private var lastOrange = "ещё не видел"
    private var lastPlat = "ещё не видел"
    private var lastHp = 0
    private var lastKr = 0

    private var frames = 0
    private var fps = 0
    private var maxFps = 0
    private var maxBattleFps = 0
    private var t0 = 0L
    private var procAcc = 0L
    private var procCnt = 0
    private var procMs = 0

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("cap", "Захват экрана", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "cap")
            .setContentTitle("Sans Bot")
            .setContentText("Захват экрана включён")
            .setSmallIcon(android.R.drawable.ic_menu_camera).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection = mpm.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, Handler(Looper.getMainLooper()))

        // Полный размер экрана, захват делаем в уменьшенном размере (1/S)
        val dm = Resources.getSystem().displayMetrics
        val wm = getSystemService(WindowManager::class.java)
        val real: Rect = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds
                         else Rect(0, 0, dm.widthPixels, dm.heightPixels)
        val w = maxOf(real.width(), real.height()) / Vision.S
        val h = minOf(real.width(), real.height()) / Vision.S

        // Обработка кадров идёт в отдельном потоке, чтобы не тормозить интерфейс
        vThread = HandlerThread("vision").also { it.start() }
        val vHandler = Handler(vThread!!.looper)

        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        vd = projection?.createVirtualDisplay("cap", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, null)

        reader!!.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage()
            if (img != null) {
                val t1 = SystemClock.elapsedRealtime()
                val iw = img.width
                val ih = img.height
                val plane = img.planes[0]
                val buf = plane.buffer
                val need = buf.remaining()
                if (bytes.size != need) bytes = ByteArray(need)
                buf.get(bytes)
                val rs = plane.rowStride
                val ps = plane.pixelStride
                img.close()

                Vision.analyze(bytes, rs, ps, res)

                val now = SystemClock.elapsedRealtime()
                procAcc += now - t1
                procCnt++
                frames++
                if (now - t0 >= 1000) {
                    fps = frames
                    frames = 0
                    t0 = now
                    procMs = if (procCnt > 0) (procAcc / procCnt).toInt() else 0
                    procAcc = 0
                    procCnt = 0
                    if (fps > maxFps) maxFps = fps
                    if (res.inBattle && fps > maxBattleFps) maxBattleFps = fps
                }
                inBattle = res.inBattle
                soulMode = res.soulMode
                soulY = if (res.soulN > 0) res.soulY else 0
                nPlat = res.nLines
                lastInfo = "кадр ${iw}x${ih} (1/${Vision.S}), $fps кадр/с " +
                    "(макс. $maxFps, в бою $maxBattleFps), обработка $procMs мс"
                if (res.soulN > 0) {
                    lastSoul = "душа: ${res.soulMode} x=${res.soulX}, y=${res.soulY} (${res.soulN} px)"
                }

                if (res.inBattle) {
                    battleFrames++
                    lastHp = Math.round(res.hpFrac * 92)
                    lastKr = Math.round(res.krFrac * 92)
                    if (res.blue.n >= 6) {
                        blueFrames++
                        if (res.blue.n > maxBlue) maxBlue = res.blue.n
                        lastBlue = res.blue.text()
                    }
                    if (res.orange.n >= 6) {
                        orangeFrames++
                        if (res.orange.n > maxOrange) maxOrange = res.orange.n
                        lastOrange = res.orange.text()
                    }
                    if (res.nLines > 0) {
                        platFrames++
                        val sb = StringBuilder()
                        for (i in 0 until res.nLines) {
                            sb.append("y=${res.lineY[i]} x ${res.lineX0[i]}-${res.lineX1[i]}; ")
                        }
                        lastPlat = sb.toString()
                    }
                    lastBattleSummary = res.summary()

                    // запись кадра в лог (не чаще раза в 15 мс)
                    if (Recorder.active && now - lastLogT >= 15) {
                        lastLogT = now
                        Recorder.add(
                            "F,$now,$lastHp,$lastKr,${res.soulMode},${res.soulX},${res.soulY}," +
                            "${res.soulN}|W ${res.profile(0)}|B ${res.profile(1)}" +
                            "|O ${res.profile(2)}|G ${res.profile(3)}")
                    }
                }
                battleInfo = "бой: ${if (res.inBattle) "да" else "нет"} (полоска ${res.hpBar})\n" +
                    "здоровье: $lastHp из 92, KR: $lastKr\n" +
                    "кадров боя всего: $battleFrames\n" +
                    "синее: в $blueFrames кадрах (макс. $maxBlue px), последнее: $lastBlue\n" +
                    "оранж.: в $orangeFrames кадрах (макс. $maxOrange px), последнее: $lastOrange\n" +
                    "платформы: в $platFrames кадрах, последние: $lastPlat\n" +
                    "--- последний кадр боя ---\n$lastBattleSummary"
            }
        }, vHandler)
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        inBattle = false
        soulMode = "нет"
        soulY = 0
        nPlat = 0
        vd?.release()
        reader?.close()
        projection?.stop()
        vThread?.quitSafely()
        super.onDestroy()
    }
}
