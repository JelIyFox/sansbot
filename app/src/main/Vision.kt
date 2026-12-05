package com.example.sansbot

// Прямоугольник, охватывающий найденные пиксели одного цвета
class Region {
    var n = 0
    var x0 = Int.MAX_VALUE
    var x1 = -1
    var y0 = Int.MAX_VALUE
    var y1 = -1

    fun reset() {
        n = 0; x0 = Int.MAX_VALUE; x1 = -1; y0 = Int.MAX_VALUE; y1 = -1
    }

    fun add(x: Int, y: Int) {
        n++
        if (x < x0) x0 = x
        if (x > x1) x1 = x
        if (y < y0) y0 = y
        if (y > y1) y1 = y
    }

    fun text(): String = if (n == 0) "нет" else "$n px, x $x0-$x1, y $y0-$y1"
}

// Что бот увидел на одном кадре (все координаты в пикселях полного экрана 2460x1080)
class VisionResult {
    var inBattle = false
    var hpBar = 0
    var hpFrac = 0f   // доля здоровья (жёлтая + лиловая части полоски)
    var krFrac = 0f   // доля лиловой части (KR)
    val white = Region()
    val blue = Region()
    val orange = Region()
    var soulMode = "нет"
    var soulX = 0
    var soulY = 0
    var soulN = 0
    var nLines = 0
    val lineY = IntArray(8)
    val lineX0 = IntArray(8)
    val lineX1 = IntArray(8)

    // Профили по столбцам: для каждого класса (0 белое, 1 синее, 2 оранж., 3 зелёное)
    // и каждого столбца шириной BW пикселей хранится верхняя и нижняя точка объектов
    val profMin = Array(4) { IntArray(Vision.NB) { Int.MAX_VALUE } }
    val profMax = Array(4) { IntArray(Vision.NB) { -1 } }

    fun reset() {
        inBattle = false
        hpBar = 0
        hpFrac = 0f
        krFrac = 0f
        white.reset(); blue.reset(); orange.reset()
        soulMode = "нет"; soulX = 0; soulY = 0; soulN = 0
        nLines = 0
        for (c in 0 until 4) {
            profMin[c].fill(Int.MAX_VALUE)
            profMax[c].fill(-1)
        }
    }

    fun prof(c: Int, fx: Int, fy: Int) {
        if (fx < Vision.X0) return
        val i = (fx - Vision.X0) / Vision.BW
        if (i >= Vision.NB) return
        if (fy < profMin[c][i]) profMin[c][i] = fy
        if (fy > profMax[c][i]) profMax[c][i] = fy
    }

    fun profile(c: Int): String {
        val sb = StringBuilder()
        for (i in 0 until Vision.NB) {
            if (profMax[c][i] >= 0) {
                sb.append(i).append(':').append(profMin[c][i]).append('-')
                    .append(profMax[c][i]).append(' ')
            }
        }
        return sb.toString().trim()
    }

    fun summary(): String {
        val sb = StringBuilder()
        sb.append("душа: ")
        if (soulN > 0) sb.append("$soulMode x=$soulX y=$soulY ($soulN px)")
        else sb.append("не видно")
        sb.append("\nбелое: ").append(white.text())
        sb.append("\nсинее: ").append(blue.text())
        sb.append("\nоранж.: ").append(orange.text())
        sb.append("\nплатформы (зелёные линии): ")
        if (nLines == 0) sb.append("нет")
        else for (i in 0 until nLines) {
            sb.append("\n  y=${lineY[i]} x ${lineX0[i]}-${lineX1[i]}")
        }
        return sb.toString()
    }
}

object Vision {
    // Захват идёт в уменьшенном размере: кадр = экран / S
    const val S = 2
    // Профили столбцов: начало по x, ширина столбца и их количество
    const val X0 = 600
    const val BW = 12
    const val NB = 114

    fun analyze(b: ByteArray, rs: Int, ps: Int, r: VisionResult) {
        r.reset()

        // 1. Бой или нет: по всей полоске здоровья (жёлтая + лиловая KR + тёмно-красная)
        var bar = 0
        for (y in (898 / S)..(946 / S)) {
            for (x in (1133 / S)..(1383 / S)) {
                val o = y * rs + x * ps
                val rr = b[o].toInt() and 255
                val gg = b[o + 1].toInt() and 255
                val bb = b[o + 2].toInt() and 255
                if ((rr > 200 && gg > 200 && bb < 80) ||
                    (rr > 200 && gg < 60 && bb > 200) ||
                    (rr in 140..215 && gg < 40 && bb < 40)) bar++
            }
        }
        r.hpBar = bar
        r.inBattle = bar > 1000
        if (!r.inBattle) return

        // 1b. Здоровье и KR: по средней строке полоски
        var yel = 0
        var mag = 0
        var lost = 0
        val my = 922 / S
        for (x in (1133 / S)..(1383 / S)) {
            val o = my * rs + x * ps
            val rr = b[o].toInt() and 255
            val gg = b[o + 1].toInt() and 255
            val bb = b[o + 2].toInt() and 255
            if (rr > 200 && gg > 200 && bb < 80) yel++
            else if (rr > 200 && gg < 60 && bb > 200) mag++
            else if (rr in 140..215 && gg < 40 && bb < 40) lost++
        }
        val tot = yel + mag + lost
        if (tot > 0) {
            r.hpFrac = (yel + mag).toFloat() / tot
            r.krFrac = mag.toFloat() / tot
        }

        // 2. Арена: душа, опасные объекты, платформы
        var redN = 0; var redX = 0L; var redY = 0L
        var bluN = 0; var bluX = 0L; var bluY = 0L
        var lastMarked = -10

        for (y in (540 / S)..(880 / S)) {
            var green = 0
            var gx0 = Int.MAX_VALUE
            var gx1 = -1
            val fy = y * S
            for (x in (500 / S)..(1960 / S)) {
                val o = y * rs + x * ps
                val rr = b[o].toInt() and 255
                val gg = b[o + 1].toInt() and 255
                val bb = b[o + 2].toInt() and 255
                val fx = x * S

                // платформы: тонкие зелёные линии (могут выходить за рамку)
                if (gg >= 35 && gg > rr + 20 && gg > bb + 20) {
                    green++
                    if (fx < gx0) gx0 = fx
                    if (fx > gx1) gx1 = fx
                    r.prof(3, fx, fy)
                    continue
                }
                if (fx < 857 || fx > 1700) continue

                // душа: красная (255,0,0) или синяя (0,60,255)
                if (fy in 560..875) {
                    if (rr > 235 && gg < 50 && bb < 50) {
                        redN++; redX += fx; redY += fy; continue
                    }
                    if (rr < 40 && gg in 30..95 && bb > 225) {
                        bluN++; bluX += fx; bluY += fy; continue
                    }
                }
                // опасные объекты только внутри рамки (границу рамки не считаем)
                if (fx in 872..1685 && fy in 577..860) {
                    if (rr > 225 && gg > 225 && bb > 225) {
                        r.white.add(fx, fy)
                        r.prof(0, fx, fy)
                    } else if (rr < 70 && gg in 120..215 && bb > 190) {
                        r.blue.add(fx, fy)
                        r.prof(1, fx, fy)
                    } else if (rr > 220 && gg in 100..190 && bb < 90) {
                        r.orange.add(fx, fy)
                        r.prof(2, fx, fy)
                    }
                }
            }
            if (green >= 25) {
                if (y - lastMarked <= 1 && r.nLines > 0) {
                    val i = r.nLines - 1
                    if (gx0 < r.lineX0[i]) r.lineX0[i] = gx0
                    if (gx1 > r.lineX1[i]) r.lineX1[i] = gx1
                } else if (r.nLines < 8) {
                    r.lineY[r.nLines] = fy
                    r.lineX0[r.nLines] = gx0
                    r.lineX1[r.nLines] = gx1
                    r.nLines++
                }
                lastMarked = y
            }
        }

        if (redN > bluN && redN > 40) {
            r.soulMode = "красная"
            r.soulN = redN
            r.soulX = (redX / redN).toInt()
            r.soulY = (redY / redN).toInt()
        } else if (bluN > 40) {
            r.soulMode = "синяя"
            r.soulN = bluN
            r.soulX = (bluX / bluN).toInt()
            r.soulY = (bluY / bluN).toInt()
        }
    }
}
