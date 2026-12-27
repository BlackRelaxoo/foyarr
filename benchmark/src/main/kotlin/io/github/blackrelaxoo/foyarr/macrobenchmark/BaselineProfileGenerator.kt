package io.github.blackrelaxoo.foyarr.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records which code runs at start and on the home screen. On a device (rooted, or Android 13+):
 *   ./gradlew :benchmark:connectedBenchmarkAndroidTest -P android.testInstrumentationRunnerArguments.class=io.github.blackrelaxoo.foyarr.macrobenchmark.BaselineProfileGenerator
 * then copy the lines with "blackrelaxoo" of the `*-prof.txt` from the test output over app/src/main/baseline-prof.txt.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Before fun signedIn() = signIn()

    @Test
    fun generate() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        openHome()
        browseHome()
        useRail()
    }
}
