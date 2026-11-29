package com.phlox.tvwebbrowser.activity.main.dialogs.favorites

import android.graphics.Bitmap
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.phlox.tvwebbrowser.AppContext
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.send.LocalSendPage
import com.phlox.tvwebbrowser.send.LocalSendServer
import com.phlox.tvwebbrowser.send.QrBitmap
import com.phlox.tvwebbrowser.send.SendException
import com.phlox.tvwebbrowser.send.SendLinks
import com.phlox.tvwebbrowser.send.SendRules
import com.phlox.tvwebbrowser.send.SendSettings

/**
 * 新增卡片弹窗里的「扫码输入」面板：本机起一个临时 HTTP 服务（复用 send/LocalSendServer），
 * 二维码 `http://<地址>:<端口>/#k=<key>`，手机打开的页面里一次填「网站名」和「网址」（两行），
 * 电视收到后按内容解析回调，由调用方自动填表并保存。面板随弹窗一起出现，关窗时调用 [stop]。
 */
class AddCardQrPanel(private val activity: AppCompatActivity) {

    private var server: LocalSendServer? = null
    private var key: String = ""

    /**
     * @param onCard (title, url)，title 可能为空（用户只发了网址）
     * @return 面板 View；没网络时返回一段提示文字（仍然可手动输入）
     */
    fun createView(onCard: (title: String, url: String) -> Unit): View {
        val key = SendLinks.newKey()
        this.key = key
        val page = LocalSendPage(activity, tvName(), cardMode = true)
        val settings = SendSettings(activity, AppContext.provideConfig().prefs)

        val host = object : LocalSendServer.Host {
            override fun asset(path: String) = page.asset(path)

            override fun onText(text: String, from: String) {
                val parsed = parse(text) ?: return
                activity.runOnUiThread { onCard(parsed.first, parsed.second) }
            }

            override suspend fun receiveFile(
                name: String, mimeType: String?, size: Long, from: String
            ): LocalSendServer.IncomingFile = throw SendException(SendRules.FAILED)
        }

        val srv = LocalSendServer(key, host)
        server = srv
        val port = srv.start(0)
        val address = if (port == 0) null else settings.localAddresses().firstOrNull()
        if (port == 0 || address.isNullOrEmpty()) {
            srv.stop()
            server = null
            return TextView(activity).apply {
                text = activity.getString(R.string.qr_add_card_no_network)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(8), dp(16), dp(8))
            }
        }

        val link = "http://$address:$port/#k=$key&m=card"
        val qr: Bitmap = QrBitmap.of(link, moduleSize = 8)
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(TextView(activity).apply {
                text = activity.getString(R.string.qr_add_card_hint)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            })
            addView(ImageView(activity).apply { setImageBitmap(qr) },
                LinearLayout.LayoutParams(dp(190), dp(190)).apply {
                    topMargin = dp(8)
                    gravity = Gravity.CENTER_HORIZONTAL
                })
            addView(TextView(activity).apply {
                text = link
                gravity = Gravity.CENTER
                setTextIsSelectable(true)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(4), 0, dp(8))
            })
        }
    }

    fun stop() {
        server?.stop()
        server = null
    }

    /** 两行：第一行名字、第二行网址；也接受一行「名字 网址」或只有网址 */
    private fun parse(text: String): Pair<String, String>? {
        val lines = text.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        if (lines.size >= 2) {
            return lines[0] to lines[1].substringBefore(' ').ifEmpty { lines[1] }
        }
        val line = lines[0]
        if (line.contains(' ')) {
            val parts = line.split(Regex("\\s+"), 2)
            if (parts.size == 2) return parts[0] to parts[1].trim()
        }
        return "" to line
    }

    private fun tvName(): String = "${activity.getString(R.string.app_name)} TV"

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()
}
