package com.wrs.multiperfil

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.widget.LinearLayout

/**
 * Contenedor del cartel recordatorio del botón "+".
 * El fondo se dibuja a mano con Canvas: degradado colorido, borde arcoíris
 * y burbujas decorativas. Los textos y botones van encima como hijos.
 */
class ColorfulCardLayout(context: Context) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * density
    }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        setWillNotDraw(false)
        orientation = VERTICAL
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fill.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(
                Color.parseColor("#6D28D9"),
                Color.parseColor("#DB2777"),
                Color.parseColor("#F97316")
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        border.shader = SweepGradient(
            w / 2f, h / 2f,
            intArrayOf(
                Color.parseColor("#22D3EE"), Color.parseColor("#A3E635"),
                Color.parseColor("#FACC15"), Color.parseColor("#F472B6"),
                Color.parseColor("#818CF8"), Color.parseColor("#22D3EE")
            ),
            null
        )
    }

    override fun onDraw(canvas: Canvas) {
        val r = 26 * density
        val inset = border.strokeWidth / 2
        rect.set(inset, inset, width - inset, height - inset)
        canvas.drawRoundRect(rect, r, r, fill)

        // Burbujas decorativas semitransparentes
        canvas.save()
        val clip = android.graphics.Path().apply { addRoundRect(rect, r, r, android.graphics.Path.Direction.CW) }
        canvas.clipPath(clip)
        dots.color = Color.argb(45, 255, 255, 255)
        canvas.drawCircle(width * 0.9f, height * 0.08f, 60 * density, dots)
        dots.color = Color.argb(35, 255, 235, 59)
        canvas.drawCircle(width * 0.05f, height * 0.95f, 70 * density, dots)
        dots.color = Color.argb(40, 34, 211, 238)
        canvas.drawCircle(width * 0.15f, height * 0.12f, 18 * density, dots)
        dots.color = Color.argb(50, 255, 255, 255)
        canvas.drawCircle(width * 0.8f, height * 0.75f, 10 * density, dots)
        canvas.drawCircle(width * 0.65f, height * 0.9f, 6 * density, dots)
        canvas.restore()

        canvas.drawRoundRect(rect, r, r, border)
        super.onDraw(canvas)
    }
}
