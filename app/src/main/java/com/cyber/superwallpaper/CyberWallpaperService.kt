package com.cyber.superwallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import kotlin.math.max

class CyberWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = CyberEngine()

    private inner class CyberEngine : Engine(), SensorEventListener {

        private val handler = Handler(Looper.getMainLooper())
        private var sensorManager: SensorManager? = null
        private var bitmap: Bitmap? = null

        private var targetOffsetX = 0f
        private var targetOffsetY = 0f
        private var currentOffsetX = 0f
        private var currentOffsetY = 0f

        private var scrollOffsetX = 0.5f
        private var zoomFactor = 1.08f
        private var isVisible = false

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
            drawFrame()
        }

        override fun onSensorChanged(event: SensorEvent?) {
            event ?: return
            when (event.sensor.type) {
                Sensor.TYPE_GYROSCOPE -> {
                    targetOffsetX = (targetOffsetX - event.values[1] * 18f).coerceIn(-60f, 60f)
                    targetOffsetY = (targetOffsetY - event.values[0] * 18f).coerceIn(-60f, 60f)
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    targetOffsetX = (-event.values[0] * 9f).coerceIn(-60f, 60f)
                    targetOffsetY = (event.values[1] * 5f).coerceIn(-60f, 60f)
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onDestroy() {
            super.onDestroy()
            isVisible = false
            handler.removeCallbacks(drawRunnable)
            sensorManager?.unregisterListener(this)
            bitmap?.recycle()
            bitmap = null
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            val bmp = bitmap ?: return
            val canvas: Canvas = holder.lockCanvas() ?: return
            try {
                currentOffsetX += (targetOffsetX - currentOffsetX) * 0.12f
                currentOffsetY += (targetOffsetY - currentOffsetY) * 0.12f

                val viewW = canvas.width.toFloat()
                val viewH = canvas.height.toFloat()
                val baseScale = max(viewW / bmp.width.toFloat(), viewH / bmp.height.toFloat())
                val scale = baseScale * zoomFactor

                val scaledW = bmp.width * scale
                val scaledH = bmp.height * scale

                val scrollShift = (scrollOffsetX - 0.5f) * (scaledW - viewW) * 0.35f
                val dx = (viewW - scaledW) * 0.5f - scrollShift + currentOffsetX
                val dy = (viewH - scaledH) * 0.5f + currentOffsetY

                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(dx, dy)
                }
                canvas.drawBitmap(bmp, matrix, null)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
