plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

dependencies {
    // The simulation core ships inside the mod jar (jar-in-jar). On 1.21.1 a library that is not a
    // mod must also be listed separately for the development runs to see it.
    implementation(project(":core"))
    jarJar(project(":core"))

    // Unit tests of the Minecraft-free packages (spacemod.sky); they load no Minecraft classes.
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation("org.joml:joml:1.10.5") // the version the game ships; effect screen bounds
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test { useJUnitPlatform() }

val modId = providers.gradleProperty("mod_id").get()

neoForge {
    version = libs.versions.neoforge.get()
    runs {
        // Two named clients, so both can join one local server with online-mode=false.
        create("client") {
            client()
            programArguments.addAll("--username", "PlayerA")
        }
        create("client2") {
            client()
            // Its own directory: two clients cannot share logs and options.
            gameDirectory = layout.projectDirectory.dir("run/client2")
            programArguments.addAll("--username", "PlayerB")
        }
        // REND-07: takes screenshots of the craft's effects in game and quits (EffectCapture).
        create("effectCapture") {
            client()
            gameDirectory = layout.projectDirectory.dir("run/capture")
            programArguments.addAll("--username", "Capture", "--width", "1280", "--height", "720")
            systemProperty("spacemod.capture", "true")
        }
        create("server") {
            server()
            programArgument("--nogui")
            // Lets an unattended run stop itself; Gradle forwards no typed input.
            if (providers.gradleProperty("smokeStop").isPresent) {
                systemProperty("spacemod.smoke.autostop", "true")
            }
        }
        create("gameTestServer") {
            type = "gameTestServer"
            // Its own directory, so no other run writes to the log checked below.
            gameDirectory = layout.projectDirectory.dir("run/gametest")
            systemProperty("neoforge.enabledGameTestNamespaces", modId)
        }
    }
    mods {
        create(modId) { sourceSet(sourceSets.main.get()) }
    }
}

dependencies {
    "additionalRuntimeClasspath"(project(":core"))
}

// Gradle does not forward typed input by default; without it `stop` never reaches the server.
tasks.withType<JavaExec>().matching { it.name == "runServer" }.configureEach {
    standardInput = System.`in`
}

// The GameTest server exits with code 0 when it has no tests to run (NeoForge 21.1.268), so the
// task also requires this run's log to report at least one completed test.
// The world is deleted too: saved chunks would hide a change to how a dimension generates them.
val gameTestDirectory = neoForge.runs.getByName("gameTestServer").gameDirectory
val gameTestLog = gameTestDirectory.file("logs/latest.log")
val gameTestWorld = gameTestDirectory.dir("world")
tasks.named { it == "runGameTestServer" }.configureEach {
    val log = gameTestLog
    val world = gameTestWorld
    doFirst { delete(log, world) }
    doLast {
        val file = log.get().asFile
        val completed = Regex("""\b[1-9]\d* GAME TESTS COMPLETE\b""")
        if (!file.isFile || !completed.containsMatchIn(file.readText())) {
            throw GradleException("No GameTest ran: $file does not report a completed test.")
        }
    }
}

// Each capture starts from a new world and no old screenshots, and skips first-run screens.
val captureDirectory = neoForge.runs.getByName("effectCapture").gameDirectory
tasks.named { it == "runEffectCapture" }.configureEach {
    val directory = captureDirectory
    doFirst {
        delete(directory.dir("saves"), directory.dir("screenshots"))
        val options = directory.file("options.txt").get().asFile
        if (!options.isFile) {
            options.parentFile.mkdirs()
            options.writeText("onboardAccessibility:false\ntutorialStep:none\npauseOnLostFocus:false\n")
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}

// REND-07: renders the craft's exhaust off screen with the mod's own shader and geometry, so its
// appearance can be checked without a game window. macOS only (a CGL context); never shipped.
val preview: SourceSet = sourceSets.create("preview") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

dependencies {
    for (module in listOf("lwjgl", "lwjgl-opengl")) {
        "previewImplementation"("org.lwjgl:$module:3.3.3")
        "previewRuntimeOnly"("org.lwjgl:$module:3.3.3:natives-macos-arm64")
    }
    "previewImplementation"("org.joml:joml:1.10.5")
    "previewImplementation"(project(":core"))
}

tasks.register<JavaExec>("effectPreview") {
    description = "Renders contact sheets of the craft's effects to mod/build/effect-preview."
    group = "verification"
    classpath = preview.runtimeClasspath
    mainClass = "spacemod.preview.EffectPreview"
    systemProperty("java.awt.headless", "true")
    systemProperty("org.lwjgl.system.SharedLibraryExtractPath", layout.buildDirectory.dir("lwjgl").get().asFile.absolutePath)
    val output = layout.buildDirectory.dir("effect-preview")
    args(output.get().asFile.absolutePath)
    providers.gradleProperty("sheet").orNull?.let { args(it) }
}
