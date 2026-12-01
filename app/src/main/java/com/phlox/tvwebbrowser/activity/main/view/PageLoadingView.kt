package com.phlox.tvwebbrowser.activity.main.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * 打开网站时的加载提示：半透明遮罩 + 转圈 + 「正在打开 xxx」，让用户知道点了有反应。
 * 不抢焦点、不吃按键（遥控器仍然可以返回），淡入淡出。
 */
class PageLoadingView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val title: TextView
    private val subtitle: TextView

    init {
        setBackgroundColor(Color.parseColor("#CC0B0F1A"))
        isFocusable = false
        isClickable = false
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(36), dp(28), dp(36), dp(28))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#E61A2130"))
                setStroke(dp(2), Color.parseColor("#4C9AFF"))
            }
        }
        panel.addView(ProgressBar(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#4C9AFF"))
        })
        title = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        panel.addView(title, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        subtitle = TextView(context).apply {
            setTextColor(Color.parseColor("#9AA3AD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            text = context.getString(com.phlox.tvwebbrowser.R.string.loading_page_subtitle)
        }
        panel.addView(subtitle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        // 固定一个足够宽的卡片，避免长域名/长标题把文字挤成「正在.. 请稍..」
        val panelWidth = (resources.displayMetrics.widthPixels - dp(32))
            .coerceAtMost(dp(560))
            .coerceAtLeast(dp(260))
        addView(panel, LayoutParams(panelWidth, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        alpha = 0f
        visibility = GONE
    }

    fun show(message: String) {
        title.text = message
        if (visibility == VISIBLE && alpha > 0.6f) return
        visibility = VISIBLE
        animate().cancel()
        animate().alpha(1f).setDuration(180).start()
    }

    fun hide() {
        if (visibility != VISIBLE) return
        animate().cancel()
        animate().alpha(0f).setDuration(180).withEndAction { visibility = GONE }.start()
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
