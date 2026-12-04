package com.phlox.tvwebbrowser.webengine.gecko

import android.net.Uri

/**
 * Tells a window a site opens for itself from a popup of another site.
 *
 * GeckoView gives no user gesture flag with a new window or popup prompt, so the app could not tell
 * a player page the user asked for (LibreTV opens its player in a new tab) from an ad popup and
 * blocked both at the default popup level. A window of the same host as the page that opens it is
 * the site's own navigation; cross-site windows stay blocked as before.
 */
object SameSiteWindow {
    fun isSameHost(target: String?, opener: String?): Boolean {
        val targetHost = hostOf(target) ?: return false
        val openerHost = hostOf(opener) ?: return false
        return targetHost.equals(openerHost, ignoreCase = true)
    }

    private fun hostOf(url: String?): String? =
        url?.let { Uri.parse(it).host }?.takeIf { it.isNotEmpty() }
}
