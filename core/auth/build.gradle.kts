plugins {
    id("foyarr.android.library")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:network"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.bouncycastle)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(project(":testing:fake-proxy"))
    testImplementation(libs.jsoup)
}

// TestPhone, the phone written in Kotlin, is shared with the app's tests.
android.sourceSets.getByName("test").kotlin.directories.add("src/testShared/kotlin")

// Real-browser tests of the phone page (PhonePageBrowserTest): off unless -Pfoyarr.browsers is set.
val phonePageBrowsers = providers.gradleProperty("foyarr.browsers").orElse("")
tasks.withType<Test>().configureEach {
    systemProperty("foyarr.browsers", phonePageBrowsers.get())
    inputs.property("foyarr.browsers", phonePageBrowsers)
    inputs.dir("src/main/assets/phone").withPropertyName("phonePage")
    inputs.dir("src/test/browser").withPropertyName("browserDriver")
}
