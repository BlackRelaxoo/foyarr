plugins {
    id("foyarr.android.library")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:auth"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    api(libs.jellyfin.api.okhttp)
    api(libs.jellyfin.api)
    api(libs.jellyfin.model)
    // The SDK logs every request URL (with the server host) through kotlin-logging/SLF4J. Foyarr's
    // logs must never contain the host, so SLF4J output is discarded. Errors reach AppLog instead.
    runtimeOnly(libs.slf4j.nop)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":testing:fake-proxy"))
}
