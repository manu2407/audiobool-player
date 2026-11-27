package com.shrovia.player

import android.app.Application
import com.shrovia.player.download.BookDownloadManager
import com.shrovia.player.playback.PlaybackManager
import com.shrovia.player.repository.ShroviaRepository
import okhttp3.OkHttpClient

/**
 * Typed dependency container backed by [ShroviaApp], avoiding ad-hoc casts
 * across activities and composables.
 */
class AppGraph(
    val application: Application,
    val repository: ShroviaRepository,
    val playbackManager: PlaybackManager,
    val downloadManager: BookDownloadManager,
    val sharedHttpClient: OkHttpClient
)

val Application.appGraph: AppGraph
    get() = (this as ShroviaApp).graph
