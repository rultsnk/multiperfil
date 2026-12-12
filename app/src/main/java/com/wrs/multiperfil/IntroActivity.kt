package com.wrs.multiperfil

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pantalla de introducción (2 segundos): fondo azul degradado a negro y un
 * rayo láser neón que rebota por toda la pantalla. Después abre la lista de
 * perfiles. El idioma de la interfaz (esta pantalla incluida) sigue al del
 * dispositivo; el idioma de cada perfil es independiente: se finge dentro
 * de las páginas web y en el header Accept-Language.
 */
class IntroActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.black)
        setContentView(LaserView(this))

        // A los 2 segundos: pasar a la lista de perfiles.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed) {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }, 2000)
    }

    // Durante la intro se ignora el botón atrás: dura solo 2 segundos.
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
    }

    /** Vista que dibuja el degradado de fondo y el rayo neón que rebota. */
    private class LaserView(context: Context) : View(context) {

        private val density = context.resources.displayMetrics.density

        // Posición, velocidad y dirección del rayo.
        private var cx = 0f
        private var cy = 0f
        private var vx = 0f
        private var vy = 0f
        private var angle = 0.7f
        private val beamLen = 220f * density
        private var initialized = false

        // Estela: últimas posiciones del rayo.
        private val trail = ArrayList<FloatArray>()

        // Capas del neón: halo ancho translúcido, brillo medio y núcleo blanco.
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A6DF5")
            strokeWidth = 20f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4F9FFF")
            strokeWidth = 9f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 3f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        }
        private val bgPaint = Paint()
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f * density
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
            setShadowLayer(26f, 0f, 0f, Color.parseColor("#4F6DF5"))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            // Fondo: azul degradado a negro, de arriba hacia abajo.
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                Color.parseColor("#1E2A78"),
                Color.BLACK,
                Shader.TileMode.CLAMP
            )
            if (!initialized) {
                initialized = true
                cx = w * 0.35f
                cy = h * 0.35f
                vx = 11f * density
                vy = 7f * density
                angle = 0.7f
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawRect(0f, 0f, w, h, bgPaint)

            // Mover el rayo y rebotar contra los 4 bordes.
            cx += vx
            cy += vy
            if (cx < 0f) { cx = 0f; vx = -vx; angle = (Math.PI - angle).toFloat() }
            if (cx > w) { cx = w; vx = -vx; angle = (Math.PI - angle).toFloat() }
            if (cy < 0f) { cy = 0f; vy = -vy; angle = -angle }
            if (cy > h) { cy = h; vy = -vy; angle = -angle }

            // Guardar la estela (últimas 14 posiciones).
            trail.add(floatArrayOf(cx, cy, angle))
            if (trail.size > 14) trail.removeAt(0)

            // Dibujar la estela con brillo creciente; el rayo actual al final.
            for ((i, p) in trail.withIndex()) {
                val f = (i + 1f) / trail.size
                haloPaint.alpha = (70 * f).toInt()
                glowPaint.alpha = (230 * f).toInt()
                corePaint.alpha = (255 * f).toInt()
                drawBeam(canvas, p[0], p[1], p[2])
            }

            // Cabeza brillante del láser.
            canvas.drawCircle(cx, cy, 5f * density, headPaint)

            // Nombre de la app con neón, al centro.
            canvas.drawText("MultiPerfil", w * 0.5f, h * 0.5f, textPaint)

            postInvalidateOnAnimation()
        }

        private fun drawBeam(canvas: Canvas, x: Float, y: Float, a: Float) {
            val x2 = x + beamLen * cos(a)
            val y2 = y + beamLen * sin(a)
            canvas.drawLine(x, y, x2, y2, haloPaint)
            canvas.drawLine(x, y, x2, y2, glowPaint)
            canvas.drawLine(x, y, x2, y2, corePaint)
        }
    }
}
