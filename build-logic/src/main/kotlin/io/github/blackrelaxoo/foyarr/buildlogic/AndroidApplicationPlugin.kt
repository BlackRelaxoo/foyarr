package io.github.blackrelaxoo.foyarr.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * The app module: version from `version.properties`, debug suffix and commit hash, release signing
 * from environment variables (never a debug key), and lint for the whole app.
 */
class AndroidApplicationPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        val versionFile = rootProject.layout.projectDirectory.file("version.properties")
        val appVersion = AppVersion.fromProperties(
            providers.fileContents(versionFile).asText.orNull
                ?: throw GradleException("version.properties is missing in the project root."),
        )
        val commit = providers.exec {
            commandLine("git", "rev-parse", "--short=7", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }.getOrElse("unknown")

        val signing = ReleaseSigning.fromEnvironment(this)

        extensions.configure<ApplicationExtension> {
            namespace = NAMESPACE_ROOT
            compileSdk {
                version = release(libs.versionInt("compileSdk")) {
                    minorApiLevel = libs.versionInt("compileSdkMinor")
                }
            }

            defaultConfig {
                // Permanent. Never change after the first install.
                applicationId = NAMESPACE_ROOT
                minSdk = libs.versionInt("minSdk")
                targetSdk = libs.versionInt("targetSdk")
                versionCode = appVersion.versionCode
                versionName = appVersion.name
                buildConfigField("String", "GIT_COMMIT", "\"$commit\"")
                buildConfigField("boolean", "PRE_RELEASE", appVersion.isPreRelease.toString())
            }

            // The app speaks English and German. Drop library translations for other languages.
            androidResources {
                localeFilters += listOf("en", "de")
            }

            buildFeatures {
                buildConfig = true
                resValues = true
            }

            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
                // java.time on Android 7.1: the Jellyfin SDK models dates as java.time.LocalDateTime.
                isCoreLibraryDesugaringEnabled = true
            }

            signingConfigs {
                if (signing != null) {
                    create("release") {
                        storeFile = file(signing.storeFile)
                        storePassword = signing.storePassword
                        keyAlias = signing.keyAlias
                        keyPassword = signing.keyPassword
                    }
                }
            }

            buildTypes {
                getByName("debug") {
                    applicationIdSuffix = ".debug"
                    versionNameSuffix = "+$commit"
                    resValue("string", "app_name", "Foyarr Debug")
                }
                getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
                    resValue("string", "app_name", "Foyarr")
                    // Without all four signing variables the release APK stays unsigned. It is never
                    // signed with the debug key.
                    signingConfig = signingConfigs.findByName("release")
                }
            }

            lint {
                checkDependencies = true
                abortOnError = true
                warningsAsErrors = false
                checkReleaseBuilds = false
            }

            packaging {
                resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/previous-compilation-data.bin")
            }
        }

        // The licences screen: every bundled library and its licence, read from the POMs at build time.
        extensions.configure<com.android.build.api.variant.ApplicationAndroidComponentsExtension> {
            onVariants { variant ->
                val licences = Licences.register(target, variant.name, variant.runtimeConfiguration)
                variant.sources.assets?.addGeneratedSourceDirectory(licences, LicencesTask::outputDir)
            }
        }

        dependencies {
            add("testImplementation", libs.findLibrary("junit").get())
            add("coreLibraryDesugaring", libs.findLibrary("desugar-jdk-libs").get())
        }
    }
}

/** Release signing from `FOYARR_KEYSTORE_*` environment variables, set by the release workflow. */
internal data class ReleaseSigning(
    val storeFile: String,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
) {
    companion object {
        private val NAMES = listOf(
            "FOYARR_KEYSTORE_FILE",
            "FOYARR_KEYSTORE_PASSWORD",
            "FOYARR_KEY_ALIAS",
            "FOYARR_KEY_PASSWORD",
        )

        fun fromEnvironment(project: Project): ReleaseSigning? {
            val values = NAMES.map { project.providers.environmentVariable(it).orNull?.takeIf(String::isNotBlank) }
            if (values.all { it == null }) return null
            val missing = NAMES.filterIndexed { index, _ -> values[index] == null }
            if (missing.isNotEmpty()) {
                throw GradleException("Release signing is incomplete. Missing: ${missing.joinToString()}. See docs/SIGNING.md.")
            }
            return ReleaseSigning(values[0]!!, values[1]!!, values[2]!!, values[3]!!)
        }
    }
}
