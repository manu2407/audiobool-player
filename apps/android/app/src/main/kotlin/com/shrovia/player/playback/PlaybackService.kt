package com.shrovia.player.playback

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.shrovia.player.MainActivity
import com.shrovia.player.R
import com.shrovia.player.ShroviaApp
import com.shrovia.player.kestrel.KestrelPlayheadMath
import com.shrovia.player.kestrel.KestrelPlugin
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var foregroundObserver: DefaultLifecycleObserver? = null
    private var recoveryWakeLock: PowerManager.WakeLock? = null
    private var progressMonitorJob: Job? = null
    private var stallWatchdogJob: Job? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    // Survives service onDestroy briefly so async SQLite resume flushes finish without blocking Main.
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val buttonRouter = MediaButtonRouter(::executeAction)
    private val supervisor = PlaybackRecoveryStateMachine()

    @Volatile
    private var isAppInForeground = false

    @Volatile
    private var lastBgPersistElapsedMs = 0L

    @Volatile
    private var hwOffloadingActive = false

    @Volatile
    private var sleepingForOffload = false

    @Volatile
    private var pendingTunnelRecovery = false

    @Volatile
    private var longTailRecoveryAttempts = 0

    @Volatile
    private var recoveryItemIndex = 0

    @Volatile
    private var recoveryPosMs = 0L

    @Volatile
    private var rangeRetryCount = 0

    @Volatile
    private var lastStallRecoveryAtMs = 0L

    @Volatile
    private var lastProgressSignature = ""

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // Must be installed before the session is created: the notification
        // manager captures the provider on first use, and swapping the field
        // afterwards has no effect on the already-built manager.
        setMediaNotificationProvider(
            BookNotificationProvider(this, listOf(rewindButton(), forwardButton()))
        )
        val app = application as ShroviaApp
        val cacheManager = app.chapterCacheManager
        val dataSourceFactory = cacheManager.buildPlaybackDataSourceFactory()
        val extractorsFactory = DefaultExtractorsFactory()
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val loadErrorPolicy = AdaptiveLoadErrorPolicy(
            onUpstreamIoFailure = { failedUri, isRouteFailure ->
                cacheManager.notifyUpstreamIoFailure(failedUri, isRouteFailure)
            }
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(loadErrorPolicy)
        val loadControl = AdaptiveAudioLoadControl()
        StreamingDiagnostics.updateServiceForeground(true)
        StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
        StreamingDiagnostics.recordEvent(DiagnosticCategory.LIFECYCLE, "PlaybackService created")

        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                StreamingDiagnostics.updateServiceForeground(false)
                StreamingDiagnostics.recordEvent(
                    DiagnosticCategory.ERROR,
                    "ForegroundServiceStartNotAllowedException",
                    "Android 12+ blocked background start; waiting for foreground or notification"
                )
            }
        })

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        recoveryWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shrovia:recovery")
            ?.apply { setReferenceCounted(false) }

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setPriorityTaskManager(cacheManager.priorityTaskManager)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        AudioEngine.onPlayerReady(player)
        PlayerRef.player = player

        val playerHandler = Handler(player.applicationLooper)
        fun runOnPlayerLooper(block: () -> Unit) {
            if (Looper.myLooper() == player.applicationLooper) {
                block()
            } else {
                playerHandler.post(block)
            }
        }

        fun publishOffloadSnapshot(eval: OffloadEvaluation) {
            PlayerRef.updateOffloadSnapshot(
                OffloadSnapshot(
                    userEnabled = userOffloadPreference,
                    policyAllowsOffload = eval.allowOffload,
                    isOffloadedPlayback = hwOffloadingActive && eval.allowOffload,
                    isSleepingForOffload = sleepingForOffload,
                    bypassReason = eval.bypassReason
                )
            )
        }

        fun setOffloadDisabledNow() {
            runOnPlayerLooper {
                val cur = player.trackSelectionParameters.audioOffloadPreferences
                if (cur.audioOffloadMode != AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setAudioOffloadPreferences(
                            AudioOffloadPreferences.Builder()
                                .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                                .build()
                        )
                        .build()
                }
            }
        }

        // syncEffectsToPlayer() calls back into refreshOffloadPolicy; without this guard
        // an active EQ/loudness/bass boost creates infinite mutual recursion and a
        // StackOverflowError on launch (observed on devices with effects enabled).
        val offloadRefreshInProgress = java.util.concurrent.atomic.AtomicBoolean(false)

        fun applyOffloadPolicy() {
            runOnPlayerLooper {
                // Re-entrant call from syncEffectsToPlayer(): the outer evaluation already
                // disabled offload before effects were attached, so nothing left to do.
                if (!offloadRefreshInProgress.compareAndSet(false, true)) return@runOnPlayerLooper
                try {
                    val eval = OffloadPolicyEvaluator.evaluate(
                        userEnabled = userOffloadPreference,
                        speed = player.playbackParameters.speed,
                        skipSilence = player.skipSilenceEnabled,
                        hasActiveEffects = AudioEngine.hasActiveEffects()
                    )
                    if (eval.allowOffload) {
                        // Trap 4 order: tear down all AudioEffects BEFORE enabling offload mode.
                        AudioEngine.releaseEffectsForOffload()
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setAudioOffloadPreferences(
                                AudioOffloadPreferences.Builder()
                                    .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                                    .setIsGaplessSupportRequired(false)
                                    .setIsSpeedChangeSupportRequired(false)
                                    .build()
                            )
                            .build()
                    } else {
                        // Trap 4 order: disable offload FIRST, then re-attach AudioEffects if needed.
                        setOffloadDisabledNow()
                        if (AudioEngine.hasActiveEffects()) {
                            AudioEngine.syncEffectsToPlayer()
                        }
                    }
                    publishOffloadSnapshot(eval)
                } finally {
                    offloadRefreshInProgress.set(false)
                }
            }
        }

        fun syncCacheTargetForMediaItem(mediaItem: MediaItem?) {
            val uriStr = mediaItem?.localConfiguration?.uri?.toString()
            val extras = mediaItem?.mediaMetadata?.extras
            val explicitBookId = extras?.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
            val parsedFromUri = uriStr?.let { parseBookAndTrack(it) }
            val bookId = explicitBookId ?: parsedFromUri?.first?.let { "kestrel-$it" }
            val trackIdx = extras?.getInt(EXTRA_TRACK_INDEX, parsedFromUri?.second ?: 0)
                ?: parsedFromUri?.second
                ?: 0
            val isStreaming = KestrelPlugin.isStreamingUri(uriStr)

            val desiredWakeMode = if (isStreaming) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL
            player.setWakeMode(desiredWakeMode)
            StreamingDiagnostics.updateWakeMode(if (isStreaming) "NETWORK" else "LOCAL")

            if (!isStreaming || bookId == null || !bookId.startsWith("kestrel-")) {
                cacheManager.updateActiveStreamTarget(null, 0, null, 0L, 128L, player.playbackParameters.speed)
                NetworkSpeedometer.configureStream(isLocalFile = true, bitrateKbps = 128L, speed = player.playbackParameters.speed)
                return
            }

            val cachedMeta = app.repository.getCachedTrackMetaSync(bookId, trackIdx)
            val contentEtag = extras?.getString(EXTRA_CONTENT_ETAG)?.takeIf { it.isNotBlank() }
                ?: cachedMeta?.contentEtag
            val fileSize = extras?.getLong(EXTRA_FILE_SIZE_BYTES, 0L)?.takeIf { it > 0L }
                ?: cachedMeta?.sizeBytes
                ?: 0L
            val bitrateKbps = extras?.getLong(EXTRA_BITRATE_KBPS, 128L)?.takeIf { it > 0L } ?: 128L
            val trackDurationMs = extras?.getLong(EXTRA_TRACK_DURATION_MS, 0L)?.takeIf { it > 0L }
                ?: cachedMeta?.durationSec?.times(1000L)?.takeIf { it > 0L }
                ?: player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                ?: 0L
            val trackFormat = cachedMeta?.format?.takeIf { it.isNotBlank() } ?: "m4b"

            cacheManager.updateActiveStreamTarget(
                bookId = bookId,
                trackIndex = trackIdx,
                contentEtag = contentEtag,
                fileSizeBytes = fileSize,
                bitrateKbps = bitrateKbps,
                speed = player.playbackParameters.speed,
                durationMs = trackDurationMs,
                format = trackFormat,
                bookTitle = mediaItem?.mediaMetadata?.title?.toString().orEmpty()
            )
            NetworkSpeedometer.configureStream(
                isLocalFile = false,
                bitrateKbps = bitrateKbps,
                speed = player.playbackParameters.speed
            )
            StreamingDiagnostics.updateActiveEndpoint(app.repository.getEffectiveKestrelEndpoint(null))
        }

        fun persistPositionFallback(item: MediaItem?, posMs: Long, itemIndex: Int) {
            // VM flush only counts when it actually saved the active book;
            // otherwise fall through and persist from this item's extras on IO.
            if (PlayerRef.onFlushPositionSync?.invoke() == true) {
                return
            }
            val extras = item?.mediaMetadata?.extras ?: return
            val bookId = extras.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() } ?: return
            val totalDurMs = extras.getLong(EXTRA_BOOK_DURATION_MS, 0L)
            val realId = bookId.removePrefix("kestrel-")
            val playerDurMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            persistScope.launch {
                val cachedTracks = buildList {
                    var idx = 0
                    while (true) {
                        val t = app.repository.getCachedTrackMetaSync(realId, idx) ?: break
                        add(t)
                        idx++
                    }
                }
                val globalPos = if (cachedTracks.size > 1 && itemIndex in cachedTracks.indices) {
                    KestrelPlayheadMath.getAccumulatedMs(cachedTracks, itemIndex) + posMs.coerceAtLeast(0L)
                } else {
                    posMs.coerceAtLeast(0L)
                }
                val effectiveDur = totalDurMs.takeIf { it > 0L }
                    ?: KestrelPlayheadMath.getTotalDurationMs(cachedTracks).takeIf { it > 0L }
                    ?: playerDurMs
                if (globalPos > 0L) {
                    app.repository.savePlaybackStateBlocking(bookId, globalPos, effectiveDur)
                }
            }
        }

        fun triggerNextTrackPrewarmIfEligible() {
            val curIdx = player.currentMediaItemIndex
            val curItem = player.currentMediaItem ?: return
            val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                ?: curItem.mediaMetadata.extras?.getLong(EXTRA_TRACK_DURATION_MS, 0L)?.takeIf { it > 0L }
                ?: 0L
            val pos = player.currentPosition.coerceAtLeast(0L)
            StreamingDiagnostics.updatePlayerState(
                playbackState = player.playbackState,
                playWhenReady = player.playWhenReady,
                isPlaying = player.isPlaying,
                suppressionReason = player.playbackSuppressionReason,
                positionMs = pos,
                bufferedPositionMs = player.bufferedPosition,
                endpoint = app.repository.getEffectiveKestrelEndpoint(null)
            )

            val nextIdx = curIdx + 1
            var nextTrackIdx: Int? = null
            var nextEtag: String? = null
            var nextSize = 0L
            if (dur > 0L && pos * 2L >= dur && nextIdx < player.mediaItemCount) {
                val nextItem = player.getMediaItemAt(nextIdx)
                val nextUri = nextItem.localConfiguration?.uri?.toString()
                if (KestrelPlugin.isStreamingUri(nextUri)) {
                    val nextExtras = nextItem.mediaMetadata.extras
                    val nextBookId = nextExtras?.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
                    if (nextBookId != null) {
                        val candidateTrackIdx = nextExtras.getInt(EXTRA_TRACK_INDEX, nextIdx)
                        val cachedNext = app.repository.getCachedTrackMetaSync(nextBookId, candidateTrackIdx)
                        nextTrackIdx = candidateTrackIdx
                        nextEtag = nextExtras.getString(EXTRA_CONTENT_ETAG)?.takeIf { it.isNotBlank() }
                            ?: cachedNext?.contentEtag
                        nextSize = nextExtras.getLong(EXTRA_FILE_SIZE_BYTES, 0L).takeIf { it > 0L }
                            ?: cachedNext?.sizeBytes
                            ?: 0L
                    }
                }
            }

            cacheManager.onActiveTrackProgress(
                positionMs = pos,
                durationMs = dur,
                nextTrackIndex = nextTrackIdx,
                nextTrackEtag = nextEtag,
                nextTrackSizeBytes = nextSize
            )

            // When UI / PlayerController is closed, PlaybackService handles periodic checkpoints itself.
            if (!PlayerRef.vmHasCurrentBook && player.isPlaying) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastBgPersistElapsedMs >= 15_000L) {
                    lastBgPersistElapsedMs = nowElapsed
                    persistPositionFallback(curItem, pos, curIdx)
                }
            }
        }

        fun startProgressMonitor() {
            if (progressMonitorJob?.isActive == true) return
            progressMonitorJob = serviceScope.launch {
                while (isActive && player.isPlaying) {
                    triggerNextTrackPrewarmIfEligible()
                    delay(2_000L)
                }
            }
        }

        fun stopProgressMonitor() {
            progressMonitorJob?.cancel()
            progressMonitorJob = null
        }

        fun acquireRecoveryWakeLockIfNeeded() {
            try {
                if (recoveryWakeLock?.isHeld == false) {
                    recoveryWakeLock?.acquire(RECOVERY_WAKE_LOCK_TIMEOUT_MS)
                }
            } catch (_: SecurityException) {}
        }

        fun releaseRecoveryWakeLock() {
            try {
                if (recoveryWakeLock?.isHeld == true) recoveryWakeLock?.release()
            } catch (_: Exception) {}
        }

        fun attemptDirectRecovery(rewindMs: Long = 2_000L) {
            runOnPlayerLooper {
                if (player.mediaItemCount == 0 || !supervisor.userIntentToPlay) return@runOnPlayerLooper
                val targetIdx = if (pendingTunnelRecovery) recoveryItemIndex else player.currentMediaItemIndex
                val rawPos = if (pendingTunnelRecovery) recoveryPosMs else player.currentPosition.coerceAtLeast(0L)
                val targetPos = if (rawPos > rewindMs) rawPos - rewindMs else rawPos
                pendingTunnelRecovery = false
                PlayerRef.setRecoveryBanner(null)
                cancelLongTailRecoveryAlarm()
                loadErrorPolicy.resetRetryWindow()
                // Do NOT invalidate the just-recovered route before prepare() — that would force an extra race.
                player.seekTo(targetIdx.coerceIn(0, player.mediaItemCount - 1), targetPos.coerceAtLeast(0L))
                player.prepare()
                player.play()
            }
        }

        PlayerRef.onDisableOffloadBeforeChange = ::setOffloadDisabledNow
        PlayerRef.onRefreshOffloadPolicy = ::applyOffloadPolicy
        PlayerRef.onCancelPrefetch = { cacheManager.cancelPrefetch() }
        PlayerRef.onRecoverPlayback = {
            supervisor.onPlayRequested(SystemClock.elapsedRealtime())
            StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
            attemptDirectRecovery(rewindMs = 3_000L)
        }

        app.repository.onRouteRecoveredListener = {
            cacheManager.onNetworkRestored()
            if (supervisor.shouldAutoResumeOnRecovery() || pendingTunnelRecovery) {
                attemptDirectRecovery(rewindMs = 2_000L)
            }
        }
        app.repository.onConnectivitySignalListener = {
            cacheManager.onNetworkRestored()
            if (supervisor.shouldAutoResumeOnRecovery() || pendingTunnelRecovery) {
                app.repository.triggerAsyncKestrelReprobe("connectivity_signal")
            }
        }

        val fgObserver = object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isAppInForeground = true
                app.repository.setScreenInteractive(true)
                if (supervisor.shouldAutoResumeOnRecovery() || pendingTunnelRecovery) {
                    app.repository.triggerAsyncKestrelReprobe("app_foreground")
                    attemptDirectRecovery(rewindMs = 2_000L)
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                isAppInForeground = false
            }
        }
        foregroundObserver = fgObserver
        ProcessLifecycleOwner.get().lifecycle.addObserver(fgObserver)

        player.addAudioOffloadListener(object : ExoPlayer.AudioOffloadListener {
            override fun onOffloadedPlayback(isOffloadedPlayback: Boolean) {
                hwOffloadingActive = isOffloadedPlayback
                val eval = OffloadPolicyEvaluator.evaluate(
                    userOffloadPreference,
                    player.playbackParameters.speed,
                    player.skipSilenceEnabled,
                    AudioEngine.hasActiveEffects()
                )
                publishOffloadSnapshot(eval)
            }

            override fun onSleepingForOffloadChanged(isSleepingForOffload: Boolean) {
                sleepingForOffload = isSleepingForOffload
                if (!isSleepingForOffload && player.isPlaying) {
                    triggerNextTrackPrewarmIfEligible()
                }
                val eval = OffloadPolicyEvaluator.evaluate(
                    userOffloadPreference,
                    player.playbackParameters.speed,
                    player.skipSilenceEnabled,
                    AudioEngine.hasActiveEffects()
                )
                publishOffloadSnapshot(eval)
            }
        })

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                cacheManager.updatePlaybackState(isPlaying, player.playbackParameters.speed)
                if (isPlaying) {
                    syncCacheTargetForMediaItem(player.currentMediaItem)
                    startProgressMonitor()
                } else {
                    stopProgressMonitor()
                    persistPositionFallback(
                        player.currentMediaItem,
                        player.currentPosition.coerceAtLeast(0L),
                        player.currentMediaItemIndex
                    )
                }
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                cacheManager.cancelPrefetch()
                loadErrorPolicy.resetRetryWindow()
                rangeRetryCount = 0
                pendingTunnelRecovery = false
                supervisor.onMediaItemChanged(newIntentToPlay = player.playWhenReady)
                StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                PlayerRef.setRecoveryBanner(null)
                // syncCacheTargetForMediaItem applies WAKE_MODE_NETWORK for streams vs WAKE_MODE_LOCAL for local files.
                syncCacheTargetForMediaItem(mediaItem)
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    persistPositionFallback(mediaItem, 0L, player.currentMediaItemIndex)
                }
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    supervisor.onPlayRequested(SystemClock.elapsedRealtime())
                } else {
                    when (reason) {
                        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY,
                        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> {
                            supervisor.onBecomingNoisyOrFocusLoss()
                            pendingTunnelRecovery = false
                            cancelLongTailRecoveryAlarm()
                            releaseRecoveryWakeLock()
                            PlayerRef.setRecoveryBanner(null)
                        }
                        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> {
                            supervisor.onUserPausedOrStopped(ended = true)
                            pendingTunnelRecovery = false
                            cancelLongTailRecoveryAlarm()
                            releaseRecoveryWakeLock()
                        }
                        else -> {
                            supervisor.onUserPausedOrStopped(ended = false)
                            pendingTunnelRecovery = false
                            cancelLongTailRecoveryAlarm()
                            releaseRecoveryWakeLock()
                            PlayerRef.setRecoveryBanner(null)
                        }
                    }
                }
                StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                StreamingDiagnostics.updatePlayerState(
                    playbackState = playbackState,
                    playWhenReady = player.playWhenReady,
                    isPlaying = player.isPlaying,
                    suppressionReason = player.playbackSuppressionReason,
                    positionMs = player.currentPosition,
                    bufferedPositionMs = player.bufferedPosition,
                    endpoint = app.repository.getEffectiveKestrelEndpoint(null)
                )
                if (playbackState == Player.STATE_READY) {
                    pendingTunnelRecovery = false
                    rangeRetryCount = 0
                    loadErrorPolicy.resetRetryWindow()
                    supervisor.onPlayingReady()
                    StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                    cancelLongTailRecoveryAlarm()
                    releaseRecoveryWakeLock()
                    stallWatchdogJob?.cancel()
                    stallWatchdogJob = null
                    StreamingDiagnostics.updateServiceForeground(true)
                    PlayerRef.setRecoveryBanner(null)
                    cacheManager.onPlaybackReadyResume()
                    if (player.isPlaying) startProgressMonitor()
                } else if (playbackState == Player.STATE_BUFFERING && player.playWhenReady) {
                    StreamingDiagnostics.updateServiceForeground(true)
                    cacheManager.onPlaybackBufferingPreempt(
                        "STATE_BUFFERING at ${player.currentPosition.coerceAtLeast(0L) / 1000L}s"
                    )
                    val curItem = player.currentMediaItem
                    if (KestrelPlugin.isStreamingUri(curItem?.localConfiguration?.uri?.toString())) {
                        val sig = "${player.currentMediaItemIndex}:${player.currentPosition}:${player.bufferedPosition}"
                        if (sig != lastProgressSignature || stallWatchdogJob?.isActive != true) {
                            lastProgressSignature = sig
                            stallWatchdogJob?.cancel()
                            stallWatchdogJob = serviceScope.launch {
                                delay(25_000L)
                                val nowSig = "${player.currentMediaItemIndex}:${player.currentPosition}:${player.bufferedPosition}"
                                val nowMs = SystemClock.elapsedRealtime()
                                // Do not interrupt AdaptiveLoadErrorPolicy while it is already in RECONNECTING backoff.
                                if (player.playWhenReady &&
                                    supervisor.userIntentToPlay &&
                                    supervisor.state != SupervisorState.RECONNECTING &&
                                    player.playbackState == Player.STATE_BUFFERING &&
                                    nowSig == lastProgressSignature &&
                                    nowMs - lastStallRecoveryAtMs >= 45_000L
                                ) {
                                    lastStallRecoveryAtMs = nowMs
                                    attemptDirectRecovery(rewindMs = 3_000L)
                                }
                            }
                        }
                    }
                } else {
                    stallWatchdogJob?.cancel()
                    stallWatchdogJob = null
                    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                        if (playbackState == Player.STATE_IDLE) {
                            // Media3 1.3.0 cancels notification & demotes FGS in STATE_IDLE.
                            StreamingDiagnostics.updateServiceForeground(false)
                        }
                        cacheManager.cancelPrefetch()
                        stopProgressMonitor()
                        if (playbackState == Player.STATE_ENDED) {
                            supervisor.onUserPausedOrStopped(ended = true)
                            StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                            cancelLongTailRecoveryAlarm()
                            releaseRecoveryWakeLock()
                            val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                                ?: player.currentPosition.coerceAtLeast(0L)
                            persistPositionFallback(
                                player.currentMediaItem,
                                dur,
                                player.currentMediaItemIndex
                            )
                        }
                    }
                }
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                cacheManager.updatePlaybackState(player.isPlaying, playbackParameters.speed)
                applyOffloadPolicy()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    cacheManager.cancelPrefetch()
                    stallWatchdogJob?.cancel()
                    stallWatchdogJob = null
                }
                com.shrovia.player.widget.ShroviaWidgetProvider.triggerUpdate(this@PlaybackService)
            }

            override fun onPlayerError(error: PlaybackException) {
                stopProgressMonitor()
                stallWatchdogJob?.cancel()
                stallWatchdogJob = null
                val curItem = player.currentMediaItem
                val curUri = curItem?.localConfiguration?.uri?.toString()
                val curIdx = player.currentMediaItemIndex.coerceAtLeast(0)
                val preservedPos = player.currentPosition.takeIf { it > 0L } ?: 0L
                val classified = StreamingErrorPolicy.classify(error, curUri)

                // Unified 416 / If-Range 200 OK path: refresh metadata + evict stale spans and re-align once.
                if (classified.isRangeError && rangeRetryCount < 2) {
                    rangeRetryCount++
                    PlayerRef.setRecoveryBanner(classified.userMessage)
                    val extras = curItem?.mediaMetadata?.extras
                    val bookId = extras?.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
                        ?: curUri?.let { parseBookAndTrack(it)?.first?.let { id -> "kestrel-$id" } }
                    val trackIdx = extras?.getInt(EXTRA_TRACK_INDEX, curIdx) ?: curIdx
                    val oldEtag = extras?.getString(EXTRA_CONTENT_ETAG)
                        ?: bookId?.let { app.repository.getCachedTrackMetaSync(it, trackIdx)?.contentEtag }
                    serviceScope.launch(Dispatchers.IO) {
                        if (bookId != null) {
                            cacheManager.invalidateStreamTrackCache(bookId, trackIdx, oldEtag)
                            val refreshedTrack = app.repository.refreshKestrelTrackMetadata(bookId, trackIdx)
                            val refreshedDurMs = refreshedTrack?.durationSec?.times(1000L)?.takeIf { it > 0L }
                                ?: (player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L)
                            val safePos = if (refreshedDurMs > 5_000L) {
                                preservedPos.coerceIn(0L, refreshedDurMs - 5_000L)
                            } else {
                                preservedPos
                            }
                            runOnPlayerLooper {
                                val updatedItem = if (curItem != null && refreshedTrack != null) {
                                    val newExtras = Bundle(curItem.mediaMetadata.extras ?: Bundle()).apply {
                                        putString(EXTRA_CONTENT_ETAG, refreshedTrack.contentEtag ?: "")
                                        putLong(EXTRA_FILE_SIZE_BYTES, refreshedTrack.sizeBytes)
                                        if (refreshedTrack.durationSec > 0L) {
                                            putLong(EXTRA_TRACK_DURATION_MS, refreshedTrack.durationSec * 1000L)
                                        }
                                    }
                                    val newMeta = curItem.mediaMetadata.buildUpon().setExtras(newExtras).build()
                                    curItem.buildUpon().setMediaMetadata(newMeta).build()
                                } else curItem
                                if (updatedItem != null && curIdx in 0 until player.mediaItemCount) {
                                    player.replaceMediaItem(curIdx, updatedItem)
                                }
                                syncCacheTargetForMediaItem(updatedItem ?: player.currentMediaItem)
                                player.seekTo(curIdx, safePos)
                                player.prepare()
                                if (supervisor.userIntentToPlay) {
                                    player.play()
                                }
                            }
                        } else {
                            runOnPlayerLooper {
                                val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                                val safePos = if (dur > 5_000L) preservedPos.coerceIn(0L, dur - 5_000L) else 0L
                                player.seekTo(curIdx, safePos)
                                player.prepare()
                                if (supervisor.userIntentToPlay) player.play()
                            }
                        }
                    }
                    return
                }

                if (!classified.isRangeError &&
                    classified.shouldAutoRetry &&
                    KestrelPlugin.isStreamingUri(curUri) &&
                    supervisor.userIntentToPlay
                ) {
                    recoveryItemIndex = curIdx
                    recoveryPosMs = preservedPos
                    pendingTunnelRecovery = true
                    supervisor.onFatalError(isTerminalAuthOrFormat = false, nowMs = SystemClock.elapsedRealtime())
                    StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                    persistPositionFallback(curItem, preservedPos, curIdx)
                    if (classified.shouldReprobeEndpoints) {
                        cacheManager.notifyUpstreamIoFailure(curUri, isRouteFailure = true)
                    }
                    PlayerRef.setRecoveryBanner(classified.userMessage)
                    scheduleLongTailRecoveryAlarm()
                    app.repository.triggerAsyncKestrelReprobe("player_error")
                    return
                }

                pendingTunnelRecovery = false
                supervisor.onFatalError(isTerminalAuthOrFormat = true)
                StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                cancelLongTailRecoveryAlarm()
                releaseRecoveryWakeLock()
                PlayerRef.setRecoveryBanner(classified.userMessage)
            }
        })

        // Stage 1 AnalyticsListener: passive diagnostic telemetry (retries stay in AdaptiveLoadErrorPolicy).
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadStarted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                val uriStr = loadEventInfo.uri.toString()
                if (KestrelPlugin.isStreamingUri(uriStr) || uriStr.contains("/api/v1/")) {
                    StreamingDiagnostics.recordLoadStarted(
                        uriSummary = uriStr.substringBefore('?'),
                        dataTypeLabel = "type=${mediaLoadData.dataType}"
                    )
                }
            }

            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                val uriStr = loadEventInfo.uri.toString()
                if (KestrelPlugin.isStreamingUri(uriStr) || uriStr.contains("/api/v1/")) {
                    if (loadEventInfo.bytesLoaded > 0L) {
                        loadErrorPolicy.resetRetryWindow()
                        rangeRetryCount = 0
                    }
                    StreamingDiagnostics.recordLoadCompleted(
                        uriSummary = uriStr.substringBefore('?'),
                        bytesLoaded = loadEventInfo.bytesLoaded,
                        durationMs = loadEventInfo.loadDurationMs
                    )
                }
            }

            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean
            ) {
                val detail = "${error::class.java.simpleName}: ${error.message ?: "unknown"}"
                StreamingDiagnostics.recordLoadError(
                    summary = "Load error (${error::class.java.simpleName})",
                    detail = detail,
                    wasCanceled = wasCanceled
                )
                val uriStr = loadEventInfo.uri.toString()
                if (!wasCanceled &&
                    supervisor.userIntentToPlay &&
                    KestrelPlugin.isStreamingUri(uriStr) &&
                    StreamingErrorPolicy.isRetryableException(error)
                ) {
                    supervisor.onRetryableError(SystemClock.elapsedRealtime())
                    StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                    acquireRecoveryWakeLockIfNeeded()
                    if (supervisor.retryCount >= 3) {
                        PlayerRef.setRecoveryBanner("Reconnecting… (attempt ${supervisor.retryCount})")
                    }
                }
            }

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                StreamingDiagnostics.recordAudioUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)
            }

            override fun onAudioSinkError(
                eventTime: AnalyticsListener.EventTime,
                audioSinkError: Exception
            ) {
                StreamingDiagnostics.recordAudioSinkError(
                    audioSinkError.message ?: audioSinkError::class.java.simpleName
                )
            }

            override fun onAudioCodecError(
                eventTime: AnalyticsListener.EventTime,
                audioCodecError: Exception
            ) {
                StreamingDiagnostics.recordAudioCodecError(
                    audioCodecError.message ?: audioCodecError::class.java.simpleName
                )
            }

            override fun onPlayerError(
                eventTime: AnalyticsListener.EventTime,
                error: PlaybackException
            ) {
                StreamingDiagnostics.recordFatalPlayerError(
                    "${error.errorCodeName}: ${error.message ?: "fatal error"}"
                )
            }

            override fun onPlaybackStateChanged(
                eventTime: AnalyticsListener.EventTime,
                state: Int
            ) {
                StreamingDiagnostics.updatePlayerState(
                    playbackState = state,
                    playWhenReady = player.playWhenReady,
                    isPlaying = player.isPlaying,
                    suppressionReason = player.playbackSuppressionReason,
                    positionMs = eventTime.currentPlaybackPositionMs,
                    bufferedPositionMs = eventTime.currentPlaybackPositionMs + eventTime.totalBufferedDurationMs
                )
            }

            override fun onPlaybackSuppressionReasonChanged(
                eventTime: AnalyticsListener.EventTime,
                playbackSuppressionReason: Int
            ) {
                StreamingDiagnostics.updatePlayerState(
                    playbackState = player.playbackState,
                    playWhenReady = player.playWhenReady,
                    isPlaying = player.isPlaying,
                    suppressionReason = playbackSuppressionReason,
                    positionMs = eventTime.currentPlaybackPositionMs,
                    bufferedPositionMs = eventTime.currentPlaybackPositionMs + eventTime.totalBufferedDurationMs
                )
                if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                    StreamingDiagnostics.recordEvent(
                        DiagnosticCategory.AUDIO,
                        "Suppression: ${StreamingDiagnostics.mapSuppressionReason(playbackSuppressionReason)}"
                    )
                }
            }

            override fun onPlayWhenReadyChanged(
                eventTime: AnalyticsListener.EventTime,
                playWhenReady: Boolean,
                reason: Int
            ) {
                StreamingDiagnostics.recordEvent(
                    DiagnosticCategory.LIFECYCLE,
                    "playWhenReady=$playWhenReady",
                    "reason=$reason state=${StreamingDiagnostics.mapPlayerState(player.playbackState)}"
                )
            }
        })

        // Load slot mappings, delivery mode, + offload kill-switch once on startup.
        serviceScope.launch {
            MediaButtonSettings.load(app.repository)
            val mode = com.shrovia.player.kestrel.KestrelKeys.parseDeliveryMode(
                app.repository.getSetting(com.shrovia.player.kestrel.KestrelKeys.STREAM_DELIVERY_MODE_KEY)
            )
            cacheManager.setDeliveryMode(mode)
            NetworkSpeedometer.setDeliveryMode(mode)
            userOffloadPreference = app.repository.getSetting(
                com.shrovia.player.kestrel.KestrelKeys.AUDIO_OFFLOAD_ENABLED_KEY
            )?.toBooleanStrictOrNull() ?: true
            applyOffloadPolicy()
        }

        // Local-first handoff: as soon as an active streaming book finishes downloading in
        // background, switch the playlist cleanly to local file:// URIs so DSP offload engages
        // and Tailscale/network drops can never interrupt playback.
        serviceScope.launch {
            app.downloadManager.downloadStates.collect { states ->
                if (player.mediaItemCount == 0) return@collect
                val curItem = player.currentMediaItem ?: return@collect
                val curUri = curItem.localConfiguration?.uri?.toString()
                if (!KestrelPlugin.isStreamingUri(curUri)) return@collect
                val activeBookId = curItem.mediaMetadata.extras?.getString(EXTRA_BOOK_ID)
                    ?.takeIf { it.isNotBlank() } ?: return@collect
                if (states[activeBookId] !is com.shrovia.player.download.DownloadState.Completed) return@collect

                val switchedItems = (0 until player.mediaItemCount).map { idx ->
                    val item = player.getMediaItemAt(idx)
                    val itemBookId = item.mediaMetadata.extras?.getString(EXTRA_BOOK_ID)
                    val trackIdx = item.mediaMetadata.extras?.getInt(EXTRA_TRACK_INDEX, idx) ?: idx
                    val localFile = if (itemBookId == activeBookId) {
                        app.downloadManager.getLocalTrackFile(activeBookId, trackIdx)
                    } else null
                    if (localFile != null) {
                        item.buildUpon()
                            .setUri(android.net.Uri.fromFile(localFile))
                            .setCustomCacheKey(null)
                            .build()
                    } else {
                        item
                    }
                }
                val curIdx = player.currentMediaItemIndex.coerceIn(0, switchedItems.lastIndex)
                val targetUri = switchedItems[curIdx].localConfiguration?.uri?.toString()
                if (KestrelPlugin.isStreamingUri(targetUri)) return@collect

                val curPos = player.currentPosition.coerceAtLeast(0L)
                val resumePlay = player.isPlaying || (player.playWhenReady && supervisor.userIntentToPlay)
                pendingTunnelRecovery = false
                cancelLongTailRecoveryAlarm()
                releaseRecoveryWakeLock()
                PlayerRef.setRecoveryBanner(null)
                player.setMediaItems(switchedItems, curIdx, curPos)
                player.prepare()
                if (resumePlay) {
                    player.play()
                }
                syncCacheTargetForMediaItem(player.currentMediaItem)
                applyOffloadPolicy()
                StreamingDiagnostics.recordEvent(
                    DiagnosticCategory.CACHE,
                    "Switched active stream to local download",
                    "book=$activeBookId track=$curIdx pos=${curPos / 1000L}s (DSP offload ready)"
                )
            }
        }

        registerScreenStateReceiver()

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(buildSessionActivity())
            .setCallback(mediaButtonCallback)
            .build()
        // Audiobook-appropriate shade/lockscreen actions alongside the default
        // transport: tapping the notification body deep-links to the Player
        // screen via the session activity above.
        mediaSession?.setCustomLayout(listOf(rewindButton(), forwardButton()))
    }

    /**
     * Appends the ±30s audiobook actions to every notification update.
     * Uses the designed [DefaultMediaNotificationProvider.getMediaButtons]
     * extension point: the base list already carries play/pause/prev/next,
     * we only guarantee our custom buttons survive regardless of what
     * controller-synced custom layout the manager happens to hold.
     */
    private class BookNotificationProvider(
        context: Context,
        private val audiobookActions: List<CommandButton>
    ) : DefaultMediaNotificationProvider(context) {

        override fun getMediaButtons(
            session: MediaSession,
            playerCommands: Player.Commands,
            customLayout: ImmutableList<CommandButton>,
            showPauseButton: Boolean
        ): ImmutableList<CommandButton> {
            val merged = super
                .getMediaButtons(session, playerCommands, customLayout, showPauseButton)
                .toMutableList()
            for (button in audiobookActions) {
                val action = button.sessionCommand?.customAction
                if (action != null && merged.none { it.sessionCommand?.customAction == action }) {
                    merged.add(button)
                }
            }
            return ImmutableList.copyOf(merged)
        }
    }

    /** Tapping the notification/lockscreen player opens the in-app Player. */
    private fun buildSessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun rewindButton(): CommandButton = CommandButton.Builder()
        .setDisplayName("Back 30 seconds")
        .setSessionCommand(SessionCommand(ACTION_REWIND_30, Bundle.EMPTY))
        .setIconResId(R.drawable.ic_notif_rewind_30)
        .build()

    private fun forwardButton(): CommandButton = CommandButton.Builder()
        .setDisplayName("Forward 30 seconds")
        .setSessionCommand(SessionCommand(ACTION_FORWARD_30, Bundle.EMPTY))
        .setIconResId(R.drawable.ic_notif_forward_30)
        .build()

    /**
     * Intercepts only the toggle-style codes (PLAY_PAUSE toggle + wired HEADSETHOOK).
     * Everything else — including discrete PLAY/PAUSE keys — falls through to the
     * default handling so standard Bluetooth transport controls keep working.
     */
    private val mediaButtonCallback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            mediaSession: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            if (event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                event.repeatCount == 0 &&
                (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    event.keyCode == KeyEvent.KEYCODE_HEADSETHOOK)
            ) {
                buttonRouter.onButtonClick()
                return true
            }
            return super.onMediaButtonEvent(mediaSession, controllerInfo, intent)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val player = PlayerRef.player
            if (player != null) {
                when (customCommand.customAction) {
                    ACTION_REWIND_30 -> seekBy(player, -NOTIF_SKIP_MS)
                    ACTION_FORWARD_30 -> seekBy(player, NOTIF_SKIP_MS)
                    else -> return super.onCustomCommand(session, controller, customCommand, args)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    // Runs on the main thread: router callbacks fire from the main-looper handler,
    // and onMediaButtonEvent is delivered on the session's main thread.
    private fun executeAction(action: MediaButtonAction) {
        val player = PlayerRef.player ?: return
        when (action) {
            MediaButtonAction.PLAY_PAUSE -> if (player.isPlaying) player.pause() else player.play()
            MediaButtonAction.SKIP_FORWARD_30 -> seekBy(player, SKIP_FORWARD_MS)
            MediaButtonAction.SKIP_BACK_15 -> seekBy(player, -SKIP_BACK_MS)
            MediaButtonAction.NEXT_CHAPTER -> PlayerRef.onJumpChapter?.invoke(1) ?: seekBy(player, SKIP_FORWARD_MS)
            MediaButtonAction.PREV_CHAPTER -> PlayerRef.onJumpChapter?.invoke(-1) ?: seekBy(player, -SKIP_BACK_MS)
            MediaButtonAction.CYCLE_SPEED -> cycleSpeed(player)
        }
    }

    private fun seekBy(player: ExoPlayer, deltaMs: Long) {
        player.seekTo((player.currentPosition + deltaMs).coerceAtLeast(0))
    }

    private fun cycleSpeed(player: ExoPlayer) {
        // Wrapping upward cycle; custom speeds snap to the next step above.
        // Not persisted here — per-book speed persistence lives elsewhere.
        val current = player.playbackParameters.speed
        val next = SPEED_STEPS.firstOrNull { it > current + 0.01f } ?: SPEED_STEPS.first()
        if (kotlin.math.abs(next - 1.0f) >= 0.01f) {
            PlayerRef.onDisableOffloadBeforeChange?.invoke()
        }
        player.setPlaybackParameters(player.playbackParameters.withSpeed(next))
        PlayerRef.onRefreshOffloadPolicy?.invoke()
    }

    private fun registerScreenStateReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(ACTION_RECOVERY_ALARM)
        }
        val app = application as? ShroviaApp
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        app?.repository?.setScreenInteractive(true)
                        PlayerRef.onScreenInteractiveChanged?.invoke(true)
                        PlayerRef.onFlushPositionSync?.invoke()
                        if (supervisor.shouldAutoResumeOnRecovery() || pendingTunnelRecovery) {
                            app?.repository?.triggerAsyncKestrelReprobe("screen_on")
                        }
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        app?.repository?.setScreenInteractive(false)
                        PlayerRef.onScreenInteractiveChanged?.invoke(false)
                    }
                    AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                        if (supervisor.onBecomingNoisyOrFocusLoss()) {
                            pendingTunnelRecovery = false
                            cancelLongTailRecoveryAlarm()
                            try { if (recoveryWakeLock?.isHeld == true) recoveryWakeLock?.release() } catch (_: Exception) {}
                            PlayerRef.setRecoveryBanner(null)
                            PlayerRef.player?.pause()
                            StreamingDiagnostics.updateRecoveryState(supervisor.state.name)
                            StreamingDiagnostics.recordEvent(
                                DiagnosticCategory.AUDIO,
                                "Becoming noisy during recovery -> USER_PAUSED"
                            )
                        }
                    }
                    ACTION_RECOVERY_ALARM -> {
                        if (supervisor.shouldAutoResumeOnRecovery() || pendingTunnelRecovery) {
                            app?.repository?.triggerAsyncKestrelReprobe("alarm_wakeup")
                            scheduleLongTailRecoveryAlarm()
                        }
                    }
                }
            }
        }
        screenReceiver = receiver
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (_: Exception) {
            screenReceiver = null
        }
    }

    private fun buildRecoveryAlarmPendingIntent(): PendingIntent {
        val intent = Intent(ACTION_RECOVERY_ALARM).setPackage(packageName)
        return PendingIntent.getBroadcast(
            this,
            REQUEST_CODE_RECOVERY_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleLongTailRecoveryAlarm() {
        // Cap the long-tail wakeup loop (~30 min of reprobes at the 3-min
        // interval): the network callback reprobe already covers real
        // restores, so indefinite 3-min wakeups only drain battery in a
        // tunnel with no route change. Counter resets in cancel below.
        longTailRecoveryAttempts++
        if (longTailRecoveryAttempts > LONG_TAIL_MAX_ATTEMPTS) return
        val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = SystemClock.elapsedRealtime() + LONG_TAIL_ALARM_INTERVAL_MS
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, buildRecoveryAlarmPendingIntent())
        }
    }

    private fun cancelLongTailRecoveryAlarm() {
        longTailRecoveryAttempts = 0
        val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            am.cancel(buildRecoveryAlarmPendingIntent())
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        runCatching {
            val player = mediaSession?.player
            if (PlayerRef.onFlushPositionSync?.invoke() == true) {
                // VM already flushed the active book synchronously.
            } else if (player != null) {
                val item = player.currentMediaItem
                val pos = player.currentPosition.coerceAtLeast(0L)
                val idx = player.currentMediaItemIndex.coerceAtLeast(0)
                val extras = item?.mediaMetadata?.extras
                val bookId = extras?.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
                if (bookId != null && pos > 0L) {
                    val totalDurMs = extras.getLong(EXTRA_BOOK_DURATION_MS, 0L)
                    val app = application as? ShroviaApp
                    val realId = bookId.removePrefix("kestrel-")
                    persistScope.launch {
                        val tracks = buildList {
                            var i = 0
                            while (true) {
                                val t = app?.repository?.getCachedTrackMetaSync(realId, i) ?: break
                                add(t)
                                i++
                            }
                        }
                        val globalPos = if (tracks.size > 1 && idx in tracks.indices) {
                            KestrelPlayheadMath.getAccumulatedMs(tracks, idx) + pos
                        } else pos
                        val dur = totalDurMs.takeIf { it > 0L } ?: KestrelPlayheadMath.getTotalDurationMs(tracks)
                        app?.repository?.savePlaybackStateBlocking(bookId, globalPos, dur)
                    }
                }
            }
            val keepAlive = player != null &&
                player.playWhenReady &&
                player.playbackState != Player.STATE_ENDED &&
                player.mediaItemCount > 0 &&
                (player.playbackState != Player.STATE_IDLE ||
                    pendingTunnelRecovery ||
                    supervisor.state == SupervisorState.RECONNECTING)
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.LIFECYCLE,
                if (keepAlive) "Task removed; service kept alive" else "Task removed; stopping idle service"
            )
            if (!keepAlive) {
                StreamingDiagnostics.updateServiceForeground(false)
                stopSelf()
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun parseBookAndTrack(rawUri: String): Pair<String, Int>? {
        val m = BOOK_TRACK_URI_RE.find(rawUri) ?: return null
        val id = m.groupValues[1]
        val idx = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return id to idx
    }

    override fun onDestroy() {
        StreamingDiagnostics.updateServiceForeground(false)
        StreamingDiagnostics.recordEvent(DiagnosticCategory.LIFECYCLE, "PlaybackService destroyed")
        runCatching {
            val sessionPlayer = mediaSession?.player
            if (PlayerRef.onFlushPositionSync?.invoke() == true) {
                // VM already flushed the active book synchronously.
            } else if (sessionPlayer != null) {
                val item = sessionPlayer.currentMediaItem
                val pos = sessionPlayer.currentPosition.coerceAtLeast(0L)
                val idx = sessionPlayer.currentMediaItemIndex.coerceAtLeast(0)
                val extras = item?.mediaMetadata?.extras
                val bookId = extras?.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
                if (bookId != null && pos > 0L) {
                    val totalDurMs = extras.getLong(EXTRA_BOOK_DURATION_MS, 0L)
                    val app = application as? ShroviaApp
                    val realId = bookId.removePrefix("kestrel-")
                    persistScope.launch {
                        val tracks = buildList {
                            var i = 0
                            while (true) {
                                val t = app?.repository?.getCachedTrackMetaSync(realId, i) ?: break
                                add(t)
                                i++
                            }
                        }
                        val globalPos = if (tracks.size > 1 && idx in tracks.indices) {
                            KestrelPlayheadMath.getAccumulatedMs(tracks, idx) + pos
                        } else pos
                        val dur = totalDurMs.takeIf { it > 0L } ?: KestrelPlayheadMath.getTotalDurationMs(tracks)
                        app?.repository?.savePlaybackStateBlocking(bookId, globalPos, dur)
                    }
                }
            }
        }
        val app = application as? ShroviaApp
        app?.repository?.onRouteRecoveredListener = null
        app?.repository?.onConnectivitySignalListener = null
        foregroundObserver?.let { obs ->
            runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(obs) }
        }
        foregroundObserver = null
        cancelLongTailRecoveryAlarm()
        try { if (recoveryWakeLock?.isHeld == true) recoveryWakeLock?.release() } catch (_: Exception) {}
        recoveryWakeLock = null
        clearListener()
        app?.chapterCacheManager?.cancelPrefetch()
        progressMonitorJob?.cancel()
        progressMonitorJob = null
        stallWatchdogJob?.cancel()
        stallWatchdogJob = null
        screenReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        screenReceiver = null
        PlayerRef.onDisableOffloadBeforeChange = null
        PlayerRef.onRefreshOffloadPolicy = null
        PlayerRef.onCancelPrefetch = null
        PlayerRef.onRecoverPlayback = null
        buttonRouter.cancel()
        serviceScope.cancel()
        // persistScope is intentionally not cancelled here so the final
        // savePlaybackStateBlocking() launched above can finish on Dispatchers.IO.
        // Release AudioEffects BEFORE releasing ExoPlayer's audio session to prevent IllegalStateException.
        runCatching { AudioEngine.onPlayerReleased() }
        mediaSession?.run {
            runCatching { player.release() }
            runCatching { release() }
            mediaSession = null
        }
        PlayerRef.player = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_BOOK_ID = "shrovia_book_id"
        const val EXTRA_TRACK_INDEX = "shrovia_track_index"
        const val EXTRA_FILE_SIZE_BYTES = "shrovia_file_size_bytes"
        const val EXTRA_BITRATE_KBPS = "shrovia_bitrate_kbps"
        const val EXTRA_CONTENT_ETAG = "shrovia_content_etag"
        const val EXTRA_TRACK_DURATION_MS = "shrovia_track_duration_ms"
        const val EXTRA_BOOK_DURATION_MS = "shrovia_book_duration_ms"

        private val BOOK_TRACK_URI_RE = Regex("""books/([^/]+)/stream(?:.*?[?&]track=(\d+))?""")
        private const val SKIP_FORWARD_MS = 30_000L
        private const val SKIP_BACK_MS = 15_000L
        // Shade/lockscreen custom actions mirror the in-app ±30s transport.
        private const val NOTIF_SKIP_MS = 30_000L
        private const val ACTION_REWIND_30 = "com.shrovia.player.action.REWIND_30"
        private const val ACTION_FORWARD_30 = "com.shrovia.player.action.FORWARD_30"
        private const val ACTION_RECOVERY_ALARM = "com.shrovia.player.action.RECOVERY_ALARM"
        private const val REQUEST_CODE_RECOVERY_ALARM = 4107
        private const val LONG_TAIL_ALARM_INTERVAL_MS = 3L * 60_000L
        private const val LONG_TAIL_MAX_ATTEMPTS = 10
        private const val RECOVERY_WAKE_LOCK_TIMEOUT_MS = 10L * 60_000L
        private val SPEED_STEPS = floatArrayOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

        @Volatile
        var userOffloadPreference: Boolean = true
    }
}

internal data class OffloadEvaluation(
    val allowOffload: Boolean,
    val bypassReason: String?
)

internal object OffloadPolicyEvaluator {
    fun evaluate(
        userEnabled: Boolean,
        speed: Float,
        skipSilence: Boolean,
        hasActiveEffects: Boolean
    ): OffloadEvaluation {
        return when {
            !userEnabled -> OffloadEvaluation(false, "Offload disabled")
            hasActiveEffects -> OffloadEvaluation(false, "EQ / Audio Effects active")
            kotlin.math.abs(speed - 1.0f) >= 0.01f -> OffloadEvaluation(
                false,
                "${String.format(java.util.Locale.US, "%.2fx", speed)} playback speed"
            )
            skipSilence -> OffloadEvaluation(false, "Skip Silence active")
            else -> OffloadEvaluation(true, null)
        }
    }
}
