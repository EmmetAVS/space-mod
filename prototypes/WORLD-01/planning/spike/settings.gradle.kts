// The planner's spike of roadmap node WORLD-01. Its own build; the root build does not include it.
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../../../../gradle/libs.versions.toml")) }
    }
}

rootProject.name = "world01-spike"
