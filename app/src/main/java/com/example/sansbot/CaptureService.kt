package com.example.sansbot

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Resources
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.Build
import android.view.WindowManager

class CaptureService : Service() {
    companion object {
        var running = false
        var lastInfo = "кадров нет"
        var lastSoul = "сердце ещё не видели"
    }
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private var frames = 0
    private var fps = 0
    private var t0 = 0L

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

        val dm = Resources.getSystem().displayMetrics
        val w = maxOf(dm.widthPixels, dm.heightPixels)
        val h = minOf(dm.widthPixels, dm.heightPixels)
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        vd = projection?.createVirtualDisplay("cap", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, null)

        reader!!.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage()
            if (img != null) {
                val now = SystemClock.elapsedRealtime()
                frames++
                if (now - t0 >= 1000) { fps = frames; frames = 0; t0 = now }
                lastInfo = "кадр ${img.width}x${img.height}, $fps кадр/с"

                val plane = img.planes[0]
                val buf = plane.buffer
                val rs = plane.rowStride
                val ps = plane.pixelStride
                var sx = 0L
                var sy = 0L
                var cnt = 0
                var y = 0
                while (y < img.height) {
                    var x = 0
                    while (x < img.width) {
                        val o = y * rs + x * ps
                        val rr = buf.get(o).toInt() and 255
                        val gg = buf.get(o + 1).toInt() and 255
                        val bb = buf.get(o + 2).toInt() and 255
                        if (rr > 220 && gg < 40 && bb < 40) { sx += x; sy += y; cnt++ }
                        x += 3
                    }
                    y += 3
                }
                if (cnt > 3) lastSoul = "сердце: x=${sx / cnt}, y=${sy / cnt} (точек $cnt)"
                img.close()
            }
        }, Handler(Looper.getMainLooper()))
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        vd?.release()
        reader?.close()
        projection?.stop()
        super.onDestroy()
    }
}
