plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

dependencies {
    // Unit tests of the Minecraft-free packages (spacemod.sky); they load no Minecraft classes.
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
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

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}
