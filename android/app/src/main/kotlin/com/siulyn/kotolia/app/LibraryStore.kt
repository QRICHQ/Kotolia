package com.siulyn.kotolia.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.siulyn.kotolia.R
import com.siulyn.kotolia.cloud.CloudFailure
import com.siulyn.kotolia.cloud.cloudMessage
import com.siulyn.kotolia.core.failureMessage
import com.siulyn.kotolia.cloud.CloudService
import com.siulyn.kotolia.cloud.cloudTransport
import com.siulyn.kotolia.core.CoreClient
import com.siulyn.kotolia.core.SubtitleCommand
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.TranslationBackend
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.localizedCoreMessage
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.downloads.DownloadManager
import com.siulyn.kotolia.downloads.PlaybackDownload
import com.siulyn.kotolia.downloads.prepareStream
import com.siulyn.kotolia.downloads.cleanAbandonedPreviews
import com.siulyn.kotolia.downloads.releasePlaybackDownload
import com.siulyn.kotolia.library.reconcileSeriesArtwork
import com.siulyn.kotolia.library.collectionId
import com.siulyn.kotolia.library.isEpisode
import com.siulyn.kotolia.models.ModelManager
import com.siulyn.kotolia.models.pausedModelPack
import com.siulyn.kotolia.models.reconcileModels
import com.siulyn.kotolia.models.shareTranslationSettings
import com.siulyn.kotolia.models.autoTranslateCurrent
import com.siulyn.kotolia.playback.PlaybackClock
import com.siulyn.kotolia.core.MediaRecord
import com.siulyn.kotolia.subtitles.PlaybackCaptions
import com.siulyn.kotolia.subtitles.CaptionOperation
import com.siulyn.kotolia.subtitles.CaptionTask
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
    val preferences = AppPreferences(prefs)
    val cloud = CloudService(app.getSharedPreferences("translation_service", 0), cloudTransport(app.packageName))
    val modelManager = ModelManager(prefs.pausedModelPack())
    val packDownload get() = modelManager.download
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
        private set
    var copyOffer by mutableStateOf<Uri?>(null)
    val subtitles = SubtitleSession()
    val subtitleSnapshot get() = subtitles.snapshot
    val studio get() = subtitleSnapshot.view
    val timeline get() = subtitles.snapshot.timeline
    var note by mutableStateOf("")
    val tasks = TaskCoordinator()
    val taskRunning get() = tasks.busy
    val stopping get() = tasks.stopping
    var taskLabel: String by tasks::label
    val downloads = DownloadManager(prefs)
    val playbackTraffic get() = downloads.traffic
    val streamCache get() = downloads.preview
    val transfers get() = downloads.queue.transfers
    var pendingPlayback: String? by downloads::pendingPlayback
    val saving get() = downloads.queue.matching(selected?.s("url"), id)
    val downloadPercent get() = saving?.percent ?: 0
    val canDownload get() = downloads.queue.hasRoom(downloads.videoLimit)
    val captionTask = CaptionTask()
    val captions get() = captionTask.progress
    val captionActive get() = id.isNotEmpty() && captionTask.media == id && tasks.ownsSelection(id, studioRevision)
    val studioRevision get() = subtitles.revision
    val sourceTracks get() = subtitles.sourceTracks
    val pictureCues get() = subtitles.pictureCues
    val pictureTrack get() = subtitles.pictureTrack
    val studioUpdating get() = subtitles.updating
    val canEditStudio get() = !studioUpdating && !taskRunning && subtitleSnapshot.isLoaded
    val playbackCaptions = PlaybackCaptions()
    val autoOffer get() = playbackCaptions.offer
    val holdSpeed get() = preferences.holdSpeed
    val playableMedia get() = media + state.list("streams")
    val playbackHistory get() = MediaRecord.history(playableMedia)
    val selectedMedia get() = selected?.let(::MediaRecord)
    val subtitleVersion get() = subtitles.snapshot.version
    private val playback = PlaybackClock()
    fun recordPlayback(key: String) {
        if (key != id || !playback.recordOnce()) return
        change("played", "id" to key)
    }
    val generating get() = captionTask.generating

    private val following get() = captionTask.following

    fun followPlayback(mediaId: String, playing: Boolean) = playbackCaptions.follow(this, mediaId, playing)

    fun resolveOffer(accept: Boolean) = playbackCaptions.resolve(this, accept)

    fun beginCaptions(operation: CaptionOperation, follow: Boolean) {
        if (operation.generatesTimeline) subtitles.clearPictures()
        captionTask.begin(id, follow, operation.generatesTimeline)
        playbackCaptions.clearOffer()
        playbackCaptions.afterRecognition(operation.allowsAutoTranslation && autoTranslateCurrent, webLive)
    }

    val playbackMs get() = playback.position
    val playbackDuration get() = playback.duration
    val captionPosition get() = playback.captionPosition(subtitleSnapshot.offsetMs)

    fun playbackPosition(mediaId: String, ms: Long, duration: Long) {
        if (mediaId != id) return
        val seek = playback.sample(ms, duration, android.os.SystemClock.elapsedRealtime())
        val position = captionPosition
        if (!captionActive) return
        val attempt = captionTask.attempt
        if (seek && attempt != null && attempt.interrupt(position)) {
            attempt.connection.getAndSet(null)?.let { active ->
                launch { withContext(Dispatchers.IO) { active.disconnect() } }
            }
            launch { request("interruptWindow", "session" to attempt.token) }
        }
        val priority = playback.priority(position, seek) ?: return
        launch {
            request("translationPosition", "session" to priority.session,
                "position" to position, "revision" to priority.revision)
        }
    }
    val listening get() = captionTask.listening
    var progress: Float by tasks::progress
    var appearance by mutableStateOf(preferences.appearance(message(R.string.legacy_dark), message(R.string.legacy_light)))
    var tab by mutableIntStateOf(1)
    var libraryFolder by mutableStateOf("all")
    internal val remote = com.siulyn.kotolia.library.RemoteShelves(this)
    internal val pages = com.siulyn.kotolia.library.LibraryPages()
    var seriesArtwork by mutableStateOf(emptySet<String>())
    internal var checkedSeriesArtwork = false
    var coverRevision by mutableIntStateOf(0)
    val tabs = com.siulyn.kotolia.browser.BrowserTabs(prefs)
    val target get() = preferences.target
    val translationPrompt get() = preferences.prompt(state.s("faithfulPrompt"))
    val language get() = preferences.language

    val models
        get() = state.list("models")

    val media
        get() = state.list("media")

    val id
        get() = selected?.s("id").orEmpty()

    private val core = CoreClient(
        app, { key -> media.firstOrNull { it.s("id") == key }?.s("reference").orEmpty() },
        ::message, { target },
    )

    init {
        shareTranslationSettings()
        File(root, "media").mkdirs()
        File(root, "incoming").mkdirs()
        launch {
            cleanAbandonedPreviews()
            reload()
            reconcileModels()
            request("migrate")
            reload()
        }
    }

    suspend fun request(op: String, vararg args: Pair<String, Any>) = core.request(op, *args)

    fun prepareTranslation(mediaId: String, session: String = UUID.randomUUID().toString()): Pair<String, Long> {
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

    fun attachPreview(session: PlaybackDownload) {
        val media = selectedMedia ?: return
        if (media.cacheToken == session.token) selected = session.withPreview(media.row)
    }

    fun finishCacheWait(token: String) {
        selectedMedia?.finishingWait(token)?.let { selected = it }
    }

    // A failed transfer can outlive its selection. Each resource has its own owner.
    fun detachPreview(session: PlaybackDownload) {
        if (pendingPlayback == session.token) pendingPlayback = null
        finishCacheWait(session.token)
        selectedMedia?.detachingPreview(session.endpoint, playbackMs)?.let { selected = it }
    }

    fun select(source: RowData) {
        pendingPlayback = null
        val next = MediaRecord(source)
        if (next.continuesTimeline(selectedMedia, captionActive)) {
            // Keep the playback clock and subtitle session alive during the handoff.
            selected = JSONObject(selected.toString()).put("position", playbackMs).apply {
                remove("webCaptionSource")
                if (next.preview.isNotEmpty()) {
                    put("preview", next.preview)
                    remove("waitingForCache")
                }
            }
            return
        }
        if (id.isNotEmpty() && id != next.id) {
            if (listening || following) cancel()
            releasePlaybackDownload()
        }
        cloud.cancel()
        val item = prepareStream(next)
        playbackCaptions.select(item.isEpisode && selected?.collectionId == item.collectionId)
        playback.select(item.optLong("position"), item.optLong("duration"))
        previousWebRun = null
        selected = item
        subtitles.reset()
        loadSubtitleSnapshot()
    }

    fun close() {
        pendingPlayback = null
        webAudio?.end()
        webAudio = null
        downloads.discardPreview()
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

    fun loadSubtitleSnapshot() = applySubtitle(SubtitleCommand.Load)

    fun selectSubtitleVersion(run: String, translation: String? = null) =
        applySubtitle(SubtitleCommand.Select(run, translation))

    fun applySubtitle(command: SubtitleCommand) = subtitles.update(this, core, command)

    suspend fun refreshSubtitles(mediaId: String, confirmed: Boolean = false): RowData? {
        if (!tasks.ownsSelection(mediaId, studioRevision)) return null
        return subtitles.refresh(this, core, mediaId, confirmed)
    }

    fun perform(kind: LibraryTask, label: String, translating: Boolean = false, work: suspend () -> Unit) =
        runLibraryTask(kind, label, translating, { captionTask.inferring }, work)

    fun cancel() {
        playbackCaptions.stop()
        stopLibraryTask()
    }

    fun finishCaptions() {
        playback.stopFollowing()
        captionTask.finish()
    }
}
