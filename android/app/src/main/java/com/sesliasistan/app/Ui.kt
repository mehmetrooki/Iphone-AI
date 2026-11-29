package com.sesliasistan.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.View

/** Jarvis benzeri görünüm için renkler ve yardımcılar. */
object Ui {
    const val BG0 = 0xFF060A12.toInt()
    const val BG1 = 0xFF0C1524.toInt()
    const val ACCENT = 0xFF35E0E6.toInt()   // turkuaz
    const val ACCENT2 = 0xFF3B9EFF.toInt()  // mavi
    const val INK = 0xFFEAF6FF.toInt()
    const val MUTED = 0xFF7F93AD.toInt()
    const val PANEL = 0xFF0E1A2B.toInt()
    const val PANEL_BORDER = 0xFF1C3350.toInt()

    fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density).toInt()
    private fun dpf(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    fun screenBackground(): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(BG0, BG1, BG0))
        g.gradientType = GradientDrawable.LINEAR_GRADIENT
        return g
    }

    fun pill(ctx: Context, fill: Int, border: Int? = null, radius: Float = 26f): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dpf(ctx, radius)
        g.setColor(fill)
        if (border != null) g.setStroke(dp(ctx, 1.4f), border)
        return g
    }

    fun bubble(ctx: Context, user: Boolean): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dpf(ctx, 18f)
        if (user) {
            g.colors = intArrayOf(ACCENT, ACCENT2)
            g.orientation = GradientDrawable.Orientation.LEFT_RIGHT
        } else {
            g.setColor(PANEL)
            g.setStroke(dp(ctx, 1f), PANEL_BORDER)
        }
        return g
    }

    fun primaryButton(ctx: Context): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(ACCENT, ACCENT2))
        g.cornerRadius = dpf(ctx, 24f)
        return g
    }
}

/**
 * Jarvis çekirdeği: nefes alan, dönen halkalı, sese tepki veren enerji küresi.
 * Durum: 0 boşta, 1 dinliyor, 2 düşünüyor, 3 konuşuyor. level: anlık ses (0..1).
 */
class OrbView(ctx: Context) : View(ctx) {
    var state: Int = 0
        set(v) { field = v; }
    private var level = 0f
    private var shown = 0f
    private var phase = 0f
    private var running = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            phase += 0.03f
            shown += (level - shown) * 0.2f
            if (state != 1) { level *= 0.9f }
            invalidate()
            postOnAnimationDelayed(this, 16)
        }
    }

    fun setLevel(v: Float) { level = v.coerceIn(0f, 1f) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        postOnAnimation(ticker)
    }
    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    private fun accentFor(): Int = when (state) {
        1 -> Ui.ACCENT
        2 -> 0xFF9B7CF6.toInt() // mor: düşünüyor
        3 -> 0xFF49E0B0.toInt() // yeşil-turkuaz: konuşuyor
        else -> Ui.ACCENT2
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val R = Math.min(w, h) * 0.42f
        if (R < 1f) return // henüz boyut yok: RadialGradient yarıçapı > 0 olmalı
        val cx = w / 2f; val cy = h / 2f
        val acc = accentFor()
        try { drawOrb(canvas, cx, cy, R, acc) } catch (_: Exception) { /* çizim hatası uygulamayı kilitlemesin */ }
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, R: Float, acc: Int) {
        val breathe = (Math.sin(phase.toDouble()).toFloat() * 0.5f + 0.5f)
        val amp = shown

        // dış hale
        paint.shader = RadialGradient(
            cx, cy, R * 1.7f,
            intArrayOf(withAlpha(acc, 90 + (amp * 120).toInt()), withAlpha(acc, 0)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, R * 1.7f, paint)
        paint.shader = null

        // dönen halkalar
        val rings = floatArrayOf(1.08f, 0.9f, 0.72f)
        val speeds = floatArrayOf(0.6f, -1.0f, 1.6f)
        for (i in rings.indices) {
            val rr = R * rings[i]
            ring.strokeWidth = Ui.dp(context, if (i == 0) 1.6f else 2.4f).toFloat()
            ring.color = withAlpha(acc, 60 + i * 40)
            val rect = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
            val start = (phase * 40f * speeds[i]) % 360f
            val sweep = 90f + i * 60f + amp * 40f
            canvas.drawArc(rect, start, sweep, false, ring)
            canvas.drawArc(rect, start + 180f, sweep * 0.6f, false, ring)
        }

        // küçük noktalar (çevresel)
        val dots = 36
        ring.style = Paint.Style.FILL
        for (k in 0 until dots) {
            val a = (k.toFloat() / dots) * 2f * Math.PI + phase * 0.5
            val pulse = (Math.sin(a * 3 + phase * 2).toFloat() * 0.5f + 0.5f)
            val rr = R * 1.25f
            val px = cx + (Math.cos(a).toFloat()) * rr
            val py = cy + (Math.sin(a).toFloat()) * rr
            ring.color = withAlpha(acc, (30 + pulse * 150 + amp * 60).toInt().coerceIn(0, 255))
            canvas.drawCircle(px, py, Ui.dp(context, 1.6f).toFloat(), ring)
        }
        ring.style = Paint.Style.STROKE

        // çekirdek
        val coreR = R * (0.5f + breathe * 0.06f) + amp * R * 0.28f
        paint.shader = RadialGradient(
            cx, cy - coreR * 0.15f, coreR,
            intArrayOf(withAlpha(Ui.INK, 230), acc, withAlpha(acc, 20)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR, paint)
        paint.shader = null
    }

    private fun withAlpha(color: Int, a: Int): Int =
        (color and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
}
