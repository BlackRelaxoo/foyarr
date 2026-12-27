package io.github.blackrelaxoo.foyarr.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/** Shared setup for every `core:*` Android library module. */
class AndroidLibraryPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")

        extensions.configure<LibraryExtension> {
            // core:network -> io.github.blackrelaxoo.foyarr.core.network
            namespace = NAMESPACE_ROOT + path.replace(':', '.')
            compileSdk {
                version = release(libs.versionInt("compileSdk")) {
                    minorApiLevel = libs.versionInt("compileSdkMinor")
                }
            }
            defaultConfig {
                minSdk = libs.versionInt("minSdk")
                consumerProguardFiles("consumer-rules.pro")
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
                // java.time on Android 7.1: the Jellyfin SDK models dates as java.time.LocalDateTime.
                isCoreLibraryDesugaringEnabled = true
            }
            testOptions {
                unitTests.isReturnDefaultValues = true
            }
        }

        dependencies {
            add("testImplementation", libs.findLibrary("junit").get())
            add("coreLibraryDesugaring", libs.findLibrary("desugar-jdk-libs").get())
        }
    }
}
