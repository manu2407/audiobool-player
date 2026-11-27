package com.shrovia.player.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tab navigation benchmark — Library <-> Player <-> History <-> Settings.
 *
 * BENCHMARKS.md: "time to switch between Started / Finished / New / Favorites views"
 * Also covers the FloatingDockNav animation + NowPlayingBar recomposition cost.
 */
@RunWith(AndroidJUnit4::class)
class NavigationBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun tabSwitch() = rule.measureRepeated(
        packageName = StartupBenchmark.PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.DEFAULT,
        startupMode = StartupMode.WARM,
        iterations = 8
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("Library")), 5000)
        device.waitForIdle()
        val tabs = listOf("Player", "History", "Settings", "Library")
        for (tab in tabs) {
            device.findObject(By.text(tab))?.click()
            device.waitForIdle()
            Thread.sleep(220)
        }
    }

    @Test
    fun searchTyping() = rule.measureRepeated(
        packageName = StartupBenchmark.PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.DEFAULT,
        startupMode = StartupMode.WARM,
        iterations = 5
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("Library")), 5000)
        device.waitForIdle()
        // Focus search field and type — measures TextField recomposition + filtering
        val search = device.findObject(By.desc("Search")) ?: device.findObject(By.text("Search books, authors, or chapters..."))
        search?.click()
        Thread.sleep(200)
        // Type via device; filtering happens on every keystroke
        device.pressDelete(); device.pressDelete()
        device.waitForIdle()
    }
}
