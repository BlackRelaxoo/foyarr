plugins {
    id("com.android.test")
}

// Macrobenchmarks (cold start, scrolling the home screen, opening the rail) and the baseline profile
// generator. They bring their own fake Jellyfin and sign "Foyarr Benchmark" in themselves; the
// signed-in app stays apart from the real one. On a TV:
//   ./gradlew :benchmark:connectedBenchmarkAndroidTest
// Two versions on an emulator, one after the other: the "Benchmark" workflow (benchmark/compare.sh).
android {
    // Not "....benchmark": that is the package of the app it measures, and it would replace it.
    namespace = "io.github.blackrelaxoo.foyarr.macrobenchmark"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/previous-compilation-data.bin", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

// Only the benchmark variant makes sense; debug and release would test a debuggable or unsigned app.
androidComponents {
    beforeVariants { it.enable = it.buildType == "benchmark" }
}

dependencies {
    implementation(project(":testing:fake-proxy"))
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
}
