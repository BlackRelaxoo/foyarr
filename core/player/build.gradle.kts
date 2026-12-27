plugins {
    id("foyarr.android.library")
}

dependencies {
    api(project(":core:data"))
    api(libs.media3.exoplayer)
    // Found by DefaultMediaSourceFactory at runtime for transcoded (HLS) streams.
    implementation(libs.media3.exoplayer.hls)
    // The single OkHttpClient carries video too (cookies, headers, proxy detection).
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    // The playback capabilities report writes the device profile as JSON.
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":testing:fake-proxy"))
    // The cache for the next episode needs Android's database and Uri.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}

// QueuePlayer, a player without sound; the app's tests use it too.
android.sourceSets.getByName("test").kotlin.directories.add("src/testShared/kotlin")
