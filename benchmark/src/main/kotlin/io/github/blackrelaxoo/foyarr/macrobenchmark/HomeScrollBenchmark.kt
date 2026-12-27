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

/**
 * Moving through the home screen with the remote. The brief's target: at most 5 % slow frames
 * while a direction key is held (frameOverrunMs above 0 counts as slow).
 */
@RunWith(AndroidJUnit4::class)
class HomeScrollBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Before fun signedIn() = signIn()

    @Test
    fun browseHome() = rule.measureRepeated(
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
        browseHome()
    }
}
