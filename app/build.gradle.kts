plugins {
    id("foyarr.android.application")
    id("foyarr.android.compose")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:network"))
    implementation(project(":core:auth"))
    implementation(project(":core:data"))
    implementation(project(":core:player"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.zxing.core)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.media3.ui.compose)
    // Music in the background, and the TV's own controls for it.
    implementation(libs.media3.session)
    // Installs the baseline profile (src/main/baseline-prof.txt) on devices without Play.
    implementation(libs.androidx.profileinstaller)

    // TV screens on the JVM: D-pad focus tests and screenshots (Robolectric, Roborazzi).
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(project(":testing:fake-proxy"))
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.compose.ui.test.manifest)
    // Watches for screens and view models that stay in memory. Debug builds only, never in a release.
    debugImplementation(libs.leakcanary)

    // The WebView sign-in on an Android TV emulator (manual workflow "Android TV emulator").
    androidTestImplementation(project(":testing:fake-proxy"))
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

// TestPhone, the phone written in Kotlin, from the tests of core:auth.
android.sourceSets.getByName("test").kotlin.directories.add("../core/auth/src/testShared/kotlin")
// QueuePlayer, a player without sound, from the tests of core:player.
android.sourceSets.getByName("test").kotlin.directories.add("../core/player/src/testShared/kotlin")

android {
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    testOptions.unitTests.isIncludeAndroidResources = true

    buildTypes {
        // The TV's own search reaches SystemSearchProvider under the app id plus ".search".
        getByName("debug") { resValue("string", "search_authority", "io.github.blackrelaxoo.foyarr.debug.search") }
        getByName("release") { resValue("string", "search_authority", "io.github.blackrelaxoo.foyarr.search") }
        // Like release (minified, with the baseline profile), but signed with the debug key and
        // profileable, for the macrobenchmarks in :benchmark. Installs next to the real app.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            isDebuggable = false
            isProfileable = true
            // -PrecordProfile: names as in the source, which is what a baseline profile needs.
            if (providers.gradleProperty("recordProfile").isPresent) {
                isMinifyEnabled = false
                isShrinkResources = false
            }
            resValue("string", "app_name", "Foyarr Benchmark")
            resValue("string", "search_authority", "io.github.blackrelaxoo.foyarr.benchmark.search")
        }
    }
}

// Screenshots of every TV screen go to build/outputs/roborazzi; compare them with docs/design.
tasks.withType<Test>().configureEach {
    systemProperty("roborazzi.test.record", "true")
    systemProperty("roborazzi.output.dir", layout.buildDirectory.dir("outputs/roborazzi").get().asFile.absolutePath)
    maxHeapSize = "2g"
}
