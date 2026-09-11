package com.book.player.entitlement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the pure trial math in [computeEntitlementState].
 * EntitlementRepository itself needs a concrete BookPlayerRepository (JNI-backed),
 * so all trial-boundary behavior is covered through this pure core instead.
 */
class EntitlementTrialMathTest {

    private val firstLaunchAt = 1_700_000_000L
    private val day = 86_400L

    @Test
    fun `no stored first launch timestamp means full trial`() {
        val state = computeEntitlementState(null, nowSec = firstLaunchAt, stored = PurchaseState.TRIAL)

        assertEquals(PurchaseState.TRIAL, state.purchaseState)
        assertEquals(15, state.trialDaysRemaining)
        assertTrue(state.trialActive)
        assertTrue(state.isPro.not())
    }

    @Test
    fun `mid trial reports whole days remaining`() {
        val state = computeEntitlementState(firstLaunchAt, firstLaunchAt + 7 * day, PurchaseState.TRIAL)

        assertEquals(PurchaseState.TRIAL, state.purchaseState)
        assertEquals(8, state.trialDaysRemaining)
        assertTrue(state.trialActive)
    }

    @Test
    fun `one second before the boundary trial is still active with one day left`() {
        val state = computeEntitlementState(firstLaunchAt, firstLaunchAt + 15 * day - 1, PurchaseState.TRIAL)

        assertEquals(PurchaseState.TRIAL, state.purchaseState)
        assertEquals(1, state.trialDaysRemaining)
        assertTrue(state.trialActive)
    }

    @Test
    fun `trial expires exactly at fifteen full days`() {
        val state = computeEntitlementState(firstLaunchAt, firstLaunchAt + 15 * day, PurchaseState.TRIAL)

        assertEquals(PurchaseState.TRIAL_EXPIRED, state.purchaseState)
        assertEquals(0, state.trialDaysRemaining)
        assertFalse(state.trialActive)
    }

    @Test
    fun `expiry holds long after the boundary and never goes negative`() {
        val state = computeEntitlementState(firstLaunchAt, firstLaunchAt + 300 * day, PurchaseState.TRIAL)

        assertEquals(PurchaseState.TRIAL_EXPIRED, state.purchaseState)
        assertEquals(0, state.trialDaysRemaining)
    }

    @Test
    fun `clock earlier than first launch is clamped to a full trial`() {
        val state = computeEntitlementState(firstLaunchAt, firstLaunchAt - 10 * day, PurchaseState.TRIAL)

        assertEquals(PurchaseState.TRIAL, state.purchaseState)
        assertEquals(15, state.trialDaysRemaining)
    }

    @Test
    fun `pro purchase wins regardless of elapsed time`() {
        val expired = computeEntitlementState(firstLaunchAt, firstLaunchAt + 300 * day, PurchaseState.PRO)
        val midTrial = computeEntitlementState(firstLaunchAt, firstLaunchAt + 1 * day, PurchaseState.PRO)

        assertEquals(PurchaseState.PRO, expired.purchaseState)
        assertTrue(expired.isPro)
        assertEquals(PurchaseState.PRO, midTrial.purchaseState)
        assertTrue(midTrial.trialDaysRemaining > 0 || midTrial.isPro)
    }
}
