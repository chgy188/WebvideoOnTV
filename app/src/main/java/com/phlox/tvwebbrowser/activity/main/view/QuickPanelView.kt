package com.phlox.tvwebbrowser.activity.main.view

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import com.phlox.tvwebbrowser.R

/**
 * 网站页面的控制面板（返回键弹出）：主页 / 页面返回 / 切换全屏 / 播放器 / 加到首页。
 * 只负责显示、焦点与回调；具体动作由 TvShell 接。
 * 面板铺满全屏并吃掉点击，所以点“面板外”不会穿透到网页，也不会关闭面板。
 */
class QuickPanelView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    interface Callback {
        fun onHome()
        /** @return true 表示真的返回了；false 表示已到页面起点 */
        fun onPageBack(): Boolean
        /** 收藏本站：把当前页加进首页卡片 */
        fun onBookmark()
        /** 切换全屏：让页面播放器进入/退出全屏播放（找不到视频时由实现提示） */
        fun onToggleFullscreen()
        /** 播放器：列出本页嗅探到的视频流，选中即进内置播放器；[anchor] 是“播放器”这一格 */
        fun onPlayer(anchor: View)
    }

    var callback: Callback? = null

    /** 页面已到起点时的提示（由 TvShell 用主布局的 RelativeLayout 弹） */
    var onPageStart: (() -> Unit)? = null

    private val llHome: View
    private val llPageBack: View
    private val llBookmark: View
    private val llFullscreen: View
    private val llPlayer: View
    private val tvPlayerLabel: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_quick_panel, this, true)
        llHome = findViewById(R.id.llHome)
        llPageBack = findViewById(R.id.llPageBack)
        llBookmark = findViewById(R.id.llBookmark)
        llFullscreen = findViewById(R.id.llFullscreen)
        llPlayer = findViewById(R.id.llPlayer)
        tvPlayerLabel = findViewById(R.id.tvPlayerLabel)

        visibility = GONE
        llHome.setOnClickListener { callback?.onHome() }
        panelItems().forEach { item ->
            val texts = ArrayList<TextView>()
            fun collect(v: View) {
                if (v is TextView) texts += v
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
            }
            collect(item)
            val original = texts.map { it.currentTextColor }
            item.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
                item.animate().scaleX(if (focused) 1.12f else 1f).scaleY(if (focused) 1.12f else 1f)
                    .setDuration(130).start()
                item.elevation = if (focused) resources.displayMetrics.density * 12f else 0f
                texts.forEachIndexed { i, t -> t.setTextColor(if (focused) 0xFFFFFFFF.toInt() else original[i]) }
            }
        }
        llPageBack.setOnClickListener {
            if (callback?.onPageBack() == false) onPageStart?.invoke()
        }
        llBookmark.setOnClickListener { callback?.onBookmark() }
        llFullscreen.setOnClickListener { callback?.onToggleFullscreen() }
        llPlayer.setOnClickListener { callback?.onPlayer(llPlayer) }
    }

    val isOpen: Boolean get() = visibility == VISIBLE

    fun show(canGoBack: Boolean, canBookmark: Boolean, videoCount: Int = 0, focusPlayer: Boolean = false) {
        tvPlayerLabel.text = if (videoCount > 0) {
            context.getString(R.string.qp_player) + " ($videoCount)"
        } else {
            context.getString(R.string.qp_player)
        }
        llPageBack.alpha = if (canGoBack) 1f else DISABLED_ALPHA
        llBookmark.alpha = if (canBookmark) 1f else DISABLED_ALPHA
        visibility = VISIBLE
        requestFocus()
        //缺省焦点落在「页面返回」；等布局完成后再要一次，避免被面板容器抢走。
        //为选码流自动弹出时，焦点直接落在「播放器」，少按一次键
        val target = if (focusPlayer) llPlayer else llPageBack
        target.post {
            target.requestFocus()
            target.isSelected = true
        }
    }

    fun hide() {
        visibility = GONE
    }

    private fun panelItems(): List<View> = listOf(llHome, llPageBack, llFullscreen, llPlayer, llBookmark)

    val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = hide()
    }

    companion object {
        private const val DISABLED_ALPHA = 0.4f
    }
}
