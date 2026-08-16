package com.book.player.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.book.player.repository.PlaybackStore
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
    private const val SETTING_PREFERRED_OUTPUT = "audio_preferred_output"

    private var context: Context? = null
    private var playbackStore: PlaybackStore? = null

    private var player: ExoPlayer? = null
    private var audioSink: DefaultAudioSink? = null
    private var audioSessionId = 0

    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null

    private var _eqBandCount = 0
    private var _eqBandRange = 0..0
    private var _eqFrequencies = IntArray(0)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val audioManager: AudioManager
        get() = context?.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputDevices()
        }
    }

    private val _eqPreset = MutableStateFlow<EqPreset>(EqPreset.Flat)
    private val _eqBands = MutableStateFlow<IntArray>(intArrayOf())
    private val _loudnessEnabled = MutableStateFlow<Boolean>(false)
    private val _loudnessGain = MutableStateFlow<Int>(0)
    private val _bassBoostEnabled = MutableStateFlow<Boolean>(false)
    private val _bassBoostStrength = MutableStateFlow<Int>(0)
    private val _preferredOutput = MutableStateFlow<String?>(null)
    private val _outputDevices = MutableStateFlow<List<OutputDevice>>(emptyList())
    private val _activeOutput = MutableStateFlow<String?>(null)

    val eqPreset: StateFlow<EqPreset> = _eqPreset.asStateFlow()
    val eqBands: StateFlow<IntArray> = _eqBands.asStateFlow()
    val loudnessEnabled: StateFlow<Boolean> = _loudnessEnabled.asStateFlow()
    val loudnessGain: StateFlow<Int> = _loudnessGain.asStateFlow()
    val bassBoostEnabled: StateFlow<Boolean> = _bassBoostEnabled.asStateFlow()
    val bassBoostStrength: StateFlow<Int> = _bassBoostStrength.asStateFlow()
    val preferredOutput: StateFlow<String?> = _preferredOutput.asStateFlow()
    val outputDevices: StateFlow<List<OutputDevice>> = _outputDevices.asStateFlow()
    val activeOutput: StateFlow<String?> = _activeOutput.asStateFlow()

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
        val preferredOutput: String?,
        val outputDevices: List<OutputDevice>,
        val activeOutput: String?,
        val eqBandCount: Int,
        val eqBandRange: IntRange,
        val eqFrequencies: IntArray
    )

    val state: StateFlow<AudioSettingsState> = combine(
        listOf<kotlinx.coroutines.flow.Flow<Any?>>(
            _eqPreset, _eqBands, _loudnessEnabled, _loudnessGain,
            _bassBoostEnabled, _bassBoostStrength, _preferredOutput,
            _outputDevices, _activeOutput
        )
    ) { values ->
        AudioSettingsState(
            eqPreset = values[0] as EqPreset,
            eqBands = values[1] as IntArray,
            loudnessEnabled = values[2] as Boolean,
            loudnessGain = values[3] as Int,
            bassBoostEnabled = values[4] as Boolean,
            bassBoostStrength = values[5] as Int,
            preferredOutput = values[6] as String?,
            outputDevices = values[7] as List<OutputDevice>,
            activeOutput = values[8] as String?,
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
        preferredOutput = null,
        outputDevices = emptyList(),
        activeOutput = null,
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
        Podcast("Podcast"),
        Soft("Soft"),
        Custom("Custom")
    }

    data class OutputDevice(
        val id: Int,
        val type: String,
        val label: String,
        val isActive: Boolean
    )

    fun init(ctx: Context, store: PlaybackStore) {
        context = ctx.applicationContext
        playbackStore = store

        storeScope.launch { loadSettings() }
        registerDeviceCallback()
        refreshOutputDevices()
    }

    fun onPlayerReady(exoPlayer: ExoPlayer, sink: DefaultAudioSink?) {
        player = exoPlayer
        audioSink = sink

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(sessionId: Int) {
                if (sessionId != 0 && sessionId != audioSessionId) {
                    audioSessionId = sessionId
                    scope.launch { recreateEffects() }
                }
            }
        })

        if (exoPlayer.audioSessionId != 0) {
            audioSessionId = exoPlayer.audioSessionId
            scope.launch { recreateEffects() }
        }
    }

    fun onSinkReady(sink: DefaultAudioSink) {
        audioSink = sink
        _preferredOutput.value?.let { applyPreferredOutput(it) }
    }

    private suspend fun loadSettings() {
        playbackStore?.let { store ->
            try {
                val presetStr = store.getSetting(SETTING_EQ_PRESET) ?: EqPreset.Flat.name
                _eqPreset.value = EqPreset.values().firstOrNull { it.name == presetStr } ?: EqPreset.Flat

                val bandsStr = store.getSetting(SETTING_EQ_BANDS)
                if (bandsStr != null) {
                    _eqBands.value = bandsStr.split(",").map { it.toInt() }.toIntArray()
                }

                _loudnessEnabled.value = store.getSetting(SETTING_LOUDNESS_ENABLED)?.toBoolean() ?: false
                _loudnessGain.value = store.getSetting(SETTING_LOUDNESS_GAIN)?.toInt() ?: 0
                _bassBoostEnabled.value = store.getSetting(SETTING_BASS_BOOST_ENABLED)?.toBoolean() ?: false
                _bassBoostStrength.value = store.getSetting(SETTING_BASS_BOOST_STRENGTH)?.toInt() ?: 0
                _preferredOutput.value = store.getSetting(SETTING_PREFERRED_OUTPUT)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load audio settings", e)
            }
        }
    }

    private fun registerDeviceCallback() {
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    private fun unregisterDeviceCallback() {
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
    }

    private fun refreshOutputDevices() {
        scope.launch {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val filtered = mutableListOf<OutputDevice>()
            val seenTypes = mutableSetOf<String>()

            for (device in devices) {
                val type = when (device.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_LINE_ANALOG,
                    AudioDeviceInfo.TYPE_USB_DEVICE,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_USB_ACCESSORY -> "wired"
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER -> "bluetooth"
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "speaker"
                    AudioDeviceInfo.TYPE_HDMI,
                    AudioDeviceInfo.TYPE_HDMI_ARC -> "hdmi"
                    else -> continue
                }

                if (type in seenTypes) continue
                seenTypes.add(type)

                val label = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: type.capitalize()
                val isActive = when (type) {
                    "bluetooth" -> audioManager.isBluetoothA2dpOn
                    "wired" -> audioManager.isWiredHeadsetOn
                    else -> type == "speaker"
                }

                filtered.add(OutputDevice(device.id, type, label, isActive))
            }

            _outputDevices.value = filtered

            val currentActive = _activeOutput.value
            val stillExists = filtered.any { it.type == currentActive }
            if (!stillExists) {
                val fallback = filtered.firstOrNull { it.isActive }?.type ?: filtered.firstOrNull()?.type ?: "speaker"
                _activeOutput.value = fallback
            }
        }
    }

    private suspend fun recreateEffects() {
        releaseEffects()

        if (audioSessionId == 0) return

        try {
            equalizer = Equalizer(0, audioSessionId)
            equalizer?.enabled = true
            _eqBandCount = (equalizer?.numberOfBands ?: 0).toInt()
            if (_eqBandCount > 0) {
                val bandLevelRange = equalizer?.bandLevelRange
                if (bandLevelRange != null) {
                    _eqBandRange = bandLevelRange[0].toInt()..bandLevelRange[1].toInt()
                }
                _eqFrequencies = IntArray(_eqBandCount) { i -> equalizer?.getCenterFreq((i).toShort()) ?: 0 }
                applyEqSettings()
            }

            try {
                loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                loudnessEnhancer?.enabled = _loudnessEnabled.value
                _loudnessGain.value.let { loudnessEnhancer?.setTargetGain(it) }
            } catch (e: Exception) {
                Log.w(TAG, "LoudnessEnhancer not available", e)
                loudnessEnhancer = null
            }

            try {
                bassBoost = BassBoost(0, audioSessionId)
                bassBoost?.enabled = _bassBoostEnabled.value
                _bassBoostStrength.value.let { bassBoost?.setStrength(it.toShort()) }
            } catch (e: Exception) {
                Log.w(TAG, "BassBoost not available", e)
                bassBoost = null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create audio effects", e)
            releaseEffects()
        }
    }

    private fun applyEqSettings() {
        equalizer?.let { eq ->
            when (_eqPreset.value) {
                EqPreset.Flat -> applyFlatPreset(eq)
                EqPreset.BassBoost -> applyBassBoostPreset(eq)
                EqPreset.TrebleBoost -> applyTrebleBoostPreset(eq)
                EqPreset.Vocal -> applyVocalPreset(eq)
                EqPreset.Speech -> applySpeechPreset(eq)
                EqPreset.Podcast -> applyPodcastPreset(eq)
                EqPreset.Soft -> applySoftPreset(eq)
                EqPreset.Custom -> applyCustomBands(eq)
            }
        }
    }

    private fun applyFlatPreset(eq: Equalizer) {
        for (i in 0 until _eqBandCount) {
            eq.setBandLevel((i).toShort(), 0.toShort())
        }
        _eqBands.value = IntArray(_eqBandCount) { 0 }
    }

    private fun applyBassBoostPreset(eq: Equalizer) {
        val levels = IntArray(_eqBandCount)
        val half = _eqBandCount / 2
        for (i in 0 until _eqBandCount) {
            val level = if (i < half) {
                (600 - (i * 1200 / _eqBandCount)).coerceIn(_eqBandRange)
            } else {
                0
            }
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    private fun applyTrebleBoostPreset(eq: Equalizer) {
        val levels = IntArray(_eqBandCount)
        val half = _eqBandCount / 2
        for (i in 0 until _eqBandCount) {
            val level = if (i >= half) {
                (600 - ((_eqBandCount - 1 - i) * 1200 / _eqBandCount)).coerceIn(_eqBandRange)
            } else {
                0
            }
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    private fun applyVocalPreset(eq: Equalizer) {
        val levels = IntArray(_eqBandCount)
        val center = _eqBandCount / 2
        for (i in 0 until _eqBandCount) {
            val dist = kotlin.math.abs(i - center)
            val level = when {
                dist == 0 -> 400
                dist == 1 -> 200
                dist <= 2 -> 100
                else -> 0
            }.coerceIn(_eqBandRange)
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    private fun applySpeechPreset(eq: Equalizer) {
        val levels = IntArray(_eqBandCount)
        for (i in 0 until _eqBandCount) {
            val freq = if (i < _eqFrequencies.size) _eqFrequencies[i] else 0
            val level = when {
                freq in 300..3000 -> 300
                freq in 150..4000 -> 100
                else -> 0
            }.coerceIn(_eqBandRange)
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    private fun applyPodcastPreset(eq: Equalizer) {
        val levels = IntArray(_eqBandCount)
        for (i in 0 until _eqBandCount) {
            val freq = if (i < _eqFrequencies.size) _eqFrequencies[i] else 0
            val level = when {
                freq in 100..200 -> -200
                freq in 200..800 -> 200
                freq in 2000..6000 -> 100
                else -> 0
            }.coerceIn(_eqBandRange)
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
    }

    private fun applySoftPreset(eq: Equalizer) {
        val levels = IntArray(_eqBandCount)
        for (i in 0 until _eqBandCount) {
            val freq = if (i < _eqFrequencies.size) _eqFrequencies[i] else 0
            val level = when {
                freq < 200 -> -300
                freq in 2000..8000 -> -200
                else -> 0
            }.coerceIn(_eqBandRange)
            eq.setBandLevel((i).toShort(), level.toShort())
            levels[i] = level
        }
        _eqBands.value = levels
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
            if (preset != EqPreset.Custom) {
                applyEqSettings()
            }
        }
    }

    fun setEqBand(index: Int, level: Int) {
        if (index < 0 || index >= _eqBandCount) return
        val clamped = level.coerceIn(_eqBandRange)
        val bands = _eqBands.value.toMutableList()
        bands[index] = clamped
        _eqBands.value = bands.toIntArray()
        equalizer?.setBandLevel((index).toShort(), clamped.toShort())
        scope.launch {
            playbackStore?.setSetting(SETTING_EQ_BANDS, _eqBands.value.joinToString(","))
            if (_eqPreset.value != EqPreset.Custom) {
                _eqPreset.value = EqPreset.Custom
                playbackStore?.setSetting(SETTING_EQ_PRESET, EqPreset.Custom.name)
            }
        }
    }

    fun setLoudnessEnabled(enabled: Boolean) {
        _loudnessEnabled.value = enabled
        loudnessEnhancer?.enabled = enabled
        scope.launch { playbackStore?.setSetting(SETTING_LOUDNESS_ENABLED, enabled.toString()) }
    }

    fun setLoudnessGain(gain: Int) {
        val clamped = gain.coerceIn(0, 500)
        _loudnessGain.value = clamped
        loudnessEnhancer?.setTargetGain(clamped)
        scope.launch { playbackStore?.setSetting(SETTING_LOUDNESS_GAIN, clamped.toString()) }
    }

    fun setBassBoostEnabled(enabled: Boolean) {
        _bassBoostEnabled.value = enabled
        bassBoost?.enabled = enabled
        scope.launch { playbackStore?.setSetting(SETTING_BASS_BOOST_ENABLED, enabled.toString()) }
    }

    fun setBassBoostStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _bassBoostStrength.value = clamped
        bassBoost?.setStrength(clamped.toShort())
        scope.launch { playbackStore?.setSetting(SETTING_BASS_BOOST_STRENGTH, clamped.toString()) }
    }

    fun setPreferredOutput(type: String?) {
        _preferredOutput.value = type
        scope.launch { playbackStore?.setSetting(SETTING_PREFERRED_OUTPUT, type ?: "") }
        type?.let { applyPreferredOutput(it) }
    }

    private fun applyPreferredOutput(type: String) {
        audioSink?.let { sink ->
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val target = devices.find { getDeviceType(it) == type }
            target?.let { sink.setPreferredDevice(it) }
        }
    }

    private fun getDeviceType(device: AudioDeviceInfo): String {
        return when (device.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "wired"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> "bluetooth"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "speaker"
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC -> "hdmi"
            else -> "unknown"
        }
    }

    private fun releaseEffects() {
        equalizer?.run {
            enabled = false
            release()
            equalizer = null
        }
        loudnessEnhancer?.run {
            enabled = false
            release()
            loudnessEnhancer = null
        }
        bassBoost?.run {
            enabled = false
            release()
            bassBoost = null
        }
        _eqBandCount = 0
        _eqBandRange = 0..0
        _eqFrequencies = IntArray(0)
    }

    fun release() {
        releaseEffects()
        unregisterDeviceCallback()
        scope.cancel()
        storeScope.cancel()
        player = null
        audioSink = null
        audioSessionId = 0
        context = null
        playbackStore = null
    }
}