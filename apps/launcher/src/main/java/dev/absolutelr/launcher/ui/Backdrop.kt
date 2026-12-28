package dev.absolutelr.launcher.ui

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.absolutelr.hole.HoleLook
import dev.absolutelr.hole.HoleStatus
import dev.absolutelr.hole.HoleView
import dev.absolutelr.hole.Pose
import dev.absolutelr.hole.Power
import dev.absolutelr.hole.Tone
import dev.absolutelr.hole.Traffic
import dev.absolutelr.launcher.HoleWallpaper
import dev.absolutelr.launcher.R
import dev.absolutelr.launcher.data.Backdrop
import dev.absolutelr.launcher.data.HoleFrame
import dev.absolutelr.launcher.data.HolePower
import dev.absolutelr.launcher.data.HoleTone
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.Visits

/**
 * What the rest of the launcher can say to the hole, whichever is behind: the one of this window, or the wallpaper of Android when it is ours ([wall]).
 * Without a hole on screen, everything here does nothing.
 */
@Stable
class HoleLink {
    internal var view: HoleView? = null
    internal var wall = false

    /** 0 = home, 1 = app box open. Written on every frame of the gesture: no composition involved. */
    fun depth(v: Float) { view?.depth = v; if (wall) HoleWallpaper.depth(v) }
    fun pulse(strength: Float = 0.5f) { view?.pulse(strength); if (wall) HoleWallpaper.each { pulse(strength) } }
    /** Somebody passes by, now. */
    fun invite() { view?.invite(); if (wall) HoleWallpaper.each { invite() } }
    fun status(): HoleStatus? = view?.status ?: if (wall) HoleWallpaper.status() else null
}

/**
 * Where the hole sits. In all of them, the bright side of the disk stays away from the names of the apps: they are read over the
 * shadow, or over the side of the disk that moves away and dims.
 */
internal fun poseFor(frame: HoleFrame, peek: Boolean = false): Pose {
    val p = when (frame) {
        // the framing of the film (2160 × 3840) across the whole width and from the top; what a taller screen adds goes below
        HoleFrame.FILM -> Pose(cx = 0.666f, cy = 0.0792f, shadow = 0.1791f, roll = 1.35f, elev = 0.15f, outer = 11f, gain = 0.90f, reach = 0.60f,
            under = true, moonX = 0.665f, moonY = 0.511f, moon = 0.0087f, low = true)
        // the place that it always had. Seen from below, as in the film: the white light falls to the lower right of the disk, away from the names
        HoleFrame.SIDE -> Pose(cx = 1f, cy = 0.525f, shadow = 0.200f, roll = 1.0f, elev = 0.13f, outer = 9.5f, gain = 0.58f, left = 0.62f, right = 0.22f, reach = 0.80f,
            under = true, moonX = 0.77f, moonY = 0.915f, moon = 0.0115f)
        HoleFrame.CENTER -> Pose(cx = 0.66f, cy = 0.585f, shadow = 0.118f, roll = 0.80f, elev = 0.13f, outer = 12f, gain = 0.58f, left = 0.35f, right = 0.15f, reach = 0.62f)
        HoleFrame.HORIZON -> Pose(cx = 0.56f, cy = 0.93f, shadow = 0.175f, roll = -0.16f, elev = 0.09f, outer = 10.5f, gain = 0.58f, left = 0.20f, reach = 0.50f)
    }
    // while it is being adjusted, the whole of it in the part of the screen that the settings leave free
    return if (peek) p.copy(cx = 0.5f, cy = 0.235f, shadow = 0.062f, left = 0f, right = 0f, moon = 0f, low = false, roll = p.roll.coerceIn(-0.4f, 0.4f), gain = 0.72f) else p
}

internal fun LauncherSettings.holeLook(calm: Boolean) = HoleLook(
    intensity = holeIntensity, pace = holeSpeed, autoSave = holeAutoSave, stars = holeStars, dust = holeDust, calm = calm,
    traffic = when (holeVisits) { Visits.NEVER -> Traffic.NONE; Visits.SOMETIMES -> Traffic.SOMETIMES; Visits.OFTEN -> Traffic.OFTEN },
    tone = when (holeTone) { HoleTone.ULTRAMARINE -> Tone.ULTRAMARINE; HoleTone.MARINE -> Tone.MARINE; HoleTone.SILVER -> Tone.SILVER },
    power = when (holePower) { HolePower.SMOOTH -> Power.SMOOTH; HolePower.BALANCED -> Power.BALANCED; HolePower.SAVER -> Power.SAVER; HolePower.STILL -> Power.STILL },
)

/** Behind everything: the hole, plain black, or nothing at all (the wallpaper of the phone shows through the window). */
@Composable
internal fun LauncherBackdrop(settings: LauncherSettings, link: HoleLink, peek: Boolean, hosted: Boolean = false) {
    if (hosted && settings.backdrop == Backdrop.HOLE) { HostedHole(settings, link, peek); return }
    when (settings.backdrop) {
        Backdrop.WALLPAPER -> Unit
        Backdrop.BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
        Backdrop.HOLE -> LiveHole(settings, link, peek)
    }
}

/** The hole is the wallpaper of Android and this window lets it through: one drawing for the lock screen and home, that never stops in between. */
@Composable
private fun HostedHole(settings: LauncherSettings, link: HoleLink, peek: Boolean) {
    // how it looks, it reads by itself from what is saved
    LaunchedEffect(settings.holeFrame, peek) { HoleWallpaper.peek(peek, settings.holeFrame) }
    DisposableEffect(link) {
        link.wall = true
        onDispose { link.wall = false; HoleWallpaper.depth(0f); HoleWallpaper.peek(false, settings.holeFrame) }
    }
}

@Composable
private fun LiveHole(settings: LauncherSettings, link: HoleLink, peek: Boolean) {
    var unsupported by remember { mutableStateOf(false) }
    if (unsupported) { HoleStill(); return }
    val calm = LocalMotion.current.reduced
    val look = remember(settings, calm) { settings.holeLook(calm) }
    val pose = remember(settings.holeFrame, peek) { poseFor(settings.holeFrame, peek) }
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { HoleView(context) { unsupported = true } }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize(), onRelease = { it.release() })
    LaunchedEffect(view, look) { view.dress(look) }
    LaunchedEffect(view, pose) { view.aim(pose) }
    DisposableEffect(view, owner) {
        link.view = view
        val watch = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) view.show(true) else if (e == Lifecycle.Event.ON_STOP) view.show(false)
        }
        owner.lifecycle.addObserver(watch) // tells the current state at once
        val memory = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) view.trim() }
            override fun onConfigurationChanged(c: Configuration) { }
            @Deprecated("Deprecated in Java") override fun onLowMemory() = view.trim()
        }
        context.registerComponentCallbacks(memory)
        onDispose {
            context.unregisterComponentCallbacks(memory)
            owner.lifecycle.removeObserver(watch)
            if (link.view === view) link.view = null
            view.release()
        }
    }
}

/** The same hole, already drawn: for phones that cannot draw it, and for previews. */
@Composable
internal fun HoleStill(modifier: Modifier = Modifier) = Image(
    painterResource(R.drawable.hole_still), null, modifier.fillMaxSize().background(Space.Void), contentScale = ContentScale.Crop,
)
