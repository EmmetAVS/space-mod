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
    runs {
        create("client") {
            client()
            gameDirectory = layout.projectDirectory.dir("run/client")
            programArguments.addAll("--username", "Requester")
            // The session's script starts the game into its server.
            if (project.hasProperty("autoJoin")) {
                programArguments.addAll("--quickPlayMultiplayer", "127.0.0.1:25565")
                systemProperty("assy01.rejoin", "127.0.0.1:25565")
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

// The GameTest server exits with code 0 when it has no tests, so require a completed test in the log.
// The world is deleted too, so that every run starts from the same ground.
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
// What a restart run needs to start a server itself, many times, without Gradle.
for (kind in listOf("Server", "GameTestServer")) tasks.register("write${kind}Launch") {
    dependsOn("classes", "prepare${kind}Run")
    val run = tasks.named<JavaExec>("run$kind")
    val out = layout.buildDirectory.file(if (kind == "Server") "server-launch.json" else "gametest-launch.json")
    val copies = layout.buildDirectory.dir("launch-args-$kind")
    doLast {
        val task = run.get()
        // The run's argument files are rewritten by every other Gradle run, a session's among them.
        val directory = copies.get().asFile.apply { deleteRecursively(); mkdirs() }
        fun own(argument: String): String {
            if (!argument.startsWith("@")) {
                return argument
            }
            val source = file(argument.substring(1))
            return "@" + source.copyTo(directory.resolve(source.name)).absolutePath
        }
        val launch = mapOf(
            "java" to task.javaLauncher.get().executablePath.asFile.absolutePath,
            "jvm" to task.allJvmArgs.map(::own),
            // The run task keeps its classpath apart until it runs.
            "classpath" to (task.classpath
                    + task.withGroovyBuilder { "getClasspathProvider"() } as FileCollection).asPath,
            "main" to task.mainClass.orNull,
            "args" to (task.args.orEmpty() + task.argumentProviders.flatMap { it.asArguments() }).map(::own))
        out.get().asFile.writeText(groovy.json.JsonOutput.toJson(launch))
    }
}
