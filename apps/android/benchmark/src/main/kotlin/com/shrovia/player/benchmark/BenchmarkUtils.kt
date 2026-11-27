package com.shrovia.player.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.UiDevice
import androidx.test.platform.app.InstrumentationRegistry

val MacrobenchmarkScope.device: UiDevice
    get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
