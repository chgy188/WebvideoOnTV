package com.phlox.tvwebbrowser.activity.main.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.phlox.tvwebbrowser.model.HomePageLink

/**
 * 首页卡片墙：3×2 格子、纯原生控件（不是网页），遥控器方向键移动高亮，OK 打开/新增，菜单键开卡片菜单。
 * 数据和增删改都交给 TvShell；这里只管画和焦点。
 */
class HomeCardsView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    interface Callback {
        fun onOpen(link: HomePageLink)
        fun onCardMenu(link: HomePageLink, anchor: View)
        fun onAdd(anchor: View)
        fun onAddMenu(anchor: View)
    }

    var callback: Callback? = null

    private data class Slot(val link: HomePageLink?, val view: View)

    private val rows = arrayOfNulls<LinearLayout>(2)
    private var slots: List<Slot> = emptyList()
    private var focusIndex = 0
    private var page = 0
    private var links: List<HomePageLink> = emptyList()

    private val addTile: View by lazy { buildAddTile() }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(COLOR_BG)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            gravity = Gravity.CENTER
            setPadding(dp(40), dp(24), dp(40), dp(24))
        }
        for (r in 0..1) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            rows[r] = row
            column.addView(row)
        }
        addView(column)
        visibility = GONE
        paint()
    }

    fun submit(list: List<HomePageLink>) {
        links = list
        val pages = pageCount()
        if (page >= pages) page = pages - 1
        if (page < 0) page = 0
        paint()
        if (isVisible) requestFocus()
    }

    fun showAndFocus() {
        val wasVisible = visibility == VISIBLE
        visibility = VISIBLE
        paginate()
        if (!wasVisible || !hasFocus()) requestFocus()
    }

    fun hideCards() {
        visibility = GONE
    }

    val isShowing: Boolean get() = visibility == VISIBLE

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (slots.isEmpty()) return super.onKeyDown(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> return moveFocus(-3)
            KeyEvent.KEYCODE_DPAD_DOWN -> return moveFocus(3)
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (focusIndex % 3 == 0) return flipPage(-1)
                return moveFocus(-1)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (focusIndex % 3 == 2) return flipPage(1)
                return moveFocus(1)
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                return activateFocused(menu = false)
            }
            KeyEvent.KEYCODE_MENU -> return activateFocused(menu = true)
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun activateFocused(menu: Boolean): Boolean {
        val slot = slots.getOrNull(focusIndex) ?: return true
        val link = slot.link
        if (link == null) {
            if (menu) callback?.onAddMenu(slot.view) else callback?.onAdd(slot.view)
        } else {
            if (menu) callback?.onCardMenu(link, slot.view) else callback?.onOpen(link)
        }
        return true
    }

    private fun moveFocus(delta: Int): Boolean {
        val next = focusIndex + delta
        //最上/最下一排再按：留在原地（不跳页）
        if (next !in slots.indices) return true
        focusIndex = next
        highlight()
        return true
    }

    private fun flipPage(delta: Int): Boolean {
        val target = page + delta
        if (target < 0 || target >= pageCount()) return true
        page = target
        paginate()
        //翻页后落在靠边的位置，方向感一致
        focusIndex = if (delta > 0) 0 else (slots.size - 1).coerceAtLeast(0)
        highlight()
        return true
    }

    private fun pageCount(): Int = ((links.size + 1) + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE

    private fun paginate() {
        rows.forEach { it?.removeAllViews() }
        val start = page * SLOTS_PER_PAGE
        val all = links.map { Slot(it, buildCard(it)) } + Slot(null, addTile)
        val visible = all.drop(start).take(SLOTS_PER_PAGE)
        slots = visible
        visible.forEachIndexed { i, slot ->
            val row = rows[i / 3] ?: return@forEachIndexed
            row.addView(slot.view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                val m = dp(8)
                setMargins(m, m, m, m)
            })
        }
        //空着的格子补占位，保持 3 列不变形
        for (i in visible.size until SLOTS_PER_PAGE) {
            val filler = View(context)
            rows[i / 3]?.addView(filler, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        if (focusIndex >= slots.size) focusIndex = (slots.size - 1).coerceAtLeast(0)
        highlight()
    }

    private fun paint() {
        paginate()
    }

    private fun highlight() {
        slots.forEachIndexed { i, slot -> styleCard(slot.view, i == focusIndex) }
    }

    private fun styleCard(view: View, focused: Boolean) {
        val bg = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(if (focused) COLOR_CARD_FOCUS else COLOR_CARD)
            if (focused) setStroke(dp(3), COLOR_ACCENT)
        }
        view.background = bg
        if (focused) {
            view.animate().scaleX(1.03f).scaleY(1.03f).setDuration(120).start()
        } else {
            view.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }
    }

    private fun buildCard(link: HomePageLink): View {
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            //遥控器走按键，触摸屏（平板/手机开电视界面）走点击与长按
            isFocusable = false
            isClickable = true
            setOnClickListener { callback?.onOpen(link) }
            setOnLongClickListener { callback?.onCardMenu(link, this); true }
        }
        cell.addView(TextView(context).apply {
            text = link.title.ifEmpty { hostOf(link.url) }
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        cell.addView(TextView(context).apply {
            text = hostOf(link.url)
            setTextColor(COLOR_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, 0)
        })
        return cell
    }

    private fun buildAddTile(): View {
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = false
            isClickable = true
            setOnClickListener { callback?.onAdd(this) }
            setOnLongClickListener { callback?.onAddMenu(this); true }
        }
        cell.addView(TextView(context).apply {
            text = "＋"
            setTextColor(COLOR_ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            gravity = Gravity.CENTER
        })
        cell.addView(TextView(context).apply {
            text = context.getString(com.phlox.tvwebbrowser.R.string.qp_add_card)
            setTextColor(COLOR_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
        })
        return cell
    }

    private fun hostOf(url: String): String = try {
        val uri = android.net.Uri.parse(if (url.contains("://")) url else "https://$url")
        (uri.host ?: url).removePrefix("www.")
    } catch (e: Exception) {
        url
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    companion object {
        private const val SLOTS_PER_PAGE = 6
        private val COLOR_BG = Color.parseColor("#101114")
        private val COLOR_CARD = Color.parseColor("#22262C")
        private val COLOR_CARD_FOCUS = Color.parseColor("#2E3642")
        private val COLOR_ACCENT = Color.parseColor("#4C9AFF")
        private val COLOR_SUB = Color.parseColor("#9AA3AD")
    }
}
