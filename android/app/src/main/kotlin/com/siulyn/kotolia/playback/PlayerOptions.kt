package com.siulyn.kotolia.playback

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.edit
import com.siulyn.kotolia.app.LibraryStore

internal enum class ScreenDirection { System, Video, Landscape, Portrait }
internal enum class VideoFit { Fit, Fill, Stretch, Widescreen, Standard }

/** Playback-only overrides are scoped to this media. Hold speed, caption size and placement are preferences. */
@Stable
internal class PlayerOptions(private val prefs: SharedPreferences, hold: Float) {
    var texture = java.lang.ref.WeakReference<android.view.TextureView>(null)
    var fullscreen by mutableStateOf(false)
    var rotationLocked by mutableStateOf(false)
    var drawer by mutableStateOf(false)
    var adjusting by mutableStateOf(false)
    var fit by mutableStateOf(VideoFit.Fit)
    var zoom by mutableFloatStateOf(1f)
    var speed by mutableFloatStateOf(1f)
    var muted by mutableStateOf(false)
    private val defaultDirection get() = if (prefs.getBoolean("autoRotateFullscreen", false))
        ScreenDirection.Video else ScreenDirection.System
    var direction by mutableStateOf(defaultDirection)
    fun chooseDirection(choice: ScreenDirection) {
        direction = choice
        if (choice == ScreenDirection.Video || choice == ScreenDirection.System) {
            prefs.edit { putBoolean("autoRotateFullscreen", choice == ScreenDirection.Video) }
        }
    }

    var priorOrientation: Int? = null
    var rotationAvailable by mutableStateOf(false)
    var directionMenu by mutableStateOf(false)
    val swipeToSeek = prefs.getBoolean("swipeToSeek", true)
    var mode by mutableStateOf(prefs.getString("subtitleMode", "bilingual") ?: "bilingual")
        private set
    var lastMode by mutableStateOf(mode)
        private set
    var font by mutableIntStateOf(prefs.getString("font", null)?.toIntOrNull()?.coerceIn(12, 32) ?: 16)
        private set
    var holdSpeed by mutableFloatStateOf(hold)
        private set
    var box by mutableStateOf(SubtitleBox().let {
        SubtitleBox(
            prefs.getFloat("captionX", it.x), prefs.getFloat("captionY", it.y),
            prefs.getFloat("captionWidth", it.width), prefs.getFloat("captionHeight", it.height),
        ).constrained(0f, 0f)
    })

    fun display(value: String) {
        if (mode != "hidden") lastMode = mode
        mode = value
    }

    fun toggleCaptions() = display(if (mode == "hidden") lastMode else "hidden")

    fun chooseHoldSpeed(value: Float) {
        holdSpeed = value
        prefs.edit { putString("holdSpeed", value.toString()) }
    }

    fun chooseFont(value: Int) {
        font = value
        prefs.edit { putString("font", value.toString()) }
    }

    fun adjustBox() {
        drawer = false
        fullscreen = true
        if (mode == "hidden") toggleCaptions()
        adjusting = true
    }

    fun saveBox() {
        prefs.edit {
            putFloat("captionX", box.x)
            putFloat("captionY", box.y)
            putFloat("captionWidth", box.width)
            putFloat("captionHeight", box.height)
        }
    }

    fun lockBox() {
        saveBox()
        adjusting = false
    }

    fun exitFullscreen() {
        priorOrientation = null
        direction = defaultDirection
        directionMenu = false
        rotationLocked = false
        fullscreen = false
    }
}

@Composable
internal fun rememberPlayerOptions(store: LibraryStore): PlayerOptions =
    rememberSaveable(saver = listSaver(
        save = { options: PlayerOptions ->
            with(options) { listOf(fullscreen, rotationLocked, fit.name, zoom, speed, muted, mode, lastMode, direction.name) }
        },
        restore = { saved ->
            PlayerOptions(store.prefs, store.holdSpeed).apply {
                fullscreen = saved[0] as Boolean
                rotationLocked = saved[1] as Boolean
                fit = VideoFit.valueOf(saved[2] as String)
                zoom = saved[3] as Float
                speed = saved[4] as Float
                muted = saved[5] as Boolean
                display(saved[7] as String)
                display(saved[6] as String)
                saved.getOrNull(8)?.let { direction = ScreenDirection.valueOf(it as String) }
            }
        },
    )) { PlayerOptions(store.prefs, store.holdSpeed) }
