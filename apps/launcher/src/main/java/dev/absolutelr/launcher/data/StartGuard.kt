package dev.absolutelr.launcher.data

import android.content.Context

/**
 * A launcher that closes at start leaves the phone without a home. Each start is noted before anything is drawn, and crossed
 * out once it has lasted; two in a row that did not last mean that something of ours is failing, also when it is the graphics
 * driver that takes the process down and no exception can be caught.
 */
class StartGuard(context: Context) {
    private val prefs = context.getSharedPreferences("lr_launcher_guard", Context.MODE_PRIVATE)

    /** True if the last two starts did not last. commit and not apply: it has to be on disk before the risk. */
    fun begin(): Boolean {
        val failed = prefs.getInt(KEY, 0)
        prefs.edit().putInt(KEY, failed + 1).commit()
        return failed >= 2
    }

    fun lasted() { if (prefs.getInt(KEY, 0) != 0) prefs.edit().putInt(KEY, 0).apply() }

    private companion object { const val KEY = "starts" }
}
