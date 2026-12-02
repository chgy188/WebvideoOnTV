package com.phlox.tvwebbrowser.send

import android.content.Context
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.webengine.ErrorPageTemplate

/**
 * The site configuration page of the TV (`assets/pages/config`): the phone shows every home page card,
 * lets the user change them or add new ones, and writes them all at once when the user confirms.
 */
class LocalSiteConfigPage(private val context: Context, private val tvName: String) {
    private val html by lazy {
        val template = read("pages/config/index.html")
        val strings = mapOf(
            "lang" to context.resources.configuration.locales[0].toLanguageTag(),
            "dir" to ErrorPageTemplate.textDirection(context),
            "title" to s(R.string.site_config_title),
            "tv" to tvName,
            "hint" to s(R.string.site_config_hint),
            "name_hint" to s(R.string.site_config_name_hint),
            "url_hint" to s(R.string.site_config_url_hint),
            "add" to s(R.string.site_config_add),
            "save" to s(R.string.site_config_save),
            "saved" to s(R.string.site_config_saved),
            "saving" to s(R.string.site_config_saving),
            "empty" to s(R.string.site_config_empty),
            "failed" to s(R.string.send_page_failed),
            "offline" to s(R.string.send_page_offline),
            "bad_key" to s(R.string.send_page_bad_key),
            "invalid" to s(R.string.site_config_invalid)
        )
        ErrorPageTemplate.fill(template, strings).toByteArray()
    }
    private val script by lazy { read("pages/config/config.js").toByteArray() }

    fun asset(path: String): LocalSendServer.Asset? = when (path) {
        LocalSendServer.CONFIG_PAGE -> LocalSendServer.Asset(html, "text/html; charset=utf-8")
        "/config.js" -> LocalSendServer.Asset(script, "text/javascript; charset=utf-8")
        else -> null
    }

    private fun s(id: Int) = context.getString(id)

    private fun read(path: String) = context.assets.open(path).use { String(it.readBytes(), Charsets.UTF_8) }
}
