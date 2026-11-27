package com.shrovia.player.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Startup benchmark — the gate from BENCHMARKS.md §3 and features.md P0 cold-start budget.
 *
 * Budgets (from BENCHMARKS.md):
 *  cold  < 1.5 s   (features.md wants < 2.0 s to interactive library)
 *  warm  < 0.5 s
 *
 * Run on emulator via:
 *   ./gradlew :benchmark:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.shrovia.player.benchmark.StartupBenchmark
 *
 * Or via shell harness: bash benchmark.sh
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun coldStartup_defaultCompilation() = startup(StartupMode.COLD, CompilationMode.DEFAULT)

    @Test
    fun coldStartup_noneCompilation() = startup(StartupMode.COLD, CompilationMode.None())

    @Test
    fun warmStartup() = startup(StartupMode.WARM, CompilationMode.DEFAULT)

    @Test
    fun hotStartup() = startup(StartupMode.HOT, CompilationMode.DEFAULT)

    /** Cold startup with frame timing — catches jank during first composition. */
    @Test
    fun coldStartupWithFrames() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
        compilationMode = CompilationMode.DEFAULT,
        startupMode = StartupMode.COLD,
        iterations = 5
    ) {
        pressHome()
        startActivityAndWait()
        device.waitForIdle()
        // Library should be visible — best-effort wait for a known text to avoid measuring empty frame
        device.wait(Until.hasObject(By.text("Library")), 3000)
    }

    private fun startup(mode: StartupMode, compilation: CompilationMode) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilation,
        startupMode = mode,
        iterations = 5
    ) {
        pressHome()
        startActivityAndWait()
    }

    companion object { const val PACKAGE = "com.SHROVIA.player" }
}
