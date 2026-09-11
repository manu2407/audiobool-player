package com.book.player.entitlement

import com.book.player.repository.BookPlayerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lifecycle stage of the user's purchase entitlement.
 *
 * [TRIAL] — within the [EntitlementState.TRIAL_DAYS]-day window after first launch.
 * [TRIAL_EXPIRED] — trial window elapsed and no purchase recorded.
 * [PRO] — a valid license key has been activated; never downgraded.
 */
enum class PurchaseState { TRIAL, TRIAL_EXPIRED, PRO }

/**
 * Immutable snapshot of the entitlement state exposed to ViewModels/UI.
 *
 * @param firstLaunchAt Unix seconds of first launch, or null before it was ever persisted.
 * @param purchaseState Effective state after applying trial-expiry math on top of the stored value.
 * @param trialDaysRemaining Whole days left in the trial, clamped to 0..[TRIAL_DAYS].
 * @param trialConsent Null = undecided (first-launch consent dialog still needed),
 *   true = user accepted the 15-day trial, false = user declined it (lawful opt-in).
 */
data class EntitlementState(
    val firstLaunchAt: Long? = null,
    val purchaseState: PurchaseState = PurchaseState.TRIAL,
    val trialDaysRemaining: Int = TRIAL_DAYS.toInt(),
    val trialConsent: Boolean? = null,
) {
    val isPro: Boolean get() = purchaseState == PurchaseState.PRO

    /** True only while the user may still use Pro features for free. */
    val trialActive: Boolean get() = purchaseState == PurchaseState.TRIAL && trialDaysRemaining > 0

    /** Null until the user has explicitly accepted or declined the trial — legal gate. */
    val needsConsent: Boolean get() = trialConsent == null

    companion object {
        const val TRIAL_DAYS = 15L
        const val SECONDS_PER_DAY = 86_400L
    }
}

/**
 * Pure trial-math core of [EntitlementRepository.refresh]; extracted so it can be unit tested
 * without a backing store or Android runtime.
 *
 * Rules:
 * - If the user explicitly declined the trial ([trialConsent] == false) the state is always
 *   [TRIAL_EXPIRED] regardless of timestamps — the lawful opt-in gate.
 * - Otherwise a stored [PurchaseState.PRO] always wins, regardless of elapsed time.
 * - The trial expires at exactly [EntitlementState.TRIAL_DAYS] full days after [firstLaunchAtSec]
 *   (i.e. elapsed >= TRIAL_DAYS * 86_400 seconds).
 * - A clock earlier than [firstLaunchAtSec] (rollback, skew) is treated as day zero: full trial.
 * - A null [firstLaunchAtSec] means "never launched": full trial, no expiry.
 */
internal fun computeEntitlementState(
    firstLaunchAtSec: Long?,
    nowSec: Long,
    stored: PurchaseState,
    trialConsent: Boolean? = null,
): EntitlementState {
    // A Pro license always wins — even for users who declined the trial.
    if (stored == PurchaseState.PRO) {
        return EntitlementState(firstLaunchAtSec, PurchaseState.PRO, 0, trialConsent)
    }
    if (trialConsent == false) {
        return EntitlementState(firstLaunchAtSec, PurchaseState.TRIAL_EXPIRED, 0, trialConsent)
    }
    val trialLengthSec = EntitlementState.TRIAL_DAYS * EntitlementState.SECONDS_PER_DAY
    val elapsedSec = firstLaunchAtSec?.let { nowSec - it }
    val effective = when {
        elapsedSec != null && elapsedSec >= trialLengthSec -> PurchaseState.TRIAL_EXPIRED
        else -> PurchaseState.TRIAL
    }
    val daysRemaining = elapsedSec
        ?.let { (EntitlementState.TRIAL_DAYS - it / EntitlementState.SECONDS_PER_DAY).coerceIn(0L, EntitlementState.TRIAL_DAYS).toInt() }
        ?: EntitlementState.TRIAL_DAYS.toInt()
    return EntitlementState(firstLaunchAtSec, effective, daysRemaining, trialConsent)
}

/**
 * Owns the trial clock and purchase state, persisted through the SQLite key-value store
 * (`getSetting`/`setSetting`) so entitlement survives reinstalls-with-data and device reboots.
 *
 * All suspend functions are safe to call from any dispatcher; settings access hops to IO.
 */
class EntitlementRepository(
    private val repository: BookPlayerRepository,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow(EntitlementState())
    val state: StateFlow<EntitlementState> = _state.asStateFlow()

    /**
     * Lawful init — no longer seeds the trial clock without consent. It just loads the
     * persisted state. Call on every app launch. The clock is seeded only inside
     * [recordTrialConsent] when the user explicitly accepts the trial.
     */
    suspend fun initializeOnFirstLaunch() {
        refresh()
    }

    /**
     * Records the user's explicit answer to the trial-consent dialog (legal opt-in).
     *
     * @return true if the state changed.
     */
    suspend fun recordTrialConsent(accepted: Boolean): Boolean {
        repository.setSetting(KEY_TRIAL_CONSENT, accepted.toString())
        if (accepted) {
            if (repository.getSetting(KEY_FIRST_LAUNCH_AT) == null) {
                repository.setSetting(KEY_FIRST_LAUNCH_AT, (clockMillis() / 1000L).toString())
            }
        } else {
            // Declined → mark as expired without starting the clock so no free trial days accrue.
            if (repository.getSetting(KEY_PURCHASE_STATE) == null) {
                repository.setSetting(KEY_PURCHASE_STATE, PurchaseState.TRIAL_EXPIRED.name)
            }
        }
        refresh()
        return true
    }

    /**
     * Re-reads persisted entitlement keys and recomputes the effective state.
     * Corrupt values degrade safely: unparseable timestamps count as "never launched"
     * and unparseable purchase states as [PurchaseState.TRIAL].
     */
    suspend fun refresh() {
        val nowSec = clockMillis() / 1000L
        val firstLaunchAt = repository.getSetting(KEY_FIRST_LAUNCH_AT)?.toLongOrNull()
        val stored = repository.getSetting(KEY_PURCHASE_STATE)
            ?.let { runCatching { PurchaseState.valueOf(it) }.getOrNull() }
            ?: PurchaseState.TRIAL
        val trialConsent = repository.getSetting(KEY_TRIAL_CONSENT)?.let {
            when (it.lowercase(Locale.US)) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }
        _state.value = computeEntitlementState(firstLaunchAt, nowSec, stored, trialConsent)
    }

    private fun todayStamp(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(clockMillis()))

    /** Once per calendar day when trial is decided + expired/declined + not Pro. */
    suspend fun shouldShowDailyWhyPro(): Boolean {
        val s = _state.value
        if (s.isPro || s.needsConsent || s.trialActive) return false
        return repository.getSetting(KEY_WHYPRO_LAST_DATE) != todayStamp()
    }

    suspend fun markWhyProShownToday() {
        repository.setSetting(KEY_WHYPRO_LAST_DATE, todayStamp())
    }

    /**
     * DEV STUB — real Ed25519 verification lands with Play Billing / license-key
     * channel (features.md P1). Only keys starting with "DEV-" (plus at least four
     * more characters) unlock Pro for local testing; everything else is rejected.
     *
     * @return true iff the key was accepted and Pro was activated.
     */
    suspend fun activateLicenseKey(rawKey: String): Boolean {
        val key = rawKey.trim().uppercase()
        val valid = key.startsWith("DEV-") && key.length >= 8
        if (valid) {
            repository.setSetting(KEY_LICENSE_KEY, key)
            repository.setSetting(KEY_PURCHASE_STATE, PurchaseState.PRO.name)
            refresh()
        }
        return valid
    }

    /** True iff a Pro license is active. */
    fun isPro(): Boolean = _state.value.isPro

    /**
     * The single gate ViewModels/UI should consult before exposing a paid feature:
     * allowed while a Pro license is active OR the trial is still running.
     */
    fun canUseProFeature(): Boolean = _state.value.isPro || _state.value.trialActive

    companion object {
        const val KEY_FIRST_LAUNCH_AT = "entitlement_first_launch_at"
        const val KEY_PURCHASE_STATE = "entitlement_purchase_state"
        const val KEY_LICENSE_KEY = "entitlement_license_key"
        const val KEY_TRIAL_CONSENT = "entitlement_trial_consent"
        const val KEY_WHYPRO_LAST_DATE = "entitlement_whypro_last_date"
    }
}
