package com.book.player.playback

import android.os.Handler
import android.os.Looper
import com.book.player.repository.BookPlayerRepository

/**
 * Actions a headset/Bluetooth button click pattern can trigger.
 */
enum class MediaButtonAction(val displayName: String) {
    PLAY_PAUSE("Play / Pause"),
    SKIP_FORWARD_30("Skip +30s"),
    SKIP_BACK_15("Skip -15s"),
    NEXT_CHAPTER("Next Chapter"),
    PREV_CHAPTER("Previous Chapter"),
    CYCLE_SPEED("Cycle Speed")
}

/** Which click count a mapping belongs to (settings key per slot). */
enum class MediaButtonSlot(val settingsKey: String, val label: String) {
    SINGLE("media_button_action_single", "Single Click"),
    DOUBLE("media_button_action_double", "Double Click"),
    TRIPLE("media_button_action_triple", "Triple Click")
}

/**
 * In-memory cache of the three slot mappings.
 *
 * Threading choice: settings are read once at service start ([load]) and updated
 * synchronously in [set] whenever the remap screen persists a change, so the
 * button hot path never blocks on I/O and can decide synchronously whether
 * click disambiguation is even needed. Reads happen on the main thread only;
 * [BookPlayerRepository] internally dispatches persistence to Dispatchers.IO.
 */
object MediaButtonSettings {
    val DEFAULT_SINGLE = MediaButtonAction.PLAY_PAUSE
    val DEFAULT_DOUBLE = MediaButtonAction.SKIP_FORWARD_30
    val DEFAULT_TRIPLE = MediaButtonAction.SKIP_BACK_15

    @Volatile var single: MediaButtonAction = DEFAULT_SINGLE
        private set
    @Volatile var double: MediaButtonAction = DEFAULT_DOUBLE
        private set
    @Volatile var triple: MediaButtonAction = DEFAULT_TRIPLE
        private set

    suspend fun load(repository: BookPlayerRepository) {
        single = repository.getSetting(MediaButtonSlot.SINGLE.settingsKey).toActionOrDefault(DEFAULT_SINGLE)
        double = repository.getSetting(MediaButtonSlot.DOUBLE.settingsKey).toActionOrDefault(DEFAULT_DOUBLE)
        triple = repository.getSetting(MediaButtonSlot.TRIPLE.settingsKey).toActionOrDefault(DEFAULT_TRIPLE)
    }

    /** Updates the live cache immediately, then persists. */
    suspend fun set(repository: BookPlayerRepository, slot: MediaButtonSlot, action: MediaButtonAction) {
        when (slot) {
            MediaButtonSlot.SINGLE -> single = action
            MediaButtonSlot.DOUBLE -> double = action
            MediaButtonSlot.TRIPLE -> triple = action
        }
        repository.setSetting(slot.settingsKey, action.name)
    }

    /**
     * True when a second/third click could resolve to a different action than the
     * first, i.e. we must buffer before firing the single-click action. When all
     * slots share one mapping there is nothing to disambiguate and clicks can fire
     * with zero latency.
     */
    fun needsClickWindow(): Boolean =
        !(single == double && double == triple)

    fun actionFor(clickCount: Int): MediaButtonAction = when (clickCount.coerceAtMost(3)) {
        1 -> single
        2 -> double
        else -> triple
    }

    private fun String?.toActionOrDefault(default: MediaButtonAction): MediaButtonAction =
        this?.let { value -> MediaButtonAction.entries.firstOrNull { it.name == value } } ?: default
}

/**
 * Translates raw headset-button presses into single/double/triple click actions.
 *
 * Click timing semantics: a rolling window of [CLICK_WINDOW_MS] counted from the
 * LAST press — each new press restarts the timer, so leisurely double-taps still
 * register and resolution fires [CLICK_WINDOW_MS] after the final press of a burst.
 * Bursts longer than 3 clicks clamp to the triple action.
 *
 * Latency tradeoff (inherent to N-click detection): the first press cannot be
 * resolved until it is known no second press is coming, so a configured
 * single-click PLAY_PAUSE fires up to ~350 ms late when the double/triple slots
 * hold different actions. Mitigations implemented:
 *  1. Zero-latency fast path — if all three slots map to the same action,
 *     every press executes immediately (nothing to disambiguate).
 *  2. Discrete KEYCODE_MEDIA_PLAY / KEYCODE_MEDIA_PAUSE keys (sent by some BT
 *     headsets instead of the toggle code) are NOT intercepted by the service,
 *     so they keep the instant default play/pause behaviour.
 *  3. The window is kept tight at 350 ms; a pending single press is cancelled
 *     (never executed late AND then re-executed) as soon as a second press
 *     escalates the burst, so users never see a ghost toggle followed by a skip.
 * Must be used from the main thread (same thread as the ExoPlayer instance).
 */
class MediaButtonRouter(private val onAction: (MediaButtonAction) -> Unit) {

    private val handler = Handler(Looper.getMainLooper())
    private var clickCount = 0

    private val resolveRunnable = Runnable { resolve() }

    /** Feed one physical button press (already de-bounced from KeyEvent repeats). */
    fun onButtonClick() {
        clickCount++
        if (!MediaButtonSettings.needsClickWindow()) {
            // Fast path: all slots identical — fire instantly, no buffering latency.
            val action = MediaButtonSettings.actionFor(1)
            reset()
            onAction(action)
            return
        }
        // Rolling window: restart the countdown from this press.
        handler.removeCallbacks(resolveRunnable)
        handler.postDelayed(resolveRunnable, CLICK_WINDOW_MS)
    }

    /** Drops any pending unresolved burst (e.g. on service teardown). */
    fun cancel() {
        reset()
    }

    private fun resolve() {
        val count = clickCount
        reset()
        onAction(MediaButtonSettings.actionFor(count))
    }

    private fun reset() {
        handler.removeCallbacks(resolveRunnable)
        clickCount = 0
    }

    companion object {
        private const val CLICK_WINDOW_MS = 350L
    }
}
