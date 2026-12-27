package io.github.blackrelaxoo.foyarr.macrobenchmark

import android.os.SystemClock
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold start with and without the baseline profile, twice over: up to the first frame, which may be
 * the start screen, and until the home screen shows posters, which is what a person waits for.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Before fun signedIn() = signIn()

    @Test fun coldStartWithoutProfile() = start(CompilationMode.None())

    @Test fun coldStartWithBaselineProfile() = start(CompilationMode.Partial())

    private fun start(mode: CompilationMode) {
        val untilPictures = mutableListOf<Long>()
        rule.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = mode,
            startupMode = StartupMode.COLD,
            iterations = 10,
        ) {
            pressHome()
            val begin = SystemClock.elapsedRealtime()
            startActivityAndWait()
            waitForPictures()
            untilPictures += SystemClock.elapsedRealtime() - begin
        }
        keep(if (mode is CompilationMode.None) "coldStartWithoutProfile" else "coldStartWithBaselineProfile", "untilPicturesMs", untilPictures)
    }

    /** Writes numbers taken here in the form of the library's own, for results.py. */
    private fun keep(test: String, metric: String, values: List<Long>) {
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(folder).mkdirs()
        File(folder, "$test-$metric-benchmarkData.json")
            .writeText("""{"benchmarks":[{"name":"$test","metrics":{"$metric":{"runs":$values}}}]}""")
    }
}
