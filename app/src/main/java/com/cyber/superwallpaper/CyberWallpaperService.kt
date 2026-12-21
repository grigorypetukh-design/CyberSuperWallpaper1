package com.cyber.superwallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import kotlin.math.max
import kotlin.math.pow

class CyberWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = CyberEngine()

    private inner class CyberEngine : Engine(), SensorEventListener {

        private val handler = Handler(Looper.getMainLooper())
        private var sensorManager: SensorManager? = null
        private var bitmap: Bitmap? = null

        // Параллакс
        private var targetOffsetX = 0f
        private var targetOffsetY = 0f
        private var currentOffsetX = 0f
        private var currentOffsetY = 0f
        private var scrollOffsetX = 0.5f

        // Масштаб (верхний вид на lockscreen -> приближение на home)
        private val lockZoom = 1.02f
        private val homeZoom = 1.85f
        private var startZoom = lockZoom
        private var targetZoom = lockZoom
        private var currentZoom = lockZoom

        // Тайминг пролёта при разблокировке
        private var animStartTime = 0L
        private val animDurationMs = 1250L
        private var isAnimatingZoom = false
        private var isVisible = false
        private var isReceiverRegistered = false

        // Лёгкая атмосферная виньетка во время пролёта
        private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tintPaint = Paint()

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        // Возвращаемся на верхнюю орбиту к следующему пробуждению
                        isAnimatingZoom = false
                        startZoom = lockZoom
                        targetZoom = lockZoom
                        currentZoom = lockZoom
                        drawFrame()
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        // Запускаем плавный пролёт вниз после разблокировки
                        startZoom = currentZoom
                        targetZoom = homeZoom
                        animStartTime = System.currentTimeMillis()
                        isAnimatingZoom = true
                    }
                }
            }
        }

        private val drawRunnable = object : Runnable {
            override fun run() {
                if (!isVisible) return
                drawFrame()
                handler.postDelayed(this, 16L)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            bitmap = BitmapFactory.decodeResource(resources, R.drawable.cyber_city)
            sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager
            registerScreenReceiver()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            isVisible = visible
            handler.removeCallbacks(drawRunnable)
            if (visible) {
                val gyro = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
                    ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                gyro?.let {
                    sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
                }
                handler.post(drawRunnable)
            } else {
                sensorManager?.unregisterListener(this)
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            scrollOffsetX = xOffset
            if (isVisible && !isAnimatingZoom) {
                drawFrame()
            }
        }

        override fun onSensorChanged(event: SensorEvent?) {
            event ?: return
            when (event.sensor.type) {
                Sensor.TYPE_GYROSCOPE -> {
                    targetOffsetX = (targetOffsetX - event.values[1] * 18f).coerceIn(-90f, 90f)
                    targetOffsetY = (targetOffsetY - event.values[0] * 18f).coerceIn(-90f, 90f)
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    targetOffsetX = (-event.values[0] * 11f).coerceIn(-90f, 90f)
                    targetOffsetY = (event.values[1] * 7f).coerceIn(-90f, 90f)
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onDestroy() {
            super.onDestroy()
            isVisible = false
            handler.removeCallbacks(drawRunnable)
            sensorManager?.unregisterListener(this)
            unregisterScreenReceiver()
            bitmap?.recycle()
            bitmap = null
        }

        private fun registerScreenReceiver() {
            if (isReceiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
            isReceiverRegistered = true
        }

        private fun unregisterScreenReceiver() {
            if (!isReceiverRegistered) return
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: IllegalArgumentException) {
            }
            isReceiverRegistered = false
        }

        private fun easeInOutCubic(t: Float): Float {
            return if (t < 0.5f) {
                4f * t * t * t
            } else {
                1f - (-2f * t + 2f).pow(3) / 2f
            }
        }

        private fun updateZoom() {
            if (!isAnimatingZoom) {
                currentZoom += (targetZoom - currentZoom) * 0.08f
                return
            }
            val elapsed = System.currentTimeMillis() - animStartTime
            val rawT = (elapsed.toFloat() / animDurationMs.toFloat()).coerceIn(0f, 1f)
            val eased = easeInOutCubic(rawT)
            currentZoom = startZoom + (targetZoom - startZoom) * eased
            if (rawT >= 1f) {
                isAnimatingZoom = false
            }
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            val bmp = bitmap ?: return
            val canvas: Canvas = holder.lockCanvas() ?: return
            try {
                updateZoom()

                currentOffsetX += (targetOffsetX - currentOffsetX) * 0.12f
                currentOffsetY += (targetOffsetY - currentOffsetY) * 0.12f

                val viewW = canvas.width.toFloat()
                val viewH = canvas.height.toFloat()
                val baseScale = max(viewW / bmp.width.toFloat(), viewH / bmp.height.toFloat())
                val scale = baseScale * currentZoom

                val scaledW = bmp.width * scale
                val scaledH = bmp.height * scale

                // При приближении усиливаем горизонтальный сдвиг от свайпов экранов
                val zoomProgress = ((currentZoom - lockZoom) / (homeZoom - lockZoom)).coerceIn(0f, 1f)
                val scrollFactor = 0.25f + 0.35f * zoomProgress
                val scrollShift = (scrollOffsetX - 0.5f) * (scaledW - viewW) * scrollFactor

                // Небольшой «нырок» фокуса чуть ниже центра при приближении
                val diveShiftY = -zoomProgress * (viewH * 0.08f)

                val dx = (viewW - scaledW) * 0.5f - scrollShift + currentOffsetX
                val dy = (viewH - scaledH) * 0.5f + diveShiftY + currentOffsetY

                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(dx, dy)
                }
                canvas.drawBitmap(bmp, matrix, null)

                // Лёгкая кинематографичная виньетка во время пролёта
                val vignetteAlpha = (if (isAnimatingZoom) 95 else 45)
                val radius = max(viewW, viewH) * 0.72f
                vignettePaint.shader = RadialGradient(
                    viewW * 0.5f,
                    viewH * 0.5f,
                    radius * 0.2f,
                    radius,
                    Color.TRANSPARENT,
                    Color.argb(vignetteAlpha, 5, 10, 22),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, viewW, viewH, vignettePaint)

                // Тонкий контраст на верхнем плане
                tintPaint.color = Color.argb(24, 0, 0, 0)
                canvas.drawRect(0f, 0f, viewW, viewH, tintPaint)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
