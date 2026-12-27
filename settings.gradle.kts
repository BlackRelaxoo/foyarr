pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "foyarr"

include(":app")
include(":core:network")
include(":core:auth")
include(":core:data")
include(":core:player")
include(":core:designsystem")
include(":testing:fake-proxy")
include(":benchmark")
