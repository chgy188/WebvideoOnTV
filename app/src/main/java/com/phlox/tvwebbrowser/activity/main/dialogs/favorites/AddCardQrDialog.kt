package com.phlox.tvwebbrowser.activity.main.dialogs.favorites

import android.app.Activity
import android.graphics.Bitmap
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
 * 用手机扫码把一张卡片送到电视：本机起一个临时 HTTP 服务（复用 send/LocalSendServer 与 Boo 的发送页），
 * 二维码即 `http://<地址>:<端口>/#k=<key>`。手机上打开的页面只有一个文本框，发来的内容按
 * “名称 地址” 或纯地址解析；收到即回调并关闭，服务随即停止。
 */
class AddCardQrDialog(
    private val activity: AppCompatActivity,
    private val onCard: (title: String, url: String) -> Unit
) {
    private var server: LocalSendServer? = null

    fun show() {
        val key = SendLinks.newKey()
        val page = LocalSendPage(activity, tvName())
        val settings = SendSettings(activity, AppContext.provideConfig().prefs)

        val host = object : LocalSendServer.Host {
            override fun asset(path: String) = page.asset(path)

            override fun onText(text: String, from: String) {
                val line = text.trim().lineSequence().firstOrNull()?.trim().orEmpty()
                if (line.isEmpty()) return
                val parts = line.split(Regex("\\s+"), 2)
                val title: String
                val url: String
                if (parts.size == 2 && (parts[1].startsWith("http", true) || parts[1].contains('.'))) {
                    title = parts[0]
                    url = parts[1]
                } else {
                    title = ""
                    url = line
                }
                activity.runOnUiThread {
                    onCard(title, url)
                    dismiss()
                }
            }

            override suspend fun receiveFile(
                name: String, mimeType: String?, size: Long, from: String
            ): LocalSendServer.IncomingFile = throw SendException(SendRules.FAILED)
        }

        val srv = LocalSendServer(key, host)
        server = srv
        val port = srv.start(0)
        if (port == 0) {
            AlertDialog.Builder(activity)
                .setMessage(R.string.qr_add_card_no_network)
                .setPositiveButton(R.string.done, null)
                .show()
            return
        }
        val address = settings.localAddresses().firstOrNull()
        if (address.isNullOrEmpty()) {
            srv.stop()
            server = null
            AlertDialog.Builder(activity)
                .setMessage(R.string.qr_add_card_no_network)
                .setPositiveButton(R.string.done, null)
                .show()
            return
        }

        val link = "http://$address:$port/#k=$key"
        val qr: Bitmap = QrBitmap.of(link, moduleSize = 10)
        val view = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val pad = dp(20)
            setPadding(pad, pad, pad, pad)
            addView(TextView(activity).apply {
                text = activity.getString(R.string.qr_add_card_hint)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            })
            addView(ImageView(activity).apply {
                setImageBitmap(qr)
                adjustViewBounds = true
            }, LinearLayout.LayoutParams(dp(220), dp(220)).apply {
                topMargin = dp(12)
                gravity = Gravity.CENTER_HORIZONTAL
            })
            addView(TextView(activity).apply {
                text = link
                gravity = Gravity.CENTER
                setTextIsSelectable(true)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, dp(8), 0, 0)
            })
        }

        AlertDialog.Builder(activity)
            .setTitle(R.string.qr_add_card_title)
            .setView(view)
            .setNegativeButton(R.string.cancel) { _, _ -> dismiss() }
            .setOnCancelListener { dismiss() }
            .create()
            .also { dialog -> dialog.setOnDismissListener { server?.stop(); server = null } }
            .show()
    }

    private fun dismiss() {
        server?.stop()
        server = null
    }

    private fun tvName(): String = "${activity.getString(R.string.app_name)} TV"

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()
}
