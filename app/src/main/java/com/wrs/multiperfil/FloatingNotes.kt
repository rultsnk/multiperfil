package com.wrs.multiperfil

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Almacén del block de notas GENERAL.
 * Se guarda en un archivo dentro de filesDir (no en SharedPreferences) porque
 * cada perfil corre en su propio proceso: así todos leen y escriben la misma
 * nota, y sigue guardada aunque se cierre la app.
 */
object NotesStore {
    private const val FILE_NOTES = "notas_generales.txt"
    private const val FILE_POS = "notas_posicion.txt"
    private const val FILE_SCROLL = "notas_scroll.txt"

    fun read(ctx: Context): String = try {
        File(ctx.filesDir, FILE_NOTES).takeIf { it.exists() }?.readText() ?: ""
    } catch (e: Exception) { "" }

    fun write(ctx: Context, text: String) {
        try {
            val tmp = File(ctx.filesDir, "$FILE_NOTES.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(ctx.filesDir, FILE_NOTES))
        } catch (e: Exception) {
        }
    }

    /** Posición del botón como fracción (0..1) del ancho/alto disponible. */
    fun readPos(ctx: Context): Pair<Float, Float> = try {
        val p = File(ctx.filesDir, FILE_POS).readText().trim().split(",")
        p[0].toFloat().coerceIn(0f, 1f) to p[1].toFloat().coerceIn(0f, 1f)
    } catch (e: Exception) { 0f to 0.35f }

    fun writePos(ctx: Context, fx: Float, fy: Float) {
        try { File(ctx.filesDir, FILE_POS).writeText("$fx,$fy") } catch (e: Exception) {}
    }

    /**
     * Posición de LECTURA de la nota como fracción (0..1) del texto: se guarda
     * al minimizar (y mientras se lee) y se restaura al volver a abrir, así
     * el block vuelve SIEMPRE a donde habías quedado leyendo.
     */
    fun readScroll(ctx: Context): Float = try {
        File(ctx.filesDir, FILE_SCROLL).readText().trim().toFloat().coerceIn(0f, 1f)
    } catch (e: Exception) { 0f }

    fun writeScroll(ctx: Context, frac: Float) {
        try {
            File(ctx.filesDir, FILE_SCROLL).writeText(frac.toString())
        } catch (e: Exception) {
        }
    }
}

/** EditText que expone cuánto se puede desplazar el texto en total. */
private class NotesEditor(ctx: Context) : EditText(ctx) {
    fun maxScroll(): Int =
        (computeVerticalScrollRange() - computeVerticalScrollExtent()).coerceAtLeast(0)
}

/**
 * Block de notas flotante "🗒️": botón pequeño a la izquierda que se puede
 * arrastrar a cualquier lugar SIN salirse de los bordes de la pantalla.
 * Al tocarlo se expande un cuadro con borde azul, fondo oscuro y texto blanco
 * (escribir, editar, copiar, pegar, cortar y deslizar con barra vertical).
 * El botón "⏪" de la esquina superior derecha lo minimiza; nunca se borra.
 *
 * Novedades:
 *  - Al minimizar se guarda DÓNDE estabas leyendo y al reabrir el block vuelve
 *    a esa misma parte del texto (antes volvía siempre arriba).
 *  - Barra de desplazamiento RÁPIDO: el "pulgar" azul de la derecha se puede
 *    ARRASTRAR para saltar a cualquier parte del texto largo en un segundo.
 *
 * Uso: FloatingNotes.attach(activity) en onCreate (después de setContentView),
 * y llamar onResume()/onPause() desde la actividad.
 */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class FloatingNotes private constructor(private val activity: Activity) {

    companion object {
        fun attach(activity: Activity): FloatingNotes = FloatingNotes(activity)
        private const val BLUE = "#2F80FF"
    }

    private val density = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val root: FrameLayout = activity.findViewById(android.R.id.content)
    private val bubble: TextView
    private val panel: LinearLayout
    private val editorWrap: FrameLayout
    private val editor: NotesEditor
    private val thumb: View
    private val handler = Handler(Looper.getMainLooper())
    private var expanded = false
    private var ignoreWatcher = false
    private val saveRunnable = Runnable { save() }
    private val scrollSaveRunnable = Runnable { saveScroll() }

    init {
        // ---------- botón flotante pequeño
        bubble = TextView(activity).apply {
            text = "\uD83D\uDDD2\uFE0F"   // 🗒️
            textSize = 20f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E61E1E2E"))
                setStroke(dp(2), Color.parseColor(BLUE))
            }
            elevation = dp(10).toFloat()
            contentDescription = activity.getString(R.string.notes_title)
            layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
        }

        // ---------- cuadro expandido: borde azul + fondo oscuro
        panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#121212"))
                setStroke(dp(3), Color.parseColor(BLUE))
            }
            elevation = dp(16).toFloat()
            setPadding(dp(3), dp(3), dp(3), dp(3))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(300), dp(360))
        }

        // Cabecera azul (se arrastra desde acá) con el botón ⏪ arriba a la derecha
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadii = FloatArray(8) { i -> if (i < 4) dp(13).toFloat() else 0f }
                setColor(Color.parseColor(BLUE))
            }
            setPadding(dp(12), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40)
            )
        }
        val title = TextView(activity).apply {
            text = "\uD83D\uDDD2\uFE0F  " + activity.getString(R.string.notes_title)
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnMin = TextView(activity).apply {
            text = "\u23EA"   // ⏪
            textSize = 18f
            gravity = Gravity.CENTER
            contentDescription = activity.getString(R.string.notes_minimize)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(36))
            setOnClickListener { collapse() }
        }
        header.addView(title)
        header.addView(btnMin)

        editor = NotesEditor(activity).apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#8A8A8A"))
            hint = activity.getString(R.string.notes_hint)
            textSize = 15f
            gravity = Gravity.TOP or Gravity.START
            background = null
            setPadding(dp(12), dp(10), dp(14), dp(10))
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            setHorizontallyScrolling(false)
            // EditText ya trae seleccionar / copiar / cortar / pegar nativos
            isLongClickable = true
            isFocusableInTouchMode = true
            // Indicador vertical de posición (siempre visible)
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            if (Build.VERSION.SDK_INT >= 29) {
                verticalScrollbarThumbDrawable = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(Color.parseColor(BLUE))
                    setSize(dp(5), dp(40))
                }
                verticalScrollbarTrackDrawable = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(Color.parseColor("#33FFFFFF"))
                    setSize(dp(5), dp(40))
                }
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (ignoreWatcher) return
                handler.removeCallbacks(saveRunnable)
                handler.postDelayed(saveRunnable, 400)
            }
        })
        // Al deslizar dentro de la nota, que el padre no robe el gesto
        editor.setOnTouchListener { v, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }
        // Mientras el texto se mueve (dedo o pulgar), el pulgar acompaña y la
        // posición de lectura se va guardando (sobrevive hasta el cierre).
        editor.setOnScrollChangeListener { _, _, _, _, _ ->
            updateThumb()
            scheduleScrollSave()
        }

        // ---------- barra de desplazamiento rápido (pulgar arrastrable)
        thumb = View(activity).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(5).toFloat()
                setColor(Color.parseColor("#B32F80FF"))
                setStroke(dp(1), Color.parseColor(BLUE))
            }
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(48))
        }
        editorWrap = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        editorWrap.addView(editor)
        editorWrap.addView(thumb)
        makeThumbDraggable()

        panel.addView(header)
        panel.addView(editorWrap)

        root.addView(panel)
        root.addView(bubble)

        makeDraggable(bubble, bubble) { expand() }
        makeDraggable(header, panel, null)

        loadText()

        // Ubicación inicial: a la izquierda (o la última guardada)
        root.post {
            val (fx, fy) = NotesStore.readPos(activity)
            placeBubble(fx, fy)
        }
        // Si cambia el tamaño disponible (rotación, teclado) se reacomoda dentro de los bordes
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) root.post {
                if (expanded) {
                    sizeAndClampPanel()
                    updateThumb()
                } else {
                    clamp(bubble)
                }
            }
        }
    }

    // ------------------------------------------------------------ ciclo de vida

    fun onResume() {
        // Otro perfil (otro proceso) pudo haber editado la nota
        if (!editor.hasFocus()) loadText()
    }

    fun onPause() {
        handler.removeCallbacks(saveRunnable)
        handler.removeCallbacks(scrollSaveRunnable)
        save()
        saveScroll()
    }

    private fun loadText() {
        val stored = NotesStore.read(activity)
        if (stored != editor.text.toString()) {
            ignoreWatcher = true
            editor.setText(stored)
            ignoreWatcher = false
        }
    }

    private fun save() = NotesStore.write(activity, editor.text.toString())

    /** Guarda dónde estás leyendo (fracción del texto, 0..1). */
    private fun saveScroll() {
        val range = editor.maxScroll()
        val frac = if (range > 0) editor.scrollY.toFloat() / range else 0f
        NotesStore.writeScroll(activity, frac)
    }

    private fun scheduleScrollSave() {
        handler.removeCallbacks(scrollSaveRunnable)
        handler.postDelayed(scrollSaveRunnable, 400)
    }

    // ------------------------------------------------------------ expandir / minimizar

    private fun expand() {
        if (expanded) return
        loadText()
        expanded = true
        bubble.visibility = View.GONE
        panel.visibility = View.VISIBLE
        sizeAndClampPanel()
        // Abre cerca del botón
        panel.x = bubble.x
        panel.y = bubble.y
        clamp(panel)
        panel.bringToFront()
        // Vuelve a la parte del texto donde habías quedado leyendo: se
        // restaura DESPUÉS de que el panel se mida y se dibuje (recién ahí
        // el editor sabe cuánto texto entra y cuánto se puede scrollear).
        panel.post {
            editor.post {
                val range = editor.maxScroll()
                if (range > 0) {
                    editor.scrollTo(0, (NotesStore.readScroll(activity) * range).roundToInt())
                }
                updateThumb()
            }
        }
    }

    private fun collapse() {
        handler.removeCallbacks(saveRunnable)
        handler.removeCallbacks(scrollSaveRunnable)
        save()
        saveScroll()
        editor.clearFocus()
        activity.getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(editor.windowToken, 0)
        expanded = false
        panel.visibility = View.GONE
        bubble.visibility = View.VISIBLE
        clamp(bubble)
        bubble.bringToFront()
    }

    private fun sizeAndClampPanel() {
        val w = root.width
        val h = root.height
        if (w == 0 || h == 0) return
        val lp = panel.layoutParams
        lp.width = minOf(dp(340), (w * 0.88f).toInt())
        lp.height = minOf(dp(420), (h * 0.62f).toInt()).coerceAtLeast(dp(150)).coerceAtMost(h - dp(8))
        panel.layoutParams = lp
        panel.post {
            clamp(panel)
            updateThumb()
        }
    }

    // ------------------------------------------------------------ barra rápida (pulgar)

    /** Ubica el pulgar según el desplazamiento actual del texto. */
    private fun updateThumb() {
        val range = editor.maxScroll()
        val wrapH = editorWrap.height
        if (!expanded || range <= 0 || wrapH <= dp(80)) {
            thumb.visibility = View.GONE
            return
        }
        val track = wrapH - dp(8)
        // Tamaño estándar de fast-scroll: proporcional a lo visible.
        val h = (track.toLong() * wrapH.toLong() / (range + wrapH))
            .toInt().coerceIn(dp(48), track)
        if (thumb.layoutParams.height != h) {
            thumb.layoutParams.height = h
            thumb.requestLayout()
        }
        val frac = (editor.scrollY.toFloat() / range).coerceIn(0f, 1f)
        thumb.x = (editorWrap.width - dp(26)).toFloat() - dp(1)
        thumb.y = dp(4) + frac * (track - h)
        thumb.visibility = View.VISIBLE
    }

    /** Arrastrar el pulgar = saltar a cualquier parte del texto al instante. */
    @SuppressLint("ClickableViewAccessibility")
    private fun makeThumbDraggable() {
        var moveOffset = 0f
        thumb.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moveOffset = ev.y - thumb.y
                    thumb.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val range = editor.maxScroll()
                    val track = editorWrap.height - dp(8)
                    if (range > 0 && track > thumb.height) {
                        val frac = ((ev.y - moveOffset - dp(4)) / (track - thumb.height))
                            .coerceIn(0f, 1f)
                        editor.scrollTo(0, (frac * range).roundToInt())
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveScroll()
                    true
                }
                else -> false
            }
        }
    }

    // ------------------------------------------------------------ arrastre con límites

    private fun placeBubble(fx: Float, fy: Float) {
        val maxX = (root.width - bubble.width).coerceAtLeast(0)
        val maxY = (root.height - bubble.height).coerceAtLeast(0)
        bubble.x = fx * maxX
        bubble.y = fy * maxY
        clamp(bubble)
    }

    private fun clamp(v: View) {
        val w = if (v.width > 0) v.width else v.layoutParams.width
        val h = if (v.height > 0) v.height else v.layoutParams.height
        val maxX = (root.width - w).coerceAtLeast(0).toFloat()
        val maxY = (root.height - h).coerceAtLeast(0).toFloat()
        v.x = v.x.coerceIn(0f, maxX)
        v.y = v.y.coerceIn(0f, maxY)
    }

    private fun savePos() {
        val maxX = (root.width - bubble.width).coerceAtLeast(1)
        val maxY = (root.height - bubble.height).coerceAtLeast(1)
        NotesStore.writePos(activity, bubble.x / maxX, bubble.y / maxY)
    }

    /** handle = lo que se toca; target = lo que se mueve. */
    private fun makeDraggable(handle: View, target: View, onTap: (() -> Unit)?) {
        val slop = ViewConfiguration.get(activity).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false
        handle.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = target.x; startY = target.y
                    dragging = false
                    target.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        target.x = startX + dx
                        target.y = startY + dy
                        clamp(target)   // nunca se pasa de los bordes
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        if (target === bubble) savePos()
                    } else {
                        onTap?.invoke()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }
}
