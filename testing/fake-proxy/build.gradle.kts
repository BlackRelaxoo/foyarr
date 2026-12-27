// A fake Jellyfin server behind fake authenticating proxies, for tests only. Never in the app.
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("io.github.blackrelaxoo.foyarr.testing.fakeproxy.MainKt")
}

dependencies {
    api(libs.okhttp.mockwebserver)
    api(libs.okhttp.tls)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
