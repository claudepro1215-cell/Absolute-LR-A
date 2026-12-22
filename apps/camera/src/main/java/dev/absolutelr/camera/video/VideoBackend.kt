package dev.absolutelr.camera.video

import android.net.Uri
import dev.absolutelr.camera.store.VideoSize
import kotlinx.coroutines.flow.StateFlow

data class VideoState(
    val ready: Boolean = false,
    val recording: Boolean = false,
    val paused: Boolean = false,
    val ms: Long = 0,
    val bytes: Long = 0,
    val zoom: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val hasFlash: Boolean = false,
    /** What is really configured: "4K · 60 fps · HDR". */
    val label: String = "",
    /** The same in a few letters: "4K 60". */
    val short: String = "",
    /** Sizes that both the camera and the encoder of this phone can do. */
    val sizes: List<VideoSize> = emptyList(),
    /** Frame rates available for the current size. */
    val rates: List<Int> = emptyList(),
    val hdr: Boolean = false,
    val stabilization: Boolean = false,
    /** Frames per second that the camera is delivering, measured. */
    val measuredFps: Float? = null,
    val codec: String = "",
    /** The last recording, measured on the file. */
    val lastTake: String? = null,
    /** How the camera was asked for this mode, and what each way delivered. */
    val path: String? = null,
    val error: String? = null,
)

/** What the controls of the video mode need, whoever does the work. */
interface VideoBackend {
    val state: StateFlow<VideoState>
    /** (file, problem) when a recording ends. */
    var onSaved: (Uri?, String?) -> Unit
    fun setRotation(r: Int)
    fun setZoom(z: Float)
    fun setTorch(on: Boolean)
    fun setEv(stops: Float)
    /** ([u], [v]): point of the picture, 0..1. ([x], [y]): the same point in pixels of the view. [id]: which touch it is, for [follow]. */
    fun focusAt(u: Float, v: Float, x: Float, y: Float, hold: Boolean, id: Long)
    fun releaseFocus()
    /** The subject of touch [id] is now here. Only for who can move the focus with it. */
    fun follow(u: Float, v: Float, id: Long) = Unit
    /** There is a touched subject that [follow] can move. */
    val touching: Boolean get() = false
    fun toggleRecording(name: String)
    /** Ends the recording if there is one, keeping the file. */
    fun finish(why: String? = null)
    fun togglePause()
    fun stop()
}
