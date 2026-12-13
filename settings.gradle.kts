plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "space-mod"

include("core")

// The independent acceptance suite is maintained separately (see CLAUDE.md).
// Include it only when it provides its own build script; never edit it here.
if (file("acceptance/build.gradle.kts").exists()) {
    include("acceptance")
}
