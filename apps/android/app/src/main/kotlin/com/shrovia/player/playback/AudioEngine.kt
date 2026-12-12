package com.shrovia.player.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.shrovia.player.repository.PlaybackStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
object AudioEngine {
    private const val TAG = "AudioEngine"

    private const val SETTING_EQ_PRESET = "audio_eq_preset"
    private const val SETTING_EQ_BANDS = "audio_eq_bands"
    private const val SETTING_LOUDNESS_ENABLED = "audio_loudness_enabled"
    private const val SETTING_LOUDNESS_GAIN = "audio_loudness_gain"
    private const val SETTING_BASS_BOOST_ENABLED = "audio_bass_boost_enabled"
    private const val SETTING_BASS_BOOST_STRENGTH = "audio_bass_boost_strength"

    private var context: Context? = null
    private var playbackStore: PlaybackStore? = null

    private var player: ExoPlayer? = null
    private var audioSessionId = 0

    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null

    private const val DEFAULT_EQ_BAND_COUNT = 5
    private val DEFAULT_EQ_RANGE = -1500..1500
    private val DEFAULT_EQ_FREQUENCIES = intArrayOf(60_000, 230_000, 910_000, 3_600_000, 14_000_000)

    private var _eqBandCount = DEFAULT_EQ_BAND_COUNT
    private var _eqBandRange = DEFAULT_EQ_RANGE
    private var _eqFrequencies = DEFAULT_EQ_FREQUENCIES

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _eqPreset = MutableStateFlow<EqPreset>(EqPreset.Flat)
    private val _eqBands = MutableStateFlow<IntArray>(intArrayOf())
    private val _loudnessEnabled = MutableStateFlow<Boolean>(false)
    private val _loudnessGain = MutableStateFlow<Int>(0)
    private val _bassBoostEnabled = MutableStateFlow<Boolean>(false)
    private val _bassBoostStrength = MutableStateFlow<Int>(0)

    val eqPreset: StateFlow<EqPreset> = _eqPreset.asStateFlow()
    val eqBands: StateFlow<IntArray> = _eqBands.asStateFlow()
    val loudnessEnabled: StateFlow<Boolean> = _loudnessEnabled.asStateFlow()
    val loudnessGain: StateFlow<Int> = _loudnessGain.asStateFlow()
    val bassBoostEnabled: StateFlow<Boolean> = _bassBoostEnabled.asStateFlow()
    val bassBoostStrength: StateFlow<Int> = _bassBoostStrength.asStateFlow()

    val eqBandCount: Int
        get() = _eqBandCount

    val eqBandRange: IntRange
        get() = _eqBandRange

    val eqFrequencies: IntArray
        get() = _eqFrequencies

    data class AudioSettingsState(
        val eqPreset: EqPreset,
        val eqBands: IntArray,
        val loudnessEnabled: Boolean,
        val loudnessGain: Int,
        val bassBoostEnabled: Boolean,
        val bassBoostStrength: Int,
        val eqBandCount: Int,
        val eqBandRange: IntRange,
        val eqFrequencies: IntArray
    )

    val state: StateFlow<AudioSettingsState> = combine(
        listOf<kotlinx.coroutines.flow.Flow<Any?>>(
            _eqPreset, _eqBands, _loudnessEnabled, _loudnessGain,
            _bassBoostEnabled, _bassBoostStrength
        )
    ) { values ->
        AudioSettingsState(
            eqPreset = values[0] as EqPreset,
            eqBands = values[1] as IntArray,
            loudnessEnabled = values[2] as Boolean,
            loudnessGain = values[3] as Int,
            bassBoostEnabled = values[4] as Boolean,
            bassBoostStrength = values[5] as Int,
            eqBandCount = _eqBandCount,
            eqBandRange = _eqBandRange,
            eqFrequencies = _eqFrequencies
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), AudioSettingsState(
        eqPreset = EqPreset.Flat,
        eqBands = intArrayOf(),
        loudnessEnabled = false,
        loudnessGain = 0,
        bassBoostEnabled = false,
        bassBoostStrength = 0,
        eqBandCount = 0,
        eqBandRange = 0..0,
        eqFrequencies = intArrayOf()
    ))

    enum class EqPreset(val displayName: String) {
        Flat("Flat"),
        BassBoost("Bass Boost"),
        TrebleBoost("Treble Boost"),
        Vocal("Vocal"),
        Speech("Speech"),
        AudiobookBoost("Audiobook Clarity"),
        Podcast("Podcast"),
        Soft("Soft"),
        NightLoudness("Night Loudness"),
        PhoneSpeaker("Phone Speaker"),
        RoomSpeaker("Room Speaker"),
        CarAudio("Car Audio"),
        IEM("IEM"),
        Neckband("Neckband"),
        Custom("Custom")
    }

    private val presetCurves: Map<EqPreset, List<Pair<Int, Int>>> = mapOf(
        EqPreset.Flat to emptyList(),
        EqPreset.BassBoost to listOf(
            20 to 600, 100 to 600, 250 to 300, 600 to 100, 1000 to 0
        ),
        EqPreset.TrebleBoost to listOf(
            1000 to 0, 3000 to 300, 8000 to 600, 20000 to 600
        ),
        EqPreset.Vocal to listOf(
            400 to 100, 1200 to 400, 3000 to 400, 6000 to 150
        ),
        EqPreset.Speech to listOf(
            150 to -100, 300 to 300, 3000 to 300, 6000 to 100, 20000 to -50
        ),
        EqPreset.AudiobookBoost to listOf(
            80 to -200, 250 to 100, 1000 to 350, 2500 to 500, 4000 to 350, 8000 to -100, 14000 to -250
        ),
        EqPreset.Podcast to listOf(
            100 to -200, 200 to 200, 800 to 200, 2000 to 100, 6000 to 100, 20000 to -100
        ),
        EqPreset.Soft to listOf(
            20 to -200, 250 to -300, 1500 to 0, 6000 to -150, 20000 to -250
        ),
        EqPreset.NightLoudness to listOf(
            20 to 400, 150 to 400, 500 to 200, 2000 to 50, 6000 to 200, 12000 to 400
        ),
        EqPreset.PhoneSpeaker to listOf(
            20 to -300, 120 to -200, 300 to 0, 1000 to 100, 3000 to 300, 6000 to 300, 12000 to 100
        ),
        EqPreset.RoomSpeaker to listOf(
            20 to 150, 100 to 200, 400 to 50, 2000 to 0, 6000 to 50, 12000 to 150
        ),
        EqPreset.CarAudio to listOf(
            20 to -150, 60 to -100, 250 to 150, 800 to 250, 2500 to 200, 6000 to 150, 10000 to 0, 20000 to -150
        ),
        EqPreset.IEM to listOf(
            20 to 200, 100 to 250, 500 to 0, 1500 to -50, 3500 to -100, 8000 to -50, 14000 to 200
        ),
        EqPreset.Neckband to listOf(
            20 to 50, 60 to -50, 150 to -350, 400 to -200, 1000 to -50, 3000 to 100, 6000 to 150, 12000 to 250
        )
    )

    fun init(ctx: Context, store: PlaybackStore) {
        context = ctx.applicationContext
        playbackStore = store

        storeScope.launch { loadSettings() }
    }

    fun onPlayerReady(exoPlayer: ExoPlayer) {
        player = exoPlayer
        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(sessionId: Int) {
                if (sessionId != 0 && sessionId != audioSessionId) {
                    // Effects bound to the old session are dead handles now;
                    // release them so syncEffectsToPlayer recreates on the new session.
                    releaseEffects()
                    audioSessionId = sessionId
                    scope.launch { syncEffectsToPlayer() }
                }
            }
        })

        if (exoPlayer.audioSessionId != 0) {
            audioSessionId = exoPlayer.audioSessionId
            scope.launch { syncEffectsToPlayer() }
        }
    }

    fun hasActiveEffects(): Boolean {
        return _eqPreset.value != EqPreset.Flat ||
            _loudnessEnabled.value ||
            _bassBoostEnabled.value
    }

    /**
     * Releases all hardware AudioEffects immediately (called BEFORE enabling
     * AudioOffloadPreferences on ExoPlayer so Android HAL allows offload routing).
     */
    fun releaseEffectsForOffload() {
        releaseEffects()
    }

    private suspend fun loadSettings() {
        playbackStore?.let { store ->
            try {
                val presetStr = store.getSetting(SETTING_EQ_PRESET) ?: EqPreset.Flat.name
                _eqPreset.value = EqPreset.values().firstOrNull { it.name == presetStr } ?: EqPreset.Flat

                val bandsStr = store.getSetting(SETTING_EQ_BANDS)
                if (!bandsStr.isNullOrBlank()) {
                    val parsed = bandsStr.split(",").mapNotNull { it.trim().toIntOrNull() }
                    if (parsed.isNotEmpty()) {
                        _eqBands.value = parsed.toIntArray()
                    }
                }

                _loudnessEnabled.value = store.getSetting(SETTING_LOUDNESS_ENABLED)?.toBoolean() ?: false
                _loudnessGain.value = store.getSetting(SETTING_LOUDNESS_GAIN)?.trim()?.toIntOrNull() ?: 0
                _bassBoostEnabled.value = store.getSetting(SETTING_BASS_BOOST_ENABLED)?.toBoolean() ?: false
                _bassBoostStrength.value = store.getSetting(SETTING_BASS_BOOST_STRENGTH)?.trim()?.toIntOrNull() ?: 0
                syncEffectsToPlayer()
                PlayerRef.onRefreshOffloadPolicy?.invoke()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load audio settings", e)
            }
        }
    }

    /**
     * Lazily creates ONLY the enabled AudioEffects and tears down all effects whenever
     * EQ is Flat and Loudness/BassBoost are disabled (critical for Hardware Audio Offload).
     */
    fun syncEffectsToPlayer() {
        if (!hasActiveEffects()) {
            releaseEffects()
            return
        }
        if (audioSessionId == 0) return

        // Always disable offload before attaching any AudioEffect when active effects exist.
        PlayerRef.onRefreshOffloadPolicy?.invoke()

        try {
            if (_eqPreset.value != EqPreset.Flat) {
                val eq = equalizer ?: Equalizer(0, audioSessionId).also { equalizer = it }
                eq.enabled = true
                _eqBandCount = eq.numberOfBands.toInt()
                if (_eqBandCount > 0) {
                    val bandLevelRange = eq.bandLevelRange
                    if (bandLevelRange != null) {
                        _eqBandRange = bandLevelRange[0].toInt()..bandLevelRange[1].toInt()
                    }
                    _eqFrequencies = IntArray(_eqBandCount) { i -> eq.getCenterFreq(i.toShort()) }
                    applyEqSettings()
                }
            } else {
                equalizer?.run {
                    enabled = false
                    release()
                }
                equalizer = null
            }

            if (_loudnessEnabled.value) {
                try {
                    val le = loudnessEnhancer ?: LoudnessEnhancer(audioSessionId).also { loudnessEnhancer = it }
                    le.enabled = true
                    le.setTargetGain(_loudnessGain.value)
                } catch (e: Exception) {
                    Log.w(TAG, "LoudnessEnhancer not available", e)
                    loudnessEnhancer = null
                }
            } else {
                loudnessEnhancer?.run {
                    enabled = false
                    release()
                }
                loudnessEnhancer = null
            }

            if (_bassBoostEnabled.value) {
                try {
                    val bb = bassBoost ?: BassBoost(0, audioSessionId).also { bassBoost = it }
                    bb.enabled = true
                    bb.setStrength(_bassBoostStrength.value.toShort())
                } catch (e: Exception) {
                    Log.w(TAG, "BassBoost not available", e)
                    bassBoost = null
                }
            } else {
                bassBoost?.run {
                    enabled = false
                    release()
                }
                bassBoost = null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to sync lazy audio effects", e)
            releaseEffects()
        }
    }

    private fun applyEqSettings() {
        val eq = equalizer ?: return
        if (_eqPreset.value == EqPreset.Custom) {
            applyCustomBands(eq)
        } else {
            applyCurve(eq, presetCurves[_eqPreset.value].orEmpty())
        }
    }

    private fun applyCurve(eq: Equalizer, curve: List<Pair<Int, Int>>) {
        val levels = IntArray(_eqBandCount)
        for (i in 0 until _eqBandCount) {
            val freqHz = if (i < _eqFrequencies.size) _eqFrequencies[i] / 1000 else 0
            val level = curveLevel(curve, freqHz).coerceIn(_eqBandRange)
            eq.setBandLevel(i.toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    private fun curveLevel(curve: List<Pair<Int, Int>>, freqHz: Int): Int {
        if (curve.isEmpty() || freqHz <= 0) return 0
        val first = curve.first()
        if (freqHz <= first.first) return first.second
        val last = curve.last()
        if (freqHz >= last.first) return last.second
        for (i in 0 until curve.size - 1) {
            val (f1, l1) = curve[i]
            val (f2, l2) = curve[i + 1]
            if (freqHz in f1..f2) {
                val t = (freqHz - f1).toFloat() / (f2 - f1).toFloat()
                return (l1 + t * (l2 - l1)).toInt()
            }
        }
        return 0
    }

    private fun applyCustomBands(eq: Equalizer) {
        val bands = _eqBands.value
        val levels = IntArray(_eqBandCount)
        for (i in 0 until _eqBandCount) {
            val level = if (i < bands.size) bands[i].coerceIn(_eqBandRange) else 0
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    fun setEqPreset(preset: EqPreset) {
        _eqPreset.value = preset
        scope.launch {
            playbackStore?.setSetting(SETTING_EQ_PRESET, preset.name)
            syncEffectsToPlayer()
            PlayerRef.onRefreshOffloadPolicy?.invoke()
            if (preset != EqPreset.Custom && preset != EqPreset.Flat) {
                applyEqSettings()
            }
        }
    }

    fun setEqBand(index: Int, level: Int) {
        if (index < 0 || index >= _eqBandCount) return
        val clamped = level.coerceIn(_eqBandRange)
        val bands = _eqBands.value.toMutableList()
        while (bands.size < _eqBandCount) bands.add(0)
        bands[index] = clamped
        _eqBands.value = bands.toIntArray()
        scope.launch {
            playbackStore?.setSetting(SETTING_EQ_BANDS, _eqBands.value.joinToString(","))
            if (_eqPreset.value != EqPreset.Custom) {
                _eqPreset.value = EqPreset.Custom
                playbackStore?.setSetting(SETTING_EQ_PRESET, EqPreset.Custom.name)
            }
            syncEffectsToPlayer()
            equalizer?.setBandLevel(index.toShort(), clamped.toShort())
            PlayerRef.onRefreshOffloadPolicy?.invoke()
        }
    }

    fun setLoudnessEnabled(enabled: Boolean) {
        _loudnessEnabled.value = enabled
        scope.launch {
            playbackStore?.setSetting(SETTING_LOUDNESS_ENABLED, enabled.toString())
            syncEffectsToPlayer()
            PlayerRef.onRefreshOffloadPolicy?.invoke()
        }
    }

    fun setLoudnessGain(gain: Int) {
        val clamped = gain.coerceIn(0, 500)
        _loudnessGain.value = clamped
        loudnessEnhancer?.setTargetGain(clamped)
        scope.launch { playbackStore?.setSetting(SETTING_LOUDNESS_GAIN, clamped.toString()) }
    }

    fun setBassBoostEnabled(enabled: Boolean) {
        _bassBoostEnabled.value = enabled
        scope.launch {
            playbackStore?.setSetting(SETTING_BASS_BOOST_ENABLED, enabled.toString())
            syncEffectsToPlayer()
            PlayerRef.onRefreshOffloadPolicy?.invoke()
        }
    }

    fun setBassBoostStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _bassBoostStrength.value = clamped
        bassBoost?.setStrength(clamped.toShort())
        scope.launch { playbackStore?.setSetting(SETTING_BASS_BOOST_STRENGTH, clamped.toString()) }
    }

    private fun releaseEffects() {
        try {
            equalizer?.run {
                try { enabled = false } catch (_: Exception) {}
                try { release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        } finally {
            equalizer = null
        }

        try {
            loudnessEnhancer?.run {
                try { enabled = false } catch (_: Exception) {}
                try { release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        } finally {
            loudnessEnhancer = null
        }

        try {
            bassBoost?.run {
                try { enabled = false } catch (_: Exception) {}
                try { release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        } finally {
            bassBoost = null
        }
    }

    /**
     * Tears down transient AudioEffect handles when PlaybackService releases its ExoPlayer
     * without killing the process-wide singleton scopes or persisted settings binding.
     */
    fun onPlayerReleased() {
        releaseEffects()
        player = null
        audioSessionId = 0
    }

    fun release() {
        onPlayerReleased()
    }
}