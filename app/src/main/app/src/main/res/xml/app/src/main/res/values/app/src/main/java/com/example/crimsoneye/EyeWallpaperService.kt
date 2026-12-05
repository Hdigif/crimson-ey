package com.example.crimsoneye

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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

        private var visible = false
        private var W = 0; private var H = 0
        private var cols = 70; private var rows = 0
        private var cw = 0f; private var ch = 0f

        private var tx = 0f; private var ty = 0f
        private var gx = 0f; private var gy = 0f
        private var tiltX = 0f; private var tiltY = 0f
        private var pupil = 1f; private var tp = 1f
        private var lastTouch = 0L
        private var glitch = 0f
        private var blink = 0f
        private var nextBlink = 2.0
        private var idleT = 0.0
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
            cols = if (w < 1400) 70 else 130
            cw = W.toFloat() / cols; ch = cw * 2f
            rows = ceil(H / ch).toInt()
            paint.textSize = ch * 0.95f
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

        override fun onTouchEvent(e: MotionEvent) {
            if (W == 0) return
            lastTouch = SystemClock.uptimeMillis()
            tx = (e.x / W - 0.5f) * 2f
            ty = (e.y / H - 0.5f) * 2f
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { tp = 0.45f; glitch = 1f }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tp = 1f
            }
        }

        override fun onSensorChanged(e: SensorEvent) {
            tiltX = (-e.values[0] / 5f).coerceIn(-1f, 1f)
            tiltY = ((e.values[1] - 5f) / 5f).coerceIn(-1f, 1f)
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}

        private fun hash(x: Double, y: Double): Double {
            val n = sin(x * 127.1 + y * 311.7) * 43758.5453
            return n - floor(n)
        }
        private fun vnoise(x: Double, y: Double): Double {
            val xi = floor(x); val yi = floor(y)
            val xf = x - xi; val yf = y - yi
            val u = xf * xf * (3 - 2 * xf); val v = yf * yf * (3 - 2 * yf)
            return hash(xi, yi) * (1 - u) * (1 - v) + hash(xi + 1, yi) * u * (1 - v) +
                hash(xi, yi + 1) * (1 - u) * v + hash(xi + 1, yi + 1) * u * v
        }

        private fun draw() {
            if (W == 0) return
            val t = (SystemClock.uptimeMillis() - t0) / 1000.0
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
            gx += (tx - gx) * 0.14f; gy += (ty - gy) * 0.14f
            pupil += (tp - pupil) * 0.12f
            glitch *= 0.9f
            if (t > nextBlink) { blink = 1f; nextBlink = t + 2 + Random.nextDouble() * 4 }
            var open = 1f
            if (blink > 0f) {
                blink -= 0.09f
                open = (abs(blink - 0.5f) * 2f).coerceIn(0.03f, 1f)
                if (blink < 0f) blink = 0f
            }

            val holder = surfaceHolder
            val c: Canvas = holder.lockCanvas() ?: return
            try {
                c.drawColor(Color.rgb(5, 2, 4))
                render(c, t, open)
            } finally { holder.unlockCanvasAndPost(c) }
        }

        private fun render(c: Canvas, t: Double, open: Float) {
            val cx = W / 2.0; val cy = H / 2.0
            val a = min(W * 0.5, H * 0.62)
            val b = a * 0.40
            val ir = b * 0.88
            val pr = ir * 0.38 * (0.6 + 0.4 * pupil)
            val ix = cx + gx * (a - ir) * 0.55
            val iy = cy + gy * b * 0.45
            val gRows = glitch > 0.15f
            val ts = floor(t * 20)

            for (r in 0 until rows) {
                var shift = 0f
                if (gRows && hash(r.toDouble(), ts) < 0.06 * glitch * 3)
                    shift = ((hash(r.toDouble(), 7.0) - 0.5) * cw * 14 * glitch).toFloat()
                for (col in 0 until cols) {
                    val px = col * cw + cw / 2.0; val py = r * ch + ch / 2.0
                    val dx = px - cx; val dy = py - cy
                    val nx = dx / a
                    var lum: Double; var red: Double
                    val lidH = b * open * max(0.0, 1 - nx * nx).pow(0.75)
                    val inEye = abs(nx) < 1 && dy > -lidH && dy < lidH * 0.85
                    if (inEye) {
                        val ex = px - ix; val ey = py - iy; val d = hypot(ex, ey)
                        val edge = min(dy + lidH, lidH * 0.85 - dy)
                        val shadow = min(1.0, edge / (b * 0.28))
                        if (d < pr) { lum = 0.0; red = 0.0 }
                        else if (d < ir) {
                            val ang = atan2(ey, ex)
                            val k = (d - pr) / (ir - pr)
                            val streak = 0.5 + 0.5 * sin(ang * 26 + vnoise(ang * 6, t * 0.4) * 5)
                            lum = 0.35 + 0.5 * streak * (1 - k * 0.3)
                            red = 0.35 + 0.65 * streak
                            if (d > ir - cw * 1.6) { lum = 0.05; red = 0.0 }
                            if (d > pr && d < pr + cw * 1.5) lum *= 0.4
                            if (hypot(ex + ir * 0.25, ey + ir * 0.3) < cw * 1.2) { lum = 1.0; red = 0.0 }
                        } else {
                            lum = 0.72 + 0.25 * vnoise(px * 0.05, py * 0.05)
                            val v = abs(vnoise(px * 0.03 + 3, py * 0.03) - 0.5)
                            red = if (v < 0.035) 0.9 else 0.08
                            if (v < 0.035) lum *= 0.7
                            lum *= 0.35 + 0.65 * shadow
                        }
                        if (edge < ch * 1.4) { lum = 0.08; red = 0.0 }
                    } else {
                        val n = vnoise(px * 0.04, py * 0.04 + t * 0.1)
                        val h = hash(col.toDouble(), r.toDouble())
                        val near = max(0.0, 1 - hypot(nx * 0.9, dy / (b * 1.6)))
                        lum = if (n > 0.55 && h < 0.5 + near * 0.5)
                            0.15 + n * 0.55 * max(near, 0.25) else 0.0
                        red = 0.5 + 0.5 * near
                        if (abs(nx) > 0.97) lum *= 0.2
                    }
                    if (lum < 0.04) continue
                    lum = min(1.0, lum)
                    val idx = min(ramp.length - 1, floor(lum * ramp.length).toInt())
                    if (idx == 0) continue
                    val base = 40 + 215 * lum
                    val rr = base.toInt()
                    val gg = ((1 - red) * base + red * 10).toInt()
                    val bb = ((1 - red) * base + red * 20).toInt()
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
