# Audio Settings Implementation Plan

## Overview
Implement three audio settings as functional features (not placeholders):
- **Audio Output** — live output device list, active route detection, preferred device selection via ExoPlayer's DefaultAudioSink.setPreferredDevice
- **Equalizer** — android.media.audiofx.Equalizer on player's audio session; presets + band sliders, persisted
- **Audio Enhancements** — LoudnessEnhancer (toggle + gain), BassBoost (toggle + strength), persisted

All settings persisted in existing `settings` table via PlaybackStore.

## Global Constraints
- Language: Kotlin, Compose, Media3 ExoPlayer 1.3.0
- Audio effects on same process as PlaybackService (MediaSessionService)
- Persistence: PlaybackStore.getSetting/setSetting (NativeBridge → sqlite `settings` table)
- UI style: AudioboolBackground, GlassCard, SectionTitle, Slider (matches PlayerSheets.kt), BookPlayerTheme colors
- Navigation: MainActivity has boolean states like `showRepair` for each sub-screen; BackHandler dismisses
- Permission: `android.permission.MODIFY_AUDIO_SETTINGS` (normal, declared in manifest)
- AudioEngine singleton initialized in BookPlayerApp, wired to PlaybackService's ExoPlayer + DefaultAudioSink

---

## Task 1: Manifest Permission
**File:** `apps/android/app/src/main/AndroidManifest.xml`
**Acceptance:** `MODIFY_AUDIO_SETTINGS` permission declared in manifest. Build succeeds.

---

## Task 2: AudioEngine Singleton
**File:** `apps/android/app/src/main/kotlin/com/book/player/playback/AudioEngine.kt` (NEW)
**Dependencies:** PlaybackStore, ExoPlayer, DefaultAudioSink, audiofx classes
**Acceptance:**
- Object with StateFlow<AudioSettingsState> exposing all settings + output devices
- `init(context, playbackStore)` loads persisted settings, registers AudioDeviceCallback
- `onPlayerReady(player, sink?)`: stores ExoPlayer, DefaultAudioSink, registers onAudioSessionIdChanged
- `onSinkReady(sink)`: stores DefaultAudioSink, reapplies preferred output
- Effects lifecycle:
  - Equalizer: numberOfBands, setBandLevel, preset application (Flat, BassBoost, TrebleBoost, Vocal, Speech, Podcast, Soft, Custom), clamped to band range
  - LoudnessEnhancer: toggle, targetGain (0..500 mB)
  - BassBoost: toggle, strength (0..1000)
  - All effects recreate on audio session change (onAudioSessionIdChanged)
- `setEqPreset`, `setEqBand`, `setLoudnessEnabled`, `setLoudnessGain`, `setBassBoostEnabled`, `setBassBoostStrength` — update state, apply to effects, persist via store
- `setPreferredOutput(type: String?)` — updates state, persists, calls sink.setPreferredDevice
- Output devices: AudioDeviceCallback → refresh; filter GET_DEVICES_OUTPUTS to wired/bluetooth/speaker/usb/hdmi; dedupe by type; label with productName; active detection via isBluetoothA2dpOn/isWiredHeadsetOn/fallback speaker
- Clean release on service destroy: effects.release(), unregister callback

---

## Task 3: PlaybackService Integration
**File:** `apps/android/app/src/main/kotlin/com/book/player/playback/PlaybackService.kt`
**Acceptance:**
- Custom `PreferredDeviceRenderersFactory extends DefaultRenderersFactory` overrides `buildAudioSink` → calls `AudioEngine.onSinkReady(sink as DefaultAudioSink?)` and returns sink
- `ExoPlayer.Builder(this, renderersFactory).build()`
- `AudioEngine.onPlayerReady(player, sink?)` called after build
- Import AudioEngine

---

## Task 4: BookPlayerApp Initialization
**File:** `apps/android/app/src/main/kotlin/com/book/player/BookPlayerApp.kt`
**Acceptance:**
- In onCreate: `AudioEngine.init(this, repository)` after repository is created
- Import AudioEngine

---

## Task 5: EqualizerScreen
**File:** `apps/android/app/src/main/kotlin/com/book/player/ui/audio/EqualizerScreen.kt` (NEW)
**Package:** `com.book.player.ui.audio`
**Acceptance:**
- Composable: `EqualizerScreen(onBackClick: () -> Unit)`
- AudioboolBackground + GlassCard sections
- Header: "Equalizer" title + back button (IconButton with Icons.Default.ArrowBack → onBackClick)
- Current preset display (EqPreset.displayName)
- Preset chips: LazyRow with all EqPreset values (except Custom); selected highlight; onClick → AudioEngine.setEqPreset
- Band sliders: if bandCount > 0, LazyColumn with one Slider per band:
  - Label: frequency (Hz/kHz) from equalizer.getCenterFreq
  - Value: band level mB
  - Range: AudioEngine eqBandRange (e.g., -1500..1500)
  - onValueChange → AudioEngine.setEqBand(index, level)
  - Colors: BookPlayerTheme.colors.accentPrimary thumb/activeTrack
- Uses AudioEngine.state collectAsState for eqBands, eqPreset, eqBandCount, eqBandRange, eqFrequencies
- No ViewModel — directly uses AudioEngine singleton

---

## Task 6: AudioEnhancementsScreen
**File:** `apps/android/app/src/main/kotlin/com/book/player/ui/audio/AudioEnhancementsScreen.kt` (NEW)
**Package:** `com.book.player.ui.audio`
**Acceptance:**
- Composable: `AudioEnhancementsScreen(onBackClick: () -> Unit)`
- AudioboolBackground + GlassCard
- Header with back button
- **Loudness Enhancer** section:
  - Row: label "Loudness" + Switch (checked = loudnessEnabled, onCheckedChange → setLoudnessEnabled)
  - If enabled: Slider for gain (0..500 mB), label showing "Gain: X mB"
- **Bass Boost** section:
  - Row: label "Bass Boost" + Switch (checked = bassBoostEnabled, onCheckedChange → setBassBoostEnabled)
  - If enabled: Slider for strength (0..1000), label "Strength: X"
- Uses AudioEngine.state collectAsState for all fields

---

## Task 7: AudioOutputScreen
**File:** `apps/android/app/src/main/kotlin/com/book/player/ui/audio/AudioOutputScreen.kt` (NEW)
**Package:** `com.book.player.ui.audio`
**Acceptance:**
- Composable: `AudioOutputScreen(onBackClick: () -> Unit)`
- AudioboolBackground + GlassCard
- Header with back button
- Live output devices list: for each device in AudioEngine.state.outputDevices:
  - Row: device label, type icon (Bluetooth/Wired/Speaker/USB), "Active" badge if device.id == activeOutput, "Preferred" badge if device.id == preferredOutput
  - On click: AudioEngine.setPreferredOutput(device.id)
- Auto-refresh on AudioDeviceCallback (via StateFlow)
- Uses AudioEngine.state collectAsState

---

## Task 8: SettingsScreen Wiring
**File:** `apps/android/app/src/main/kotlin/com/book/player/ui/settings/SettingsScreen.kt`
**Acceptance:**
- Add params: `onAudioOutputClick`, `onEqualizerClick`, `onEnhancementsClick`
- Audio Output row: onClick = onAudioOutputClick, value = AudioEngine.state.activeOutput?.uppercase() ?: "Auto"
- Equalizer row: onClick = onEqualizerClick, value = AudioEngine.state.eqPreset.displayName
- Audio Enhancements row: onClick = onEnhancementsClick, remove trailing Switch, value = "On" if (loudnessEnabled or bassBoostEnabled) else "Off"
- Import AudioEngine; collect state in composable

---

## Task 9: MainActivity Navigation
**File:** `apps/android/app/src/main/kotlin/com/book/player/MainActivity.kt`
**Acceptance:**
- State: `showAudioOutput`, `showEqualizer`, `showEnhancements` (mutableStateOf(false))
- Each screen rendered in the content Box (like showRepair):
  - `if (showAudioOutput) { AudioOutputScreen(onBackClick = { showAudioOutput = false }) }`
  - `if (showEqualizer) { EqualizerScreen(onBackClick = { showEqualizer = false }) }`
  - `if (showEnhancements) { AudioEnhancementsScreen(onBackClick = { showEnhancements = false }) }`
- Each has `BackHandler { showX = false }`
- SettingsScreen callbacks set the corresponding boolean to true
- Import all three screen composables