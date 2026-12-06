package com.example.sansbot

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

// Запись боя в текстовый файл: положение души, объекты, здоровье и действия бота
object Recorder {
    const val HEADER = "# F,t_мс,hp,kr,режим,sx,sy,sn | W белое | B синее | O оранж. | G зелёное;" +
        " профиль: столбец:ymin-ymax, столбец=(x-600)/12; A=действие; C=шаг калибровки"

    @Volatile var active = false
    @Volatile var lines = 0
    @Volatile var lastSaved = "ещё не сохраняли"
    private val sb = StringBuilder()
    private const val MAX_CHARS = 8_000_000

    @Synchronized
    fun start() {
        sb.setLength(0)
        lines = 0
        active = true
    }

    @Synchronized
    fun size(): Int = sb.length

    @Synchronized
    fun add(s: String) {
        if (!active) return
        if (sb.length > MAX_CHARS) { active = false; return }
        sb.append(s).append('\n')
        lines++
    }

    @Synchronized
    fun stopAndSave(ctx: Context) {
        active = false
        if (sb.isEmpty()) { lastSaved = "лог пустой"; return }
        val name = "sansbot_log_${System.currentTimeMillis() / 1000}.txt"
        val bytes = sb.toString().toByteArray(Charsets.UTF_8)
        lastSaved = try {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues()
                v.put(MediaStore.Downloads.DISPLAY_NAME, name)
                v.put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                ctx.contentResolver.openOutputStream(uri!!)!!.use { it.write(bytes) }
                "Загрузки/$name (${bytes.size / 1024} КБ, $lines строк)"
            } else {
                val f = File(ctx.getExternalFilesDir(null), name)
                f.writeBytes(bytes)
                "${f.absolutePath} (${bytes.size / 1024} КБ)"
            }
        } catch (e: Exception) {
            "ошибка сохранения: ${e.message}"
        }
        sb.setLength(0)
    }
}
