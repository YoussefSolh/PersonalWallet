package com.youssefsolh.personalwallet.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * How long it takes from the tap on the icon until Home is there with the data of ten years, and how smoothly the long
 * list scrolls. Without any profile, as after an update that nobody has prepared Android for, and with the one that
 * comes with the app.
 */
@RunWith(Parameterized::class)
class StartBenchmark(private val withProfile: Boolean) {

    @get:Rule
    val rule = MacrobenchmarkRule()

    private val compilation =
        if (withProfile) CompilationMode.Partial(BaselineProfileMode.Require) else CompilationMode.None()

    @Before
    fun fill() = fillTheApp()

    /** The app is not running. */
    @Test
    fun cold() = start(StartupMode.COLD)

    /** The app is still in memory, but was left with Back. */
    @Test
    fun warm() = start(StartupMode.WARM)

    private fun start(mode: StartupMode) = rule.measureRepeated(
        packageName = APP,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilation,
        startupMode = mode,
        iterations = STARTS,
        setupBlock = { pressHome() }
    ) { openHome() }

    @Test
    fun scrolling() = rule.measureRepeated(
        packageName = APP,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilation,
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            pressHome()
            openHome()
            tap("Transactions")
            waitFor(By.text("Today"))
        }
    ) { scrollDown(6) }

    companion object {
        /** An emulator is not as steady as a phone. */
        private const val STARTS = 15

        @JvmStatic
        @Parameterized.Parameters(name = "withProfile={0}")
        fun compilations() = listOf(false, true)
    }
}
