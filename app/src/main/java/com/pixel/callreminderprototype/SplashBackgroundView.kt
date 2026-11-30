package com.pixel.callreminderprototype

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View

/**
 * Native first-frame background matching the supplied Remindo launch artwork.
 * It stays above the WebView until the bundled app page has finished loading.
 */
class SplashBackgroundView(context: Context) : View(context) {
    private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bottomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val split = height * 0.5f

        topPaint.shader = LinearGradient(
            0f, 0f, width.toFloat(), split,
            intArrayOf(
                android.graphics.Color.rgb(255, 225, 187),
                android.graphics.Color.rgb(255, 216, 169),
                android.graphics.Color.rgb(250, 211, 164)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), split, topPaint)

        bottomPaint.shader = LinearGradient(
            0f, split, width.toFloat(), height.toFloat(),
            intArrayOf(
                android.graphics.Color.rgb(57, 30, 16),
                android.graphics.Color.rgb(59, 29, 14),
                android.graphics.Color.rgb(53, 27, 13)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, split, width.toFloat(), height.toFloat(), bottomPaint)

        val radius = width * 0.15f
        val centerX = width * 0.85f
        val centerY = height * 0.92f
        circlePaint.shader = RadialGradient(
            centerX, centerY, radius,
            intArrayOf(
                android.graphics.Color.rgb(54, 32, 21),
                android.graphics.Color.rgb(54, 32, 21),
                android.graphics.Color.rgb(57, 30, 16)
            ),
            floatArrayOf(0f, 0.82f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(centerX, centerY, radius, circlePaint)
    }
}
