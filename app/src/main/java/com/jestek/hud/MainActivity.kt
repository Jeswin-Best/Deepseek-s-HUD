package com.jestek.hud

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ============================================================
//  Analog speedometer with spring-physics needle animation
// ============================================================
class SpeedometerView(context: Context) : View(context) {

    private val cyan = Color.rgb(0, 255, 208)
    private val white = Color.WHITE

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcRect = RectF()
    private val mono: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private val startAngle = 135f
    private val sweepAngle = 270f

    var maxSpeed = 220f
        set(v) { field = v; invalidate() }

    private var target = 0f
    private var current = 0f
    private var velocity = 0f
    private var animating = false

    fun setSpeed(kmh: Float) {
        val v = kmh.coerceIn(0f, maxSpeed)
        if (abs(v - target) > 0.3f) {
            target = v
            animating = true
            postInvalidateOnAnimation()
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = alpha.toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    override fun onDraw(canvas: Canvas) {
        if (animating) {
            velocity += (target - current) * 0.22f
            velocity *= 0.70f
            current += velocity
            if (abs(target - current) < 0.05f && abs(velocity) < 0.05f) {
                current = target
                velocity = 0f
                animating = false
            }
        }

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.40f
        val cy = h * 0.56f
        val r = min(h * 0.40f, w * 0.28f)
        arcRect.set(cx - r, cy - r, cx + r, cy + r)

        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = r * 0.045f
        p.color = withAlpha(white, 26f)
        canvas.drawArc(arcRect, startAngle, sweepAngle, false, p)

        val frac = (current / maxSpeed).coerceIn(0f, 1f)
        val sweep = sweepAngle * frac
        if (sweep > 0.5f) {
            p.strokeWidth = r * 0.13f
            p.color = withAlpha(cyan, 34f)
            canvas.drawArc(arcRect, startAngle, sweep, false, p)
            p.strokeWidth = r * 0.085f
            p.color = withAlpha(cyan, 80f)
            canvas.drawArc(arcRect, startAngle, sweep, false, p)
            p.strokeWidth = r * 0.045f
            p.color = cyan
            canvas.drawArc(arcRect, startAngle, sweep, false, p)
        }

        p.typeface = mono
        for (i in 0..maxSpeed.toInt() step 5) {
            val f = i / maxSpeed
            val a = startAngle + f * sweepAngle
            val rad = Math.toRadians(a.toDouble())
            val major = i % 20 == 0
            val inner = r * if (major) 0.74f else 0.83f
            val outer = r * 0.92f
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()

            p.style = Paint.Style.STROKE
            p.strokeWidth = r * if (major) 0.012f else 0.006f
            p.color = if (major) withAlpha(cyan, 220f) else withAlpha(white, 90f)
            canvas.drawLine(cx + c * inner, cy + s * inner, cx + c * outer, cy + s * outer, p)

            if (major && i % 40 == 0) {
                p.style = Paint.Style.FILL
                p.textAlign = Paint.Align.CENTER
                p.textSize = r * 0.115f
                p.color = withAlpha(white, 200f)
                val lr = r * 0.60f
                val tx = cx + c * lr
                val ty = cy + s * lr - (p.ascent() + p.descent()) / 2f
                canvas.drawText(i.toString(), tx, ty, p)
            }
        }

        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.004f
        p.color = withAlpha(cyan, 40f)
        canvas.drawCircle(cx, cy, r * 0.50f, p)

        val needleAngle = startAngle + frac * sweepAngle
        canvas.save()
        canvas.rotate(needleAngle, cx, cy)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = r * 0.10f
        p.color = withAlpha(cyan, 45f)
        canvas.drawLine(cx, cy, cx + r * 0.86f, cy, p)
        p.strokeWidth = r * 0.035f
        p.color = cyan
        canvas.drawLine(cx, cy, cx + r * 0.84f, cy, p)
        canvas.restore()

        p.style = Paint.Style.FILL
        p.color = withAlpha(cyan, 60f)
        canvas.drawCircle(cx, cy, r * 0.10f, p)
        p.color = cyan
        canvas.drawCircle(cx, cy, r * 0.055f, p)

        p.textAlign = Paint.Align.CENTER
        p.typeface = mono
        p.textSize = r * 0.34f
        p.color = cyan
        val shown = current.coerceAtLeast(0f)
        canvas.drawText(String.format(Locale.US, "%.0f", shown), cx, cy + r * 0.62f, p)
        p.textSize = r * 0.11f
        p.color = withAlpha(white, 170f)
        canvas.drawText("km/h", cx, cy + r * 0.80f, p)

        if (animating) postInvalidateOnAnimation()
    }
}

// ============================================================
//  Chrome: logo badge, top bar, 4 right-side data boxes
// ============================================================
class HudChromeView(context: Context) : View(context) {

    var revealed = false
    var revealedAt = 0L
    var timeText = "--:--"
    var batteryPct = 0
    var charging = false
    var gpsBars = 0
    var gpsText = "GPS"
    var distText = "0.00"
    var topText = "0"
    var avgText = "0"
    var etaText = "--:--"
    var demoMode = false

    private val cyan = Color.rgb(0, 255, 208)
    private val green = Color.rgb(0, 255, 102)
    private val amber = Color.rgb(255, 214, 0)
    private val white = Color.WHITE

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val condensed: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val mono: Typeface = Typeface.create("monospace", Typeface.BOLD)

    private val t0 = SystemClock.uptimeMillis()
    private var lastFrame = 0L

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = alpha.toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (!revealed) {
            drawLogo(canvas, w, h, 0.35f)
            return
        }

        drawLogo(canvas, w, h, 1f)
        drawTopBar(canvas, w, h)
        drawBoxes(canvas, w, h)
        drawHints(canvas, w, h)

        val now = SystemClock.uptimeMillis()
        if (now - lastFrame > 28L) {
            lastFrame = now
            postInvalidateOnAnimation()
        }
    }

    private fun drawLogo(c: Canvas, w: Float, h: Float, alpha: Float) {
        val cx = w * 0.5f
        val cy = h * 0.075f
        val pulse = 0.5f + 0.5f * sin((SystemClock.uptimeMillis() - t0) / 380f)

        p.typeface = condensed
        p.textSize = h * 0.050f
        p.textAlign = Paint.Align.CENTER
        val textW = p.measureText("JesTek")
        val padH = p.textSize * 0.62f
        val padV = p.textSize * 0.46f
        rect.set(
            cx - textW / 2f - padH, cy - p.textSize / 2f - padV,
            cx + textW / 2f + padH, cy + p.textSize / 2f + padV
        )

        p.style = Paint.Style.FILL
        p.color = withAlpha(cyan, (22f + 30f * pulse) * alpha)
        c.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, p)

        p.style = Paint.Style.STROKE
        p.strokeWidth = h * 0.0035f
        p.color = withAlpha(cyan, (140f + 115f * pulse) * alpha)
        c.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, p)

        p.style = Paint.Style.FILL
        p.color = withAlpha(white, 255f * alpha)
        c.drawText("JesTek", cx, cy - (p.ascent() + p.descent()) / 2f, p)
    }

    private fun drawTopBar(c: Canvas, w: Float, h: Float) {
        p.typeface = mono
        p.textSize = h * 0.062f
        p.textAlign = Paint.Align.LEFT
        p.color = white
        val timeBaseline = h * 0.095f
        c.drawText(timeText, w * 0.022f, timeBaseline, p)
        val timeW = p.measureText(timeText)

        p.textSize = h * 0.038f
        p.color = if (charging) green else withAlpha(white, 200f)
        c.drawText("$batteryPct%", w * 0.022f + timeW + h * 0.03f, timeBaseline - h * 0.005f, p)

        val right = w * 0.972f
        val baseY = h * 0.092f
        val bw = w * 0.0065f
        val gap = w * 0.0045f
        p.style = Paint.Style.FILL
        for (i in 0 until 4) {
            val x = right - (3 - i) * (bw + gap) - bw
            val bh = h * (0.018f + 0.011f * i)
            p.color = if (i < gpsBars) cyan else withAlpha(white, 45f)
            c.drawRect(x, baseY - bh, x + bw, baseY, p)
        }

        p.textAlign = Paint.Align.RIGHT
        p.typeface = condensed
        p.textSize = h * 0.022f
        p.color = withAlpha(white, 150f)
        c.drawText(gpsText, right, baseY + h * 0.032f, p)
    }

    private fun drawBoxes(c: Canvas, w: Float, h: Float) {
        val boxW = w * 0.245f
        val left = w * 0.972f - boxW
        val top = h * 0.145f
        val bottom = h * 0.955f
        val gap = h * 0.022f
        val boxH = (bottom - top - gap * 3f) / 4f

        val labels = arrayOf("DISTANCE", "TOP SPEED", "AVG SPEED", "ETA")
        val values = arrayOf(distText, topText, avgText, etaText)
        val units = arrayOf("km", "km/h", "km/h", "")
        val accents = arrayOf(cyan, amber, green, cyan)

        for (i in 0 until 4) {
            val t = top + i * (boxH + gap)
            rect.set(left, t, left + boxW, t + boxH)

            p.style = Paint.Style.FILL
            p.color = withAlpha(white, 12f)
            c.drawRoundRect(rect, h * 0.012f, h * 0.012f, p)

            p.style = Paint.Style.STROKE
            p.strokeWidth = h * 0.0022f
            p.color = withAlpha(accents[i], 120f)
            c.drawRoundRect(rect, h * 0.012f, h * 0.012f, p)

            p.style = Paint.Style.FILL
            p.typeface = condensed
            p.textAlign = Paint.Align.LEFT
            p.textSize = h * 0.021f
            p.color = withAlpha(white, 150f)
            c.drawText(labels[i], left + boxW * 0.07f, t + boxH * 0.30f, p)

            p.typeface = mono
            p.textAlign = Paint.Align.CENTER
            p.textSize = h * 0.062f
            p.color = accents[i]
            c.drawText(values[i], left + boxW * 0.5f, t + boxH * 0.74f, p)

            if (units[i].isNotEmpty()) {
                p.typeface = condensed
                p.textSize = h * 0.020f
                p.color = withAlpha(white, 140f)
                c.drawText(units[i], left + boxW * 0.5f, t + boxH * 0.93f, p)
            }
        }
    }

    private fun drawHints(c: Canvas, w: Float, h: Float) {
        val since = SystemClock.uptimeMillis() - revealedAt
        if (since in 0..8000L) {
            val a = (1f - since / 8000f).coerceIn(0f, 1f)
            p.typeface = condensed
            p.textAlign = Paint.Align.LEFT
            p.textSize = h * 0.024f
            p.color = withAlpha(white, 140f * a)
            c.drawText("double-tap logo: mirror   -   hold logo: demo", w * 0.022f, h * 0.965f, p)
        }
        if (demoMode) {
            val pulse = 0.5f + 0.5f * sin((SystemClock.uptimeMillis() - t0) / 380f)
            p.typeface = mono
            p.textAlign = Paint.Align.LEFT
            p.textSize = h * 0.026f
            p.color = withAlpha(amber, 180f + 75f * pulse)
            c.drawText("DEMO", w * 0.022f, h * 0.93f, p)
        }
    }
}

// ============================================================
//  MainActivity
// ============================================================
class MainActivity : Activity() {

    private val destLat: Double? = null
    private val destLng: Double? = null

    private lateinit var root: FrameLayout
    private lateinit var gauge: SpeedometerView
    private lateinit var chrome: HudChromeView

    private val handler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private var revealed = false
    private var mirrored = true
    private var demo = false

    private var speedKmh = 0f
    private var topSpeed = 0f
    private var distanceM = 0f
    private var startTimeMs = 0L
    private var lastLoc: Location? = null
    private var satsUsed = 0
    private var gpsAcc = 0f
    private var hasFix = false
    private var demoPhase = 0f

    private var tapCount = 0
    private var lastTapMs = 0L
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var tracking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lp = window.attributes
        lp.screenBrightness = 1.0f
        window.attributes = lp

        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        gauge = SpeedometerView(this).apply { visibility = View.INVISIBLE }
        chrome = HudChromeView(this)

        val match = FrameLayout.LayoutParams.MATCH_PARENT
        root.addView(gauge, FrameLayout.LayoutParams(match, match))
        root.addView(chrome, FrameLayout.LayoutParams(match, match))

        chrome.setOnTouchListener { v, ev ->
            val inLogo = ev.y < v.height * 0.15f &&
                abs(ev.x - v.width * 0.5f) < v.width * 0.14f

            if (ev.action == MotionEvent.ACTION_DOWN) {
                if (inLogo) {
                    tracking = true
                    downTime = SystemClock.uptimeMillis()
                    downX = ev.x
                    downY = ev.y
                    return@setOnTouchListener true
                }
                return@setOnTouchListener false
            }

            if (!tracking) return@setOnTouchListener false

            if (ev.action == MotionEvent.ACTION_UP) {
                tracking = false
                val dt = SystemClock.uptimeMillis() - downTime
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                val moved = dx > 60f || dy > 60f
                if (!moved && dt < 300L) handleTap()
                else if (!moved && dt > 600L && revealed) toggleDemo()
                return@setOnTouchListener true
            }

            if (ev.action == MotionEvent.ACTION_CANCEL) {
                tracking = false
                return@setOnTouchListener true
            }

            true
        }

        setContentView(root)
        applyMirror()
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun handleTap() {
        val now = SystemClock.uptimeMillis()
        if (!revealed) {
            if (now - lastTapMs > 4000L) tapCount = 0
            lastTapMs = now
            tapCount++
            if (tapCount >= 5) {
                tapCount = 0
                lastTapMs = 0
                reveal()
            }
        } else {
            if (now - lastTapMs in 50L..400L) {
                toggleMirror()
                lastTapMs = 0
            } else {
                lastTapMs = now
            }
        }
    }

    private fun reveal() {
        if (revealed) return
        revealed = true
        chrome.revealed = true
        chrome.revealedAt = SystemClock.uptimeMillis()
        gauge.visibility = View.VISIBLE
        startTimeMs = SystemClock.uptimeMillis()
        distanceM = 0f
        topSpeed = 0f
        hasFix = false
        chrome.invalidate()
        requestLocationPermission()
    }

    private fun toggleMirror() {
        mirrored = !mirrored
        applyMirror()
        Toast.makeText(this, if (mirrored) "Mirror ON" else "Mirror OFF", Toast.LENGTH_SHORT).show()
    }

    private fun toggleDemo() {
        demo = !demo
        chrome.demoMode = demo
        demoPhase = 0f
        distanceM = 0f
        topSpeed = 0f
        startTimeMs = SystemClock.uptimeMillis()
        lastLoc = null
        Toast.makeText(this, if (demo) "DEMO ON" else "DEMO OFF", Toast.LENGTH_SHORT).show()
    }

    private fun applyMirror() {
        root.scaleX = if (mirrored) -1f else 1f
    }

    private fun requestLocationPermission() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startLocation()
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                42
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 42 && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startLocation()
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            onNewLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) used++
            }
            satsUsed = used
        }
    }

    private fun startLocation() {
        val lm = getSystemService(LocationManager::class.java) ?: return
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (lm.allProviders.contains(provider)) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        lm.requestLocationUpdates(
                            provider, 200L, 0f, mainExecutor, locationListener
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        lm.requestLocationUpdates(provider, 200L, 0f, locationListener)
                    }
                } catch (_: Exception) {
                }
            }
        }
        try {
            lm.registerGnssStatusCallback(gnssCallback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
        }
    }

    private fun onNewLocation(loc: Location) {
        if (!revealed || demo) return
        hasFix = true
        gpsAcc = loc.accuracy

        if (loc.hasSpeed()) {
            speedKmh = loc.speed * 3.6f
        }

        val prev = lastLoc
        if (prev != null) {
            val d = distanceBetween(prev, loc)
            if (d in 0.5f..200f && loc.accuracy < 40f) distanceM += d
        }
        lastLoc = loc
        if (speedKmh > topSpeed) topSpeed = speedKmh
    }

    private fun distanceBetween(a: Location, b: Location): Float {
        val res = FloatArray(1)
        Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, res)
        return res[0]
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (revealed) {
                if (demo) advanceDemo()
                updateTelemetry()
            }
            handler.postDelayed(this, 100L)
        }
    }

    private fun advanceDemo() {
        demoPhase += 0.010f
        speedKmh = 118f * (0.5f - 0.5f * cos(demoPhase)) +
            (Math.random().toFloat() - 0.5f) * 3f
        distanceM += speedKmh / 3.6f * 0.1f
        if (speedKmh > topSpeed) topSpeed = speedKmh
        hasFix = true
        gpsAcc = 3f
        satsUsed = 12
    }

    private fun updateTelemetry() {
        val bm = getSystemService(BatteryManager::class.java)
        val rawBatt = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
        chrome.batteryPct = rawBatt.coerceIn(0, 100)
        chrome.charging = bm?.isCharging ?: false
        chrome.timeText = timeFmt.format(Date())

        chrome.gpsBars = when {
            demo -> 4
            !hasFix -> 0
            satsUsed >= 10 -> 4
            satsUsed >= 7 -> 3
            satsUsed >= 4 -> 2
            else -> 1
        }
        chrome.gpsText = when {
            demo -> "GPS DEMO"
            hasFix -> "GPS +/-${gpsAcc.toInt()}m"
            else -> "GPS SEARCHING"
        }

        chrome.distText = String.format(Locale.US, "%.2f", distanceM / 1000f)
        chrome.topText = String.format(Locale.US, "%.0f", topSpeed)

        val elapsedH = max(1f / 3600f, (SystemClock.uptimeMillis() - startTimeMs) / 3600000f)
        val avg = (distanceM / 1000f) / elapsedH
        chrome.avgText = String.format(Locale.US, "%.0f", avg.coerceAtMost(999f))
        chrome.etaText = computeEta()
        chrome.demoMode = demo

        gauge.setSpeed(speedKmh)
    }

    private fun computeEta(): String {
        if (!hasFix && !demo) return "--:--"

        val remKm: Float = if (demo) {
            max(0f, 8f - distanceM / 1000f)
        } else {
            val dLat = destLat ?: return "--:--"
            val dLng = destLng ?: return "--:--"
            val here = lastLoc ?: return "--:--"
            val dest = Location("").apply {
                latitude = dLat
                longitude = dLng
            }
            distanceBetween(here, dest) / 1000f
        }

        if (remKm <= 0.05f) return "ARRIVED"

        val speed = max(speedKmh, 5f)
        val totalSec = ((remKm / speed) * 3600f).toInt()
        val m = totalSec / 60
        val s = totalSec % 60
        return if (m >= 60) String.format(Locale.US, "%d:%02d", m / 60, m % 60)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}
