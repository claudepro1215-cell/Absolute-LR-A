package dev.absolutelr.launcher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.provider.Settings
import android.service.wallpaper.WallpaperService
import android.view.Surface
import android.view.SurfaceHolder
import dev.absolutelr.hole.HoleEngine
import dev.absolutelr.hole.HoleStatus
import dev.absolutelr.launcher.data.HoleFrame
import dev.absolutelr.launcher.data.MotionSpeed
import dev.absolutelr.launcher.data.SettingsStore
import dev.absolutelr.launcher.ui.holeLook
import dev.absolutelr.launcher.ui.poseFor
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The hole of the launcher as a wallpaper of Android, for the lock screen and home: same engine, same place, same settings. When it is the wallpaper of home,
 * the launcher draws no hole of its own and lets this one through, so that unlocking changes nothing of what is behind.
 *
 * It works only while it is seen. It asks for no permission: the person chooses it in the screen of Android that sets wallpapers.
 */
class HoleWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Hole()

    private inner class Hole : Engine() {
        private val engine = HoleEngine(this@HoleWallpaper, { }, ::still)
        // the preferences only hold it weakly: it has to be kept here
        private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> wear() }

        override fun onCreate(h: SurfaceHolder) {
            super.onCreate(h)
            setTouchEventsEnabled(false)
            SettingsStore.prefs(this@HoleWallpaper).registerOnSharedPreferenceChangeListener(changes)
            wear()
            if (!isPreview) engines += engine
        }

        private fun wear() {
            val s = SettingsStore.peek(this@HoleWallpaper)
            val calm = s.motion == MotionSpeed.REDUCED || runCatching { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
            engine.dress(s.holeLook(calm))
            engine.aim(poseFor(s.holeFrame, peeking && !isPreview))
        }

        override fun onVisibilityChanged(visible: Boolean) { display()?.let { engine.refresh = it }; engine.show(visible) }
        override fun onSurfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { super.onSurfaceChanged(h, format, w, height); engine.open(h.surface) }
        override fun onSurfaceDestroyed(h: SurfaceHolder) { engine.close(); super.onSurfaceDestroyed(h) }
        override fun onDestroy() {
            engines -= engine
            SettingsStore.prefs(this@HoleWallpaper).unregisterOnSharedPreferenceChangeListener(changes)
            engine.finish()
            super.onDestroy()
        }

        private fun display(): Float? = displayContext?.display?.refreshRate?.takeIf { it > 1f }

        /** Dark, so that the clock of the lock screen is written in white. */
        override fun onComputeColors() = WallpaperColors(Color.valueOf(0xFF0B0B0D.toInt()), Color.valueOf(0xFFDDE1E8.toInt()), Color.valueOf(0xFF6A6E78.toInt()))
    }

    /** This phone cannot draw it: the same hole, already drawn. */
    private fun still(s: Surface?) {
        if (s == null || !s.isValid) return
        try {
            val b = BitmapFactory.decodeResource(resources, R.drawable.hole_still)
            val c = s.lockCanvas(null)
            val k = maxOf(c.width / b.width.toFloat(), c.height / b.height.toFloat())
            c.drawColor(Color.BLACK)
            c.drawBitmap(b, Matrix().apply { setScale(k, k); postTranslate((c.width - b.width * k) / 2, (c.height - b.height * k) / 2) }, Paint(Paint.FILTER_BITMAP_FLAG))
            s.unlockCanvasAndPost(c)
        } catch (_: Exception) { }
    }

    companion object {
        /** The ones that Android is showing in this process: one, or two if the lock screen has its own. */
        private val engines = CopyOnWriteArraySet<HoleEngine>()
        @Volatile private var peeking = false

        fun each(what: HoleEngine.() -> Unit) = engines.forEach(what)
        fun depth(v: Float) = engines.forEach { it.depth = v }
        /** The one that is working, or any. */
        fun status(): HoleStatus? = engines.map { it.status }.let { all -> all.firstOrNull { !it.resting } ?: all.firstOrNull() }
        fun peek(on: Boolean, frame: HoleFrame) { peeking = on; each { aim(poseFor(frame, on)) } }

        private fun name(c: Context) = ComponentName(c, HoleWallpaper::class.java)

        /** What [behindHome] said the last time: the first frame of the launcher cannot wait to ask. */
        @Volatile var home = false; private set
        fun look(c: Context): Boolean = behindHome(c).also { home = it }

        /** Whether what Android shows behind home is this. */
        fun behindHome(c: Context): Boolean = isOurs(c, WallpaperManager.FLAG_SYSTEM)
        fun onLock(c: Context): Boolean = if (Build.VERSION.SDK_INT >= 34) {
            val m = WallpaperManager.getInstance(c)
            // without one of its own, the lock screen shows the one of home
            isOurs(c, WallpaperManager.FLAG_LOCK) || behindHome(c) && runCatching { m.getWallpaperInfo(WallpaperManager.FLAG_LOCK) == null && m.getWallpaperId(WallpaperManager.FLAG_LOCK) < 0 }.getOrDefault(false)
        } else behindHome(c)
        private fun isOurs(c: Context, which: Int): Boolean = runCatching {
            val m = WallpaperManager.getInstance(c)
            (if (Build.VERSION.SDK_INT >= 34) m.getWallpaperInfo(which) else m.wallpaperInfo)?.component == name(c)
        }.getOrDefault(false)

        /** The screen of Android where the person sets it. If this phone does not have it, the list of all of them. */
        fun offers(c: Context): List<Intent> = listOf(
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, name(c)),
            Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER),
        )
    }
}
