pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "Nuvio"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroup("org.chromium.net")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":composeApp")
include(":androidApp")
include(":opening-sound")
include(":vpn-core")
include(":vpn-android")
include(":desktopSentry")
if (!System.getProperty("os.name").contains("win", ignoreCase = true)) {
    include(":composeMediaPlayer")
    project(":composeMediaPlayer").projectDir = file("vendor/compose-media-player/mediaplayer")
}
include(":baselineprofile")

// Keep the optional media engine out of Play Store and iOS builds.
val mediaDistribution = providers.gradleProperty("nuvio.android.distribution").orNull
    ?: file("local.properties").takeIf { it.isFile }?.let { props ->
        java.util.Properties().apply { props.inputStream().use { load(it) } }
            .getProperty("NUVIO_ANDROID_DISTRIBUTION")
    }
if (mediaDistribution?.trim()?.equals("full", ignoreCase = true)
        ?: gradle.startParameter.taskNames.any { it.contains("full", ignoreCase = true) }) {
    include(":mobile-media")
    apply(from = "mobile-media/engine.settings.gradle.kts")
}
