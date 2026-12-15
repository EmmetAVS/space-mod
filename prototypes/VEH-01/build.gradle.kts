plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

val modId = providers.gradleProperty("mod_id").get()

neoForge {
    version = libs.versions.neoforge.get()
    accessTransformers.from("src/main/resources/META-INF/accesstransformer.cfg")
    runs {
        // Two clients with their own game directories, so both can run on one machine.
        for (letter in listOf("A", "B")) {
            create("client$letter") {
                client()
                gameDirectory = layout.projectDirectory.dir("run/client$letter")
                programArguments.addAll("--username", "Player$letter")
            }
        }
        create("server") {
            server()
            gameDirectory = layout.projectDirectory.dir("run/server")
            programArgument("--nogui")
        }
        create("gameTestServer") {
            type = "gameTestServer"
            gameDirectory = layout.projectDirectory.dir("run/gametest")
            systemProperty("neoforge.enabledGameTestNamespaces", modId)
        }
    }
    mods {
        create(modId) { sourceSet(sourceSets.main.get()) }
    }
}

tasks.withType<JavaExec>().matching { it.name == "runServer" }.configureEach {
    standardInput = System.`in`
}

// The GameTest server exits with code 0 when it has no tests, so require a completed test in the log.
val gameTestLog = neoForge.runs.getByName("gameTestServer").gameDirectory.file("logs/latest.log")
tasks.named { it == "runGameTestServer" }.configureEach {
    val log = gameTestLog
    doFirst { delete(log) }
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
    options.compilerArgs.add("-Xlint:deprecation")
}

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}
