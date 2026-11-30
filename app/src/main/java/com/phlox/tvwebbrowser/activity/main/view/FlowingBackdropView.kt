package com.phlox.tvwebbrowser.activity.main.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * 首页背景：会缓慢流动的炫彩渐变（底色渐变左右漂移，几团彩色光斑绕圈游走）。
 * 纯 Canvas 画，不用大图，不占内存；页面隐藏时停掉动画。
 */
class FlowingBackdropView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var shaderWidth = 0
    private var shaderHeight = 0
    private var base: LinearGradient? = null

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 14_000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            if (isAttachedToWindow) invalidate()
        }
    }

    init {
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 底色：三段深色 + 紫蓝，整体横向漂移
        if (base == null || shaderWidth != width || shaderHeight != height) {
            shaderWidth = width
            shaderHeight = height
            base = LinearGradient(
                -w * 0.3f, 0f, w * 1.3f, h,
                intArrayOf(COLOR_A, COLOR_B, COLOR_C, COLOR_A),
                floatArrayOf(0f, 0.4f, 0.75f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val shift = (phase * 2f * w) % (w * 1.6f)
        canvas.save()
        canvas.translate(shift - w * 0.6f, 0f)
        paint.shader = base
        canvas.drawRect(-w, 0f, w * 2f, h, paint)
        canvas.restore()

        // 彩色光斑：绕不同半径和速度游走，边缘透明所以看着像流动的雾
        blob(canvas, w, h, phase, 0.18f, 0.30f, 0.16f, 0.22f, 0.55f, BLOB_PINK)
        blob(canvas, w, h, phase, 0.82f, 0.68f, 0.20f, 0.18f, 0.62f, BLOB_CYAN)
        blob(canvas, w, h, phase, 0.50f, 0.85f, 0.26f, 0.14f, 0.50f, BLOB_VIOLET)
        blob(canvas, w, h, phase, 0.68f, 0.22f, 0.14f, 0.26f, 0.45f, BLOB_AMBER)
    }

    private fun blob(
        canvas: Canvas, w: Float, h: Float, t: Float,
        baseX: Float, baseY: Float, ampX: Float, ampY: Float, radius: Float, color: Int
    ) {
        val cx = w * (baseX + ampX * sin((t * 2f * Math.PI + baseY * 3f).toDouble()).toFloat())
        val cy = h * (baseY + ampY * cos((t * 2f * Math.PI + baseX * 5f).toDouble()).toFloat())
        val r = (if (w > h) w else h) * radius
        val shader = RadialGradient(cx, cy, r, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        paint.shader = shader
        canvas.drawCircle(cx, cy, r, paint)
    }

    private companion object {
        val COLOR_A = Color.parseColor("#0B1020")
        val COLOR_B = Color.parseColor("#15224A")
        val COLOR_C = Color.parseColor("#3A1650")
        val BLOB_PINK = Color.parseColor("#66FF3D8B")
        val BLOB_CYAN = Color.parseColor("#6629D6FF")
        val BLOB_VIOLET = Color.parseColor("#667B5CFF")
        val BLOB_AMBER = Color.parseColor("#55FFB23D")
    }
}
