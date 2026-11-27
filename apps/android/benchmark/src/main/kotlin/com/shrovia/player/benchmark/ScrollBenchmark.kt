package com.shrovia.player.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Scroll / composition jank benchmark.
 *
 * BENCHMARKS.md buckets covered:
 *  - Library browsing: scroll smoothness on large libraries
 *  - Startup stillness-before-climax: Library composition should not jank when 100s of items compose
 *
 * On an empty library (no folder picked) we still measure the header + chips + empty state composition;
 * once books are present the same test covers LazyVerticalGrid performance.
 * For deterministic results, push a few dummy books into the DB before running (see LibrarySeed helper below).
 */
@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun libraryScroll_default() = scroll(CompilationMode.DEFAULT)

    @Test
    fun libraryScroll_noCompilation() = scroll(CompilationMode.None())

    private fun scroll(compilation: CompilationMode) = rule.measureRepeated(
        packageName = StartupBenchmark.PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilation,
        startupMode = androidx.benchmark.macro.StartupMode.WARM,
        iterations = 5
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("Library")), 5000)
        device.waitForIdle()
        // Give Compose one frame
        Thread.sleep(400)
        // Repeated vertical flings on the library LazyVerticalGrid / LazyColumn
        val list = device.findObject(By.res("android:id/content"))
        val target = if (list != null) list else device.findObject(By.text("Library"))
        repeat(4) {
            // fling down then up; FrameTimingMetric captures p50/p90/p95/p99 + Jank %
            device.findObject(By.res("android:id/content"))?.fling(Direction.DOWN, 4500)
                ?: device.swipe(700, 1800, 700, 600, 8)
            Thread.sleep(350)
            device.findObject(By.res("android:id/content"))?.fling(Direction.UP, 4500)
                ?: device.swipe(700, 600, 700, 1800, 8)
            Thread.sleep(350)
        }
        device.waitForIdle()
    }
}
