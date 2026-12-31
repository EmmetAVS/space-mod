// The build of the in-game session tool. The launcher (tools/session/session) runs it and passes the versions that
// project.json names, so that it needs nothing of the repository it stands in but the Gradle wrapper.
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
    plugins {
        id("net.neoforged.moddev") version providers.gradleProperty("session.moddev").get()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "session-tool"
