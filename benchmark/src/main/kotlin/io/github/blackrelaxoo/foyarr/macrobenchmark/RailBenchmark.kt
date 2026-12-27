package io.github.blackrelaxoo.foyarr.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The navigation rail sliding open and shut over the home screen. */
@RunWith(AndroidJUnit4::class)
class RailBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Before fun signedIn() = signIn()

    @Test
    fun useRail() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()) + ownWork(),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            openHome()
        },
    ) {
        useRail()
    }
}
