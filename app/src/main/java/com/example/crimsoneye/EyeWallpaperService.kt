package com.example.crimsoneye

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import kotlin.math.*
import kotlin.random.Random

class EyeWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = EyeEngine()

    inner class EyeEngine : Engine(), SensorEventListener {
        private val handler = Handler(Looper.getMainLooper())
        private val sm = getSystemService(SENSOR_SERVICE) as SensorManager
        private val paint = Paint().apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            isAntiAlias = false
        }
        private val ramp = " .'`^:;-~=+*xoO#%@"
        private val glyphs = ramp.map { it.toString() }
        private val tr = intArrayOf(255, 255, 40, 40)
        private val tg = intArrayOf(10, 170, 170, 255)
        private val tb = intArrayOf(20, 20, 255, 90)
        private val tab = DoubleArray(65536).also {
            val rnd = Random(7)
            for (i in it.indices) it[i] = rnd.nextDouble()
        }

        private var visible = false
        private var W = 0; private var H = 0
        private var cols = 100; private var rows = 0
        private var cw = 0f; private var ch = 0f
        private var eyeA = 1f; private var eyeB = 1f

        private var tx = 0f; private var ty = 0f
        private var gx = 0f; private var gy = 0f
        private var tiltX = 0f; private var tiltY = 0f
        private var pupil = 1f; private var tp = 1f
        private var lastTouch = 0L
        private var glitch = 0f
        private var blink = 0f
        private var nextBlink = 2.0
        private var idleT = 0.0
        private var anger = 0f
        private var dim = 0f
        private var flash = 0f
        private var fb = 0f
        private var shakeX = 0f; private var shakeY = 0f

        private var fx = 0
        private var lastFx = 0
        private var fxStart = 0.0
        private var tintPick = 1
        private var rx = 0.0; private var ry = 0.0
        private var dartNext = 0.0
        private var fxId = 0
        private var fxTime = 0.0
        private var fxProg = 0.0
        private var tint = 0

        private val t0 = SystemClock.uptimeMillis()

        private val tick = object : Runnable {
            override fun run() { draw(); if (visible) handler.postDelayed(this, 33) }
        }

        override fun onCreate(sh: SurfaceHolder) {
            super.onCreate(sh)
            setTouchEventsEnabled(true)
        }

        override fun onSurfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {
            super.onSurfaceChanged(h, f, w, hh)
            W = w; H = hh
            cols = if (w < 1400) 100 else 170
            cw = W.toFloat() / cols; ch = cw * 2f
            rows = ceil(H / ch).toInt()
            paint.textSize = ch * 0.85f
            eyeA = min(W * 0.52f, H * 0.6f)
            eyeB = eyeA * 0.55f
        }

        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            handler.removeCallbacks(tick)
            if (v) {
                sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                    sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
                }
                handler.post(tick)
            } else sm.unregisterListener(this)
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(tick)
            sm.unregisterListener(this)
            super.onDestroy()
        }

        private fun durOf(id: Int): Double = when (id) {
            3 -> 3.5
            4 -> 3.5
            5 -> 1.6
            7 -> 4.5
            8 -> 2.5
            9 -> 1.8
            10 -> 1.4
            else -> 0.0
        }

        private fun trigger(t: Double, x: Float, y: Float) {
            var id: Int
            do { id = Random.nextInt(1, 11) } while (id == lastFx)
            lastFx = id
            fx = id
            fxStart = t
            tintPick = Random.nextInt(1, 4)
            when (id) {
                1 -> { fb = 0.85f; dim = 0.92f; glitch = 1f }
                2 -> { anger = 1f; dim = 0.5f; fb = 0.5f; glitch = 0.8f }
                5 -> { rx = x.toDouble(); ry = y.toDouble() }
                6 -> { flash = 1f; fb = 0.85f }
                else -> {}
            }
            anger = min(1f, anger + 0.12f)
        }

        override fun onTouchEvent(e: MotionEvent) {
            if (W == 0) return
            lastTouch = SystemClock.uptimeMillis()
            tx = (e.x / W - 0.5f) * 2f
            ty = (e.y / H - 0.5f) * 2f
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val nx = (e.x - W / 2f) / eyeA
                    val ny = (e.y - H / 2f) / (eyeB * 1.1f)
                    if (nx * nx + ny * ny < 1f) {
                        tp = 0.4f
                        trigger((SystemClock.uptimeMillis() - t0) / 1000.0, e.x, e.y)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tp = 1f
            }
        }

        override fun onSensorChanged(e: SensorEvent) {
            tiltX = (-e.values[0] / 5f).coerceIn(-1f, 1f)
            tiltY = ((e.values[1] - 5f) / 5f).coerceIn(-1f, 1f)
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}

        private fun hi(x: Int, y: Int): Double {
            var h = x * 374761393 + y * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0xffff) / 65535.0
        }
        private fun vnoise(x: Double, y: Double): Double {
            val fxl = floor(x); val fyl = floor(y)
            val xi = fxl.toInt(); val yi = fyl.toInt()
            val xf = x - fxl; val yf = y - fyl
            val u = xf * xf * (3 - 2 * xf); val v = yf * yf * (3 - 2 * yf)
            val a = tab[(xi and 255) or ((yi and 255) shl 8)]
            val b = tab[((xi + 1) and 255) or ((yi and 255) shl 8)]
            val c = tab[(xi and 255) or (((yi + 1) and 255) shl 8)]
            val d = tab[((xi + 1) and 255) or (((yi + 1) and 255) shl 8)]
            return a * (1 - u) * (1 - v) + b * u * (1 - v) + c * (1 - u) * v + d * u * v
        }
        private fun smooth(e0: Double, e1: Double, x: Double): Double {
            val k = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
            return k * k * (3 - 2 * k)
        }

        private fun draw() {
            if (W == 0) return
            val t = (SystemClock.uptimeMillis() - t0) / 1000.0

            val fxT = t - fxStart
            val dur = durOf(fx)
            val act = fx != 0 && fxT < dur
            fxId = if (act) fx else 0
            fxTime = fxT
            fxProg = if (act) fxT / dur else 0.0
            tint = if (act && (fx == 3 || fx == 4 || fx == 9)) tintPick else 0

            val touching = SystemClock.uptimeMillis() - lastTouch < 2500
            if (!touching) {
                tx = tiltX; ty = tiltY
                if (abs(tiltX) < 0.08f && abs(tiltY) < 0.08f && t > idleT) {
                    idleT = t + 1 + Random.nextDouble() * 2.2
                    tx = ((Random.nextDouble() - 0.5) * 1.6).toFloat()
                    ty = ((Random.nextDouble() - 0.5) * 1.2).toFloat()
                    if (Random.nextDouble() < 0.3) glitch = 0.6f
                }
            }
            if (fxId == 9 && t > dartNext) {
                tx = (Random.nextFloat() - 0.5f) * 2f
                ty = (Random.nextFloat() - 0.5f) * 2f
                dartNext = t + 0.14
            }
            if (fxId == 10) glitch = max(glitch, 1f)

            val follow = if (fxId == 9) 0.5f else 0.14f
            gx += (tx - gx) * follow; gy += (ty - gy) * follow
            pupil += (tp - pupil) * 0.2f
            glitch *= 0.9f
            anger = max(0f, anger - 0.0035f)
            dim *= 0.91f
            if (dim < 0.01f) dim = 0f
            flash *= 0.88f
            if (flash < 0.02f) flash = 0f
            if (fb > 0f) { fb -= 0.14f; if (fb < 0f) fb = 0f }
            if (anger > 0.5f && Random.nextFloat() < 0.04f) glitch = 0.7f
            if (anger > 0.5f) {
                shakeX = (Random.nextFloat() - 0.5f) * anger * cw * 1.5f
                shakeY = (Random.nextFloat() - 0.5f) * anger * cw * 1.5f
            } else { shakeX = 0f; shakeY = 0f }

            if (t > nextBlink) { blink = 1f; nextBlink = t + 2 + Random.nextDouble() * 4 }
            var open = 1f
            if (blink > 0f) {
                blink -= 0.09f
                open = (abs(blink - 0.5f) * 2f).coerceIn(0.03f, 1f)
                if (blink < 0f) blink = 0f
            }
            if (fb > 0f) open = min(open, (abs(fb - 0.5f) * 2f).coerceIn(0.03f, 1f))

            val holder = surfaceHolder
            val c: Canvas = (try {
                if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
            } catch (e: Exception) { holder.lockCanvas() }) ?: return
            try {
                c.drawColor(Color.rgb(5, 2, 4))
                c.save()
                c.translate(shakeX, shakeY)
                render(c, t, open)
                c.restore()
                if (dim > 0f) c.drawColor(Color.argb((dim * 255f).toInt(), 0, 0, 0))
                if (flash > 0f) c.drawColor(Color.argb((flash * 255f).toInt(), 255, 255, 255))
                if (anger > 0.6f) {
                    val p = (0.5 + 0.5 * sin(t * 9)).toFloat()
                    c.drawColor(Color.argb(((anger - 0.6f) * 120f * p).toInt(), 140, 0, 0))
                }
            } finally { holder.unlockCanvasAndPost(c) }
        }

        private fun render(c: Canvas, t: Double, open: Float) {
            val an = anger.toDouble()
            val op = open.toDouble()
            val cx = W / 2.0; val cy = H / 2.0
            val sc = if (fxId == 8) 1.0 + 0.07 * sin(fxTime * 13) * (1 - fxProg) else 1.0
            val ea = eyeA * sc
            val eb = eyeB * sc
            val rad = ea * 1.15

            val yaw = gx * 0.6; val pit = gy * 0.35
            val g0 = sin(yaw) * cos(pit); val g1 = sin(pit); val g2 = cos(yaw) * cos(pit)
            val un = hypot(g2, g0)
            val ux = g2 / un; val uz = -g0 / un
            val vx = g1 * uz; val vy = g2 * ux - g0 * uz; val vz = -g1 * ux

            val irisAng = 0.78
            val swirl = if (fxId == 4) sin(PI * fxProg) else 0.0
            val slit = if (fxId == 3) smooth(0.0, 0.12, fxProg) * (1 - smooth(0.85, 1.0, fxProg)) else 0.0
            val bleed = if (fxId == 7) smooth(0.0, 0.5, fxProg) * (1 - smooth(0.8, 1.0, fxProg)) else 0.0
            val rip = if (fxId == 5) 1 - fxProg else 0.0
            val ringR = fxTime * eyeA * 1.5
            val throb = if (fxId == 8) 1 + 0.25 * sin(fxTime * 13) * (1 - fxProg)
                else if (fxId == 4) 1 + 0.25 * sin(fxTime * 10) * swirl else 1.0
            val pupScale = (0.55 + 0.45 * pupil) * (1 - 0.35 * an) * throb
            val pupAng = 0.30 * pupScale
            val sinPup = sin(pupAng)
            val sx = 1 - 0.72 * slit
            val sy = 1 + 0.9 * slit

            val irisPx = rad * sin(irisAng)
            val glx = cx + rad * g0 * 0.6 - irisPx * 0.3
            val gly = cy + rad * g1 * 0.6 - irisPx * 0.35

            val gRows = glitch > 0.15f
            val ts = floor(t * 20).toInt()

            for (r in 0 until rows) {
                var shift = 0f
                if (gRows && hi(r, ts) < 0.18 * glitch)
                    shift = ((hi(r, 7) - 0.5) * cw * 14 * glitch).toFloat()
                for (col in 0 until cols) {
                    val px = col * cw + cw / 2.0; val py = r * ch + ch / 2.0
                    val dx = px - cx; val dy = py - cy
                    val nxl = dx / ea
                    val s = max(0.0, 1 - nxl * nxl).pow(0.75)
                    val topY = -eb * s * (op - an * (0.5 - 0.3 * nxl))
                    val botY = eb * s * 0.8 * op * (1 - 0.15 * an)
                    val inEye = abs(nxl) < 1 && dy > topY && dy < botY
                    var lum: Double; var red: Double
                    if (inEye) {
                        val nxs = dx / rad; val nys = dy / rad
                        val q = nxs * nxs + nys * nys
                        val nz = sqrt(max(0.0, 1 - q))
                        val cosT = nxs * g0 + nys * g1 + nz * g2
                        val pu = nxs * ux + nz * uz
                        val pv = nxs * vx + nys * vy + nz * vz
                        val diff = 0.35 + 0.65 * max(0.0, -0.3 * nxs - 0.45 * nys + 0.84 * nz)
                        val edge = min(dy - topY, botY - dy)
                        val shade = (0.35 + 0.65 * smooth(0.0, eb * 0.5, dy - topY)) *
                            (0.6 + 0.4 * smooth(0.0, eb * 0.25, botY - dy))
                        val theta = atan2(hypot(pu, pv), cosT)
                        if (theta < irisAng && hypot(pu / sx, pv / sy) < sinPup) {
                            lum = 0.0; red = 0.0
                        } else if (theta < irisAng) {
                            val kk = ((theta - pupAng) / (irisAng - pupAng)).coerceIn(0.0, 1.0)
                            val phi = atan2(pv, pu) + swirl * (kk * 7 + t * 3)
                            val tu = pu * 14; val tv = pv * 14
                            val fib = 0.5 + 0.5 * sin(phi * 48 + vnoise(tu, tv) * 7)
                            val fine = vnoise(pu * 40 + 11, pv * 40)
                            lum = (0.25 + 0.55 * fib * (1 - 0.35 * kk) + 0.2 * fine) * diff
                            val patch = vnoise(tu * 0.5 + 5, tv * 0.5)
                            red = 0.2 + 0.7 * fib * patch + 0.25 * an
                            if (abs(kk - 0.3) < 0.05) { lum += 0.22; red *= 0.5 }
                            lum *= 1 - 0.9 * smooth(0.82, 1.0, kk)
                            if (kk < 0.07) { lum += 0.3; red = 1.0 }
                            if ((r and 1) == 1) lum *= 0.8
                            lum *= shade
                        } else {
                            lum = (0.8 + 0.2 * vnoise(nxs * 12, nys * 12)) * diff
                            val v = abs(vnoise(nxs * 10 + 3, nys * 10) - 0.5)
                            val v2 = abs(vnoise(nxs * 22 - 7, nys * 8 + 2) - 0.5)
                            val thr = 0.04 + 0.05 * an + 0.03 * nxl * nxl
                            red = if (v < thr || v2 < thr * 0.6) 0.95
                                else 0.05 + 0.3 * nxl * nxl + 0.25 * an +
                                    0.4 * (1 - smooth(irisAng, irisAng + 0.35, theta))
                            if (red > 0.8) lum *= 0.75
                            lum *= (1 - 0.25 * an) * shade
                        }
                        if (edge < ch * 1.1) { lum = 0.07; red = 0.0 }
                        else if (nxl < -0.8) { lum = 0.45 + 0.2 * vnoise(px * 0.1, py * 0.1); red = 0.9 }
                        val gdx = (px - glx) / (cw * 6.0)
                        val gdy = (py - gly) / (ch * 1.6)
                        if (gdx * gdx + gdy * gdy < 1 && theta < irisAng) {
                            if ((r and 1) == 0) { lum = 1.0; red = 0.0 } else lum = max(lum, 0.55)
                        }
                    } else {
                        val n = vnoise(px * 0.05, py * 0.05 + t * 0.1)
                        val h = hi(col, r)
                        val near = max(0.0, 1 - hypot(nxl * 0.9, dy / (eb * 1.7)))
                        lum = if (n > 0.48 && h < 0.5 + near * 0.5)
                            0.15 + n * 0.6 * max(near, 0.3) else 0.0
                        red = 0.55 + 0.45 * near
                        if (abs(nxl) > 0.97) lum *= 0.2
                        if (abs(nxl) < 0.98 && op > 0.12) {
                            val dUp = topY - dy
                            val dLow = dy - botY
                            if (dUp > 0 && abs(dUp - eb * 0.34 * s) < ch * 0.7) { lum = 0.62; red = 0.3 }
                            else if (dUp > 0 && dUp < eb * 0.26 * s && col % 2 == 0 && h < 0.55) { lum = 0.5; red = 0.2 }
                            else if (dLow > 0 && dLow < ch * 0.9) { lum = 0.42; red = 0.4 }
                        }
                        if (op <= 0.12 && abs(nxl) < 0.95 && abs(dy) < ch * 0.8) { lum = 0.7; red = 0.6 }
                        if (bleed > 0.0 && abs(nxl) < 0.9 && hi(col, 9) < 0.22) {
                            val y0 = eb * s * 0.8
                            val len = (0.6 + hi(col, 3)) * eb * 1.6 * bleed
                            if (dy > y0 && dy < y0 + len) {
                                lum = 0.5 + 0.35 * hi(col, r)
                                red = 1.0
                            }
                        }
                    }
                    if (rip > 0.0) {
                        val dd = hypot(px - rx, py - ry)
                        val q2 = (dd - ringR) / (cw * 3.0)
                        val ring = exp(-q2 * q2) * rip
                        if (ring > 0.05) {
                            lum += 0.65 * ring
                            red = red * (1 - ring) + 0.6 * ring
                        }
                    }
                    if (lum < 0.04) continue
                    lum = min(1.0, lum)
                    red = min(1.0, red)
                    val idx = min(ramp.length - 1, floor(lum * ramp.length).toInt())
                    if (idx == 0) continue
                    val base = 40 + 215 * lum
                    val k2 = 0.25 + 0.75 * lum
                    var rr = ((1 - red) * base + red * tr[tint] * k2).toInt()
                    var gg = ((1 - red) * base + red * tg[tint] * k2).toInt()
                    var bb = ((1 - red) * base + red * tb[tint] * k2).toInt()
                    if (lum > 0.3 && hi(col * 7 + 3, r * 5 + 1) > 0.94) {
                        rr = (40 * lum).toInt(); gg = (210 * lum).toInt(); bb = (215 * lum).toInt()
                    }
                    paint.color = Color.rgb(rr, gg, bb)
                    c.drawText(glyphs[idx], col * cw + shift, r * ch + ch * 0.8f, paint)
                    if (shift != 0f) {
                        paint.color = Color.argb(90, 0, 255, 255)
                        c.drawText(glyphs[idx], col * cw + shift + cw * 1.2f, r * ch + ch * 0.8f, paint)
                    }
                }
            }
        }
    }
}
