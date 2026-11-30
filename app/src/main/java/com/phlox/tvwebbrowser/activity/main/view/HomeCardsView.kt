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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.model.HomePageLink
import com.phlox.tvwebbrowser.singleton.FaviconsPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首页卡片墙：3×3 格子、纯原生控件（不是网页），遥控器方向键移动高亮，OK 打开/新增，菜单键开卡片菜单。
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
        fun onSettings(anchor: View)
    }

    var callback: Callback? = null

    private data class Slot(val link: HomePageLink?, val view: View, val settings: Boolean = false)

    private val rows = arrayOfNulls<LinearLayout>(3)
    private var slots: List<Slot> = emptyList()
    private var focusIndex = 0
    private var page = 0
    private var links: List<HomePageLink> = emptyList()

    private val addTile: View by lazy { buildAddTile() }
    private val settingsTile: View by lazy { buildSettingsTile() }
    private val iconScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDetachedFromWindow() {
        iconScope.cancel()
        super.onDetachedFromWindow()
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        addView(FlowingBackdropView(context), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            gravity = Gravity.CENTER
            setPadding(dp(56), dp(18), dp(56), dp(18))
        }
        for (r in 0..2) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            rows[r] = row
            column.addView(row)
            if (r < 2) column.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10))
            })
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
            if (slot.settings) callback?.onSettings(slot.view)
            else if (menu) callback?.onAddMenu(slot.view) else callback?.onAdd(slot.view)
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

    private fun pageCount(): Int = ((links.size + 2) + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE

    private fun paginate() {
        rows.forEach { it?.removeAllViews() }
        val start = page * SLOTS_PER_PAGE
        val all = links.map { Slot(it, buildCard(it)) } + Slot(null, addTile) + Slot(null, settingsTile, settings = true)
        val visible = all.drop(start).take(SLOTS_PER_PAGE)
        slots = visible
        visible.forEachIndexed { i, slot ->
            val row = rows[i / 3] ?: return@forEachIndexed
            row.addView(slot.view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                val m = dp(10)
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
            cornerRadius = dp(14).toFloat()
            setColor(if (focused) COLOR_CARD_FOCUS else COLOR_CARD)
            if (focused) setStroke(dp(4), COLOR_ACCENT)
        }
        view.background = bg
        view.elevation = if (focused) dp(14).toFloat() else 0f
        if (focused) {
            view.animate().scaleX(1.07f).scaleY(1.07f).setDuration(130).start()
        } else {
            view.animate().scaleX(1f).scaleY(1f).setDuration(130).start()
        }
    }

    private fun buildCard(link: HomePageLink): View {
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            //遥控器走按键，触摸屏（平板/手机开电视界面）走点击与长按
            isFocusable = false
            isClickable = true
            setOnClickListener { callback?.onOpen(link) }
            setOnLongClickListener { callback?.onCardMenu(link, this); true }
        }
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            setImageResource(R.drawable.ic_globe)
            setColorFilter(COLOR_SUB)
            contentDescription = link.title
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        //图标吃掉卡片里除标题外的全部空间
        cell.addView(icon, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        cell.addView(TextView(context).apply {
            text = link.title.ifEmpty { hostOf(link.url) }
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, 0)
        })
        loadIcon(link, icon)
        return cell
    }

    /** 网站图标：优先用书签里记的 favicon 地址，没有就让 FaviconsPool 去站点找（有缓存，失败不反复请求） */
    private fun loadIcon(link: HomePageLink, view: ImageView) {
        val key = link.favicon?.takeIf { it.startsWith("http", ignoreCase = true) }?.takeIf { it.isNotBlank() }
            ?: link.url.takeIf { it.isNotBlank() }
        if (key == null) return
        iconScope.launch {
            val bmp = FaviconsPool.get(key) ?: FaviconsPool.get(link.url)
            if (bmp != null) withContext(Dispatchers.Main) {
                if (view.isAttachedToWindow) {
                    view.clearColorFilter()
                    view.setImageBitmap(bmp)
                }
            }
        }
    }

    /** 首页的“设置”入口：固定排在卡片后面，遥控器方向键可以走到 */
    private fun buildSettingsTile(): View {
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isFocusable = false
            isClickable = true
            setOnClickListener { callback?.onSettings(this) }
        }
        cell.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_settings)
            setColorFilter(COLOR_ACCENT)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = context.getString(R.string.settings)
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        cell.addView(TextView(context).apply {
            text = context.getString(R.string.settings)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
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
        private const val SLOTS_PER_PAGE = 9
        private val COLOR_CARD = Color.parseColor("#22262C")
        private val COLOR_CARD_FOCUS = Color.parseColor("#274A78")
        private val COLOR_ACCENT = Color.parseColor("#4C9AFF")
        private val COLOR_SUB = Color.parseColor("#9AA3AD")
    }
}
