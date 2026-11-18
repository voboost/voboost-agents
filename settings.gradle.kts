pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.7.3"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "voboost-agents"

include(":stubs:launcher")
include(":stubs:launcher-nxp")
include(":stubs:settings")
include(":stubs:systemservice")
include(":stubs:vehiclesettings")
include(":stubs:settings-oem")
include(":stubs:ime-oem")
include(":stubs:extra-oem")
