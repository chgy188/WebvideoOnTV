package com.phlox.tvwebbrowser.webengine

import android.content.Context
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Toggles the fullscreen playback of the video a page shows, the way the player of the site does.
 *
 * A page only goes fullscreen for a user gesture, so the engine cannot just call `requestFullscreen()`: the
 * script of the page ([ASSET]) finds the fullscreen button of the player (the rightmost control of its control
 * bar, or an element named like one, or else a grid of the usual places of it at the bottom right corner of the
 * video) and the engine clicks that point with the pointer of the cursor
 * ([com.phlox.tvwebbrowser.widgets.cursor.CursorDrawerDelegate.clickAt]), which is a real input event. When the
 * page is already fullscreen the script leaves it itself (leaving needs no gesture). Each click is checked with
 * [STATE_CALL]: while the page is not fullscreen the next point is clicked (a click often only wakes the
 * controls of the player up), and [RESTORE_CALL] puts back the page scroll of the attempts it scrolled.
 */
object PageFullscreen {
    /** The script of the page, in the assets of the app (GeckoView gets it from the content script of its extension) */
    const val ASSET = "page_fullscreen.js"
    /** The function of [ASSET] that toggles the fullscreen and answers a JSON string */
    const val ACTION_CALL = "tvBroPageFullscreen()"
    /** The function of [ASSET] that only tells whether the page is fullscreen, as a JSON string */
    const val STATE_CALL = "tvBroPageFullscreen('state')"
    /** The function of [ASSET] that puts the page back where it was scrolled to reach the player (no fullscreen) */
    const val RESTORE_CALL = "tvBroPageFullscreen('restore')"
    /** The function of [ASSET] that leaves the page a click of a miss took it to (an ad, a link) and restores it */
    const val UNDO_CALL = "tvBroPageFullscreen('undo')"

    /** What the script tells the engine; [x] and [y] are 0..1 of the visible part of the page */
    data class Point(val x: Float, val y: Float)

    /** What the script tells the engine about the page ([url] is its address at that moment) */
    data class State(val fullscreen: Boolean, val url: String?)

    /** What the script tells the engine about the page */
    data class Target(
        /** The page was fullscreen: the script left it, nothing to click */
        val exit: Boolean,
        /**
         * The points to click in turn: the fullscreen button first, then the usual places of it at the bottom
         * right corner of the player (players differ in the height of their bars, so one point alone is often
         * missed). The engine clicks the first one and, when the page did not go fullscreen, the next one.
         */
        val points: List<Point>,
        /** The address of the page when the script looked at it, to tell whether a click took it away */
        val url: String? = null,
    )

    /** [ASSET] and a call of it, as one script of the page whose value is the answer (read once per call) */
    fun script(context: Context, call: String): String =
        "(function () {\n" + context.assets.open(ASSET).bufferedReader().use { it.readText() } +
            "\n;return " + call + ";\n})()"

    /**
     * The [Target] of the answer of [ACTION_CALL]: WebView gives the value JSON-encoded (a quoted string),
     * GeckoView the string itself; null when the page shows no video and no frame of a player.
     */
    fun parseResult(result: String?): Target? {
        val text = unwrap(result) ?: return null
        return runCatching {
            val json = JSONObject(text)
            val url = json.optString("url", "").ifEmpty { null }
            when (json.optString("state")) {
                "exit" -> Target(exit = true, points = emptyList(), url = url)
                "click" -> {
                    val points = readPoints(json)
                    if (points.isEmpty()) null else Target(exit = false, points = points, url = url)
                }
                else -> null
            }
        }.getOrNull()
    }

    /** The points of a `click` answer: the list when the script gives one, else the single point of x and y */
    private fun readPoints(json: JSONObject): List<Point> {
        val array = json.optJSONArray("points")
        if (array != null) {
            return (0 until array.length()).mapNotNull { i ->
                val entry = array.optJSONObject(i) ?: return@mapNotNull null
                val x = entry.optDouble("x", Double.NaN)
                val y = entry.optDouble("y", Double.NaN)
                if (x.isNaN() || y.isNaN() || x !in 0.0..1.0 || y !in 0.0..1.0) null
                else Point(x.toFloat(), y.toFloat())
            }
        }
        val x = json.optDouble("x", Double.NaN)
        val y = json.optDouble("y", Double.NaN)
        return if (x.isNaN() || y.isNaN()) emptyList() else listOf(Point(x.toFloat(), y.toFloat()))
    }

    /** The answer of [STATE_CALL]: whether the page is fullscreen, and its address (null: no answer) */
    fun parseState(result: String?): State? {
        val text = unwrap(result) ?: return null
        return runCatching {
            val json = JSONObject(text)
            State(json.optBoolean("fullscreen"), json.optString("url", "").ifEmpty { null })
        }.getOrNull()
    }

    private fun unwrap(result: String?): String? = when {
        result == null -> null
        result.startsWith("\"") -> runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()
        else -> result
    }
}
