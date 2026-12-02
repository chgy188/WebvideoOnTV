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
import com.phlox.tvwebbrowser.send.LocalSendServer
import com.phlox.tvwebbrowser.send.LocalSiteConfigPage
import com.phlox.tvwebbrowser.send.QrBitmap
import com.phlox.tvwebbrowser.send.SendException
import com.phlox.tvwebbrowser.send.SendLinks
import com.phlox.tvwebbrowser.send.SendRules
import com.phlox.tvwebbrowser.send.SendSettings
import org.json.JSONArray
import org.json.JSONObject

/**
 * 「手机配置网站」二维码：手机打开同一页面，页面列出电视首页的全部网站，可以改、可以加，
 * 点「全部更新」后一次写回电视。面板随新增卡片弹窗出现，关窗时调用 [stop]。
 */
class AddCardQrPanel(
    private val activity: AppCompatActivity,
    private val loadSites: suspend () -> List<Site>,
    private val saveSites: suspend (List<Site>) -> List<Site>
) {

    /** 一个首页网站：id 为 0 表示新加 */
    data class Site(val id: Long, val title: String, val url: String)

    private var server: LocalSendServer? = null

    fun createView(onSaved: () -> Unit): View {
        val key = SendLinks.newKey()
        val page = LocalSiteConfigPage(activity, tvName())
        val settings = SendSettings(activity, AppContext.provideConfig().prefs)
        val host = object : LocalSendServer.Host {
            override fun asset(path: String) = page.asset(path)

            override fun onText(text: String, from: String) = Unit

            override suspend fun receiveFile(
                name: String, mimeType: String?, size: Long, from: String
            ): LocalSendServer.IncomingFile = throw SendException(SendRules.FAILED)

            override suspend fun config(): String = sitesJson(loadSites())

            override suspend fun saveConfig(json: String): String {
                val sites = parseSites(json)
                return sitesJson(saveSites(sites)).also { activity.runOnUiThread(onSaved) }
            }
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

        val link = "http://$address:$port${LocalSendServer.CONFIG_PAGE}#k=$key"
        val qr: Bitmap = QrBitmap.of(link, moduleSize = 8)
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(TextView(activity).apply {
                text = activity.getString(R.string.site_config_hint)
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

    private fun sitesJson(sites: List<Site>): String {
        val array = JSONArray()
        sites.forEach {
            array.put(JSONObject().apply {
                put("id", it.id)
                put("title", it.title)
                put("url", it.url)
            })
        }
        return JSONObject().put("sites", array).toString()
    }

    private fun parseSites(json: String): List<Site> {
        val array = JSONObject(json).optJSONArray("sites") ?: JSONArray()
        val sites = mutableListOf<Site>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            var url = item.optString("url").trim()
            if (url.isEmpty()) continue
            if (!url.matches(Regex("^[A-Za-z]+://.*$"))) url = "https://$url"
            sites += Site(item.optLong("id", 0), item.optString("title").trim(), url)
        }
        if (sites.isEmpty()) throw SendException(SendRules.FAILED)
        return sites
    }

    private fun tvName(): String = "${activity.getString(R.string.app_name)} TV"

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()
}
