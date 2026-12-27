plugins {
    `kotlin-dsl`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly(libs.android.gradle.plugin)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.compiler.gradle.plugin)
    testImplementation(libs.junit)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "foyarr.android.application"
            implementationClass = "io.github.blackrelaxoo.foyarr.buildlogic.AndroidApplicationPlugin"
        }
        register("androidLibrary") {
            id = "foyarr.android.library"
            implementationClass = "io.github.blackrelaxoo.foyarr.buildlogic.AndroidLibraryPlugin"
        }
        register("androidCompose") {
            id = "foyarr.android.compose"
            implementationClass = "io.github.blackrelaxoo.foyarr.buildlogic.AndroidComposePlugin"
        }
    }
}
