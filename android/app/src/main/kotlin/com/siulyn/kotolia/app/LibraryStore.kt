package com.siulyn.kotolia.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.siulyn.kotolia.R
import com.siulyn.kotolia.cloud.CloudFailure
import com.siulyn.kotolia.cloud.cloudMessage
import com.siulyn.kotolia.core.failureMessage
import com.siulyn.kotolia.cloud.CloudService
import com.siulyn.kotolia.cloud.cloudTransport
import com.siulyn.kotolia.core.CoreClient
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.TranslationBackend
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.localizedCoreMessage
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.downloads.PlaybackDownload
import com.siulyn.kotolia.downloads.VideoRequests
import com.siulyn.kotolia.downloads.prepareStream
import com.siulyn.kotolia.downloads.discardStreamFiles
import com.siulyn.kotolia.downloads.releasePlaybackDownload
import com.siulyn.kotolia.library.reconcileSeriesArtwork
import com.siulyn.kotolia.library.collectionId
import com.siulyn.kotolia.library.isEpisode
import com.siulyn.kotolia.models.PackDownload
import com.siulyn.kotolia.models.reconcileModels
import com.siulyn.kotolia.models.shareTranslationSettings
import com.siulyn.kotolia.models.autoTranslateCurrent
import com.siulyn.kotolia.shared.parsePlaybackSpeed
import com.siulyn.kotolia.playback.PlaybackClock
import com.siulyn.kotolia.subtitles.PlaybackCaptions
import com.siulyn.kotolia.subtitles.CaptionProgress
import com.siulyn.kotolia.subtitles.SubtitleSession
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject

internal class LibraryStore(val app: Application) : AndroidViewModel(app) {
    // On Android 12 and earlier the application context doesn't inherit the activity locale.
    val localizedContext get() = ContextCompat.getContextForLanguage(app)
    fun message(@androidx.annotation.StringRes id: Int) = localizedContext.getString(id)
    fun coreLabel(raw: String) = localizedCoreMessage(raw, ::message)
    val root = app.filesDir
    val prefs = app.getSharedPreferences("options", 0)
    val cloud = CloudService(app.getSharedPreferences("translation_service", 0), cloudTransport(app.packageName))
    var packDownload by mutableStateOf(prefs.getString("pausedPack", null)?.let {
        PackDownload(it, prefs.getLong("packTotal", 0), prefs.getLong("packBytes", 0), paused = true)
    })
    val downloadingPack get() = packDownload?.paused == false
    val translationDevices = TranslationBackend.options(app)
    val translationBackend: String
        get() = prefs.getString(TranslationBackend.key, null)?.takeIf { it in translationDevices }
            ?: translationDevices.keys.first()
    var state by mutableStateOf(JSONObject())
    var webAudio: com.siulyn.kotolia.browser.WebCapture? = null
    val webLive get() = selected?.optBoolean("webLive") == true
    var previousWebRun by mutableStateOf<String?>(null)
    val webCaptionSource get() = selected?.s("webCaptionSource").orEmpty()
    var openingCover by mutableStateOf<com.siulyn.kotolia.library.CoverOrigin?>(null)
    var selected by mutableStateOf<RowData?>(null)
    var copyOffer by mutableStateOf<Uri?>(null)
    val subtitles = SubtitleSession()
    val studio get() = subtitles.snapshot.view
    val timeline get() = subtitles.snapshot.timeline
    var note by mutableStateOf("")
    val tasks = TaskCoordinator()
    val taskRunning get() = tasks.busy
    val stopping get() = tasks.stopping
    var taskLabel: String by tasks::label
    val playbackTraffic = com.siulyn.kotolia.downloads.PlaybackTraffic()
    var streamCache by mutableStateOf<PlaybackDownload?>(null)
    val transfers = mutableStateListOf<PlaybackDownload>()
    @Volatile var pendingPlayback: String? = null
    val saving get() = transfers.firstOrNull { it.source == selected?.s("url") || (id.isNotEmpty() && it.mediaId == id) }
    val downloadPercent get() = saving?.percent ?: 0
    var videoLimit by mutableIntStateOf(prefs.getInt("videoLimit", 3).coerceIn(1, 6))
    var segmentLimit by mutableIntStateOf(prefs.getInt("segmentLimit", 6).coerceIn(1, 16))
    var globalRequestLimit by mutableIntStateOf(VideoRequests.valid(prefs.getInt("globalRequestLimit", VideoRequests.DEFAULT)))
        private set

    init { VideoRequests.shared.resize(globalRequestLimit) }

    fun changeRequestLimit(limit: Int) {
        globalRequestLimit = VideoRequests.valid(limit)
        VideoRequests.shared.resize(globalRequestLimit)
        prefs.edit().putInt("globalRequestLimit", globalRequestLimit).apply()
    }

    val canDownload get() = transfers.count { !it.completed && !it.queued } < videoLimit
    private var inferring by mutableStateOf(false)
    val captions = CaptionProgress()
    val captionActive get() = taskRunning && translationMedia == id && id.isNotEmpty()
    val studioRevision get() = subtitles.revision
    val sourceTracks get() = subtitles.sourceTracks
    val pictureCues get() = subtitles.pictureCues
    val pictureTrack get() = subtitles.pictureTrack
    val studioUpdating get() = subtitles.updating
    val canEditStudio get() = !studioUpdating && !taskRunning && studio.has("rows")
    val playbackCaptions = PlaybackCaptions()
    val autoOffer get() = playbackCaptions.offer
    val holdSpeed get() = prefs.getString("holdSpeed", null)?.let(::parsePlaybackSpeed) ?: 3f
    val playableMedia get() = media + state.list("streams")
    val playbackHistory get() = playableMedia.filter { it.optLong("playedOrder") > 0 }
        .sortedByDescending { it.optLong("playedOrder") }
    private val playback = PlaybackClock()
    fun recordPlayback(key: String) {
        if (key != id || !playback.recordOnce()) return
        change("played", "id" to key)
    }
    var generating by mutableStateOf(false)
        private set

    val autoTranslate get() = prefs.getBoolean("autoTranslate", true)
    private var following = false

    fun followPlayback(mediaId: String, playing: Boolean) = playbackCaptions.follow(this, mediaId, playing)

    fun resolveOffer(accept: Boolean) = playbackCaptions.resolve(this, accept)

    fun beginCaptions(bilingual: Boolean, follow: Boolean, generate: Boolean = false) {
        if (generate) subtitles.clearPictures()
        generating = generate
        playbackCaptions.clearOffer()
        captions.reset()
        translationMedia = id
        playbackCaptions.afterRecognition(!bilingual && autoTranslateCurrent, webLive)
        following = follow
    }

    val playbackMs get() = playback.position
    val playbackDuration get() = playback.duration
    var onWindowSeek: ((Long) -> Unit)? = null
    var onWindowReady: ((Long) -> Unit)? = null
    private var translationMedia by mutableStateOf("")
    val captionPosition get() = playback.captionPosition(studio.optLong("offset"))

    fun playbackPosition(mediaId: String, ms: Long, duration: Long) {
        if (mediaId != id) return
        val seek = playback.sample(ms, duration, android.os.SystemClock.elapsedRealtime())
        val position = captionPosition
        if (seek) onWindowSeek?.invoke(position)
        if (mediaId != translationMedia) return
        val priority = playback.priority(position, seek) ?: return
        launch {
            request("translationPosition", "session" to priority.session,
                "position" to position, "revision" to priority.revision)
        }
    }
    var listening by mutableStateOf(false)
    var progress: Float by tasks::progress
    // Migrate the original display labels once. New preferences never depend on the UI language.
    var appearance by mutableStateOf(when (val saved = prefs.getString("theme", "system")) {
        message(R.string.legacy_dark) -> "dark"
        message(R.string.legacy_light) -> "light"
        "dark", "light" -> saved
        else -> "system"
    }.also { if (it != prefs.getString("theme", "system")) prefs.edit().putString("theme", it).apply() })
    var tab by mutableIntStateOf(1)
    var libraryFolder by mutableStateOf("all")
    internal val remote = com.siulyn.kotolia.library.RemoteShelves(this)
    internal val pages = com.siulyn.kotolia.library.LibraryPages()
    var seriesArtwork by mutableStateOf(emptySet<String>())
    internal var checkedSeriesArtwork = false
    var coverRevision by mutableIntStateOf(0)
    val tabs = com.siulyn.kotolia.browser.BrowserTabs(prefs)
    val target
        get() = prefs.getString("target", "zh-CN")!!

    val translationPrompt: String
        get() = if (prefs.getBoolean("promptEnabled", false))
            prefs.getString("translationPrompt", state.s("faithfulPrompt")).orEmpty().trim()
        else ""

    val language
        get() = prefs.getString("language", "auto")!!

    val models
        get() = state.list("models")

    val media
        get() = state.list("media")

    val id
        get() = selected?.s("id").orEmpty()

    private val core = CoreClient(
        app, { key -> media.firstOrNull { it.s("id") == key }?.s("reference").orEmpty() },
        ::message,
    )

    init {
        shareTranslationSettings()
        File(root, "media").mkdirs()
        File(root, "incoming").mkdirs()
        launch {
            prefs.getString("transientPreview", null)?.let { key ->
                discardStreamFiles(key)
                if (prefs.getString("transientPreview", null) == key)
                    prefs.edit().remove("transientPreview").apply()
            }
            // A terminated player can leave its completed HLS cache behind.
            val old = prefs.getString("finishedPreview", null)
            if (old != null && runCatching { UUID.fromString(old).toString() }.getOrNull() == old) {
                withContext(Dispatchers.IO) { File(root, "incoming/$old.parts").deleteRecursively() }
                prefs.edit().remove("finishedPreview").apply()
            }
            reload()
            reconcileModels()
            request("migrate")
            reload()
        }
    }

    suspend fun request(op: String, vararg args: Pair<String, Any>) = core.request(op, *args)

    fun markInference(mediaId: String) {
        translationMedia = mediaId
        inferring = true
    }

    fun prepareTranslation(mediaId: String, session: String = UUID.randomUUID().toString()): Pair<String, Long> {
        translationMedia = mediaId
        return playback.follow(session, if (mediaId == id) captionPosition else 0L)
    }

    fun launch(work: suspend () -> Unit) =
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = when (e) {
                    is CloudFailure -> cloudMessage(e)
                    is com.siulyn.kotolia.library.ServerFailure -> message(com.siulyn.kotolia.library.serverError(e))
                    else -> failureMessage(e, ::message)
                }
            }
        }

    suspend fun reload() {
        val region = android.content.res.Resources.getSystem().configuration.locales[0].country
        state = request("state", "preferCN" to (region == "CN"))
        reconcileSeriesArtwork()
    }

    fun change(op: String, vararg args: Pair<String, Any>) = launch {
        request(op, *args)
        reload()
    }

    fun select(source: RowData) {
        pendingPlayback = null
        // Hand the same timeline to the native player without resetting the clock or subtitles.
        if (id.isNotEmpty() && id == source.s("id") && !webLive && !source.optBoolean("webLive") &&
            source.s("webCaptionSource").isEmpty() && selected?.optBoolean("browserMedia") != true &&
            (webCaptionSource.isNotEmpty() || selected?.s("kind") == "online_stream" || captionActive)) {
            selected = JSONObject(selected.toString()).put("position", playbackMs).apply {
                remove("webCaptionSource")
                if (source.s("preview").isNotEmpty()) {
                    put("preview", source.s("preview"))
                    remove("waitingForCache")
                }
            }
            return
        }
        if (id.isNotEmpty() && id != source.s("id")) {
            if (listening || following) cancel()
            releasePlaybackDownload()
        }
        cloud.cancel()
        val item = prepareStream(source)
        playbackCaptions.select(item.isEpisode && selected?.collectionId == item.collectionId)
        playback.select(item.optLong("position"), item.optLong("duration"))
        previousWebRun = null
        selected = item
        subtitles.reset()
        studioAction("studio")
    }

    fun close() {
        pendingPlayback = null
        webAudio?.end()
        webAudio = null
        streamCache?.worker?.cancel()
        streamCache = null
        cloud.cancel()
        releasePlaybackDownload()
        playbackCaptions.clearOffer()
        if (listening || following) cancel()
        openingCover = null
        selected = null
        subtitles.reset()
        launch { reload() }
    }

    fun chooseTrack(track: RowData) = subtitles.chooseTrack(this, track)

    fun studioAction(op: String, vararg args: Pair<String, Any>) = subtitles.update(this, core, op, *args)

    suspend fun refreshSubtitles(mediaId: String, confirmed: Boolean = false): RowData? =
        subtitles.refresh(this, core, mediaId, confirmed)

    fun perform(kind: LibraryTask, label: String, translating: Boolean = false, work: suspend () -> Unit) =
        runLibraryTask(kind, label, translating, { inferring }, work)

    fun cancel() {
        playbackCaptions.stop()
        stopLibraryTask()
    }

    fun finishCaptions() {
        inferring = false
        playback.stopFollowing()
        translationMedia = ""
        captions.reset()
        generating = false
        following = false
    }
}
