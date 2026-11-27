package com.shrovia.player.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Baseline Profile generator — run once per release, then copy
 * `app/src/main/baseline-prof.txt` into the app module so cold start
 * jumps skip JIT warm-up. Docs: https://d.android.com/studio/profile/baselineprofile
 *
 *  ./gradlew :baselineprofile:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.shrovia.player.baselineprofile.BaselineProfileGenerator
 *  adb pull /storage/emulated/0/Android/media/com.shrovia.player/.../baseline-prof.txt app/src/main/
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        packageName = "com.SHROVIA.player",
        includeInStartupProfile = true
    ) {
        pressHome()
        startActivityAndWait()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.wait(Until.hasObject(By.text("Library")), 5000)
        device.waitForIdle()
        // Exercise critical user journey so AOT covers it:
        // Library -> Settings -> Player (empty) -> Library tab switches
        listOf("Settings", "Player", "History", "Library").forEach { tab ->
            device.findObject(By.text(tab))?.click()
            device.waitForIdle(); Thread.sleep(180)
        }
        // Touch search (TextField + filtering hot path)
        device.findObject(By.text("Search books, authors, or chapters..."))?.click()
        device.waitForIdle()
    }
}
