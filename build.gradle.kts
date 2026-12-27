plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

// `./gradlew unitTests` runs every unit test, including the build logic (version code rules).
tasks.register("unitTests") {
    group = "verification"
    description = "Runs all unit tests of the app, the core modules and the build logic."
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
    dependsOn(subprojects.filter { it.childProjects.isEmpty() && it.path != ":benchmark" }.map { if (it.path.startsWith(":testing:")) "${it.path}:test" else "${it.path}:testDebugUnitTest" })
}

tasks.register("printVersion") {
    group = "help"
    description = "Prints the version from version.properties."
    val file = layout.projectDirectory.file("version.properties")
    val text = providers.fileContents(file).asText
    doLast {
        val version = java.util.Properties().apply { load(text.get().reader()) }.getProperty("version")
        println(version)
    }
}
