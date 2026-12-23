plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

val repo = layout.projectDirectory.dir("../..")

// Product sources this prototype replaces with its own modified copies; README.md says why.
val replaced = listOf("spacemod/craft/CraftEntity.java")

// A copy, not a source-set exclude: the replacement has the same path and would be excluded too.
val productSources = tasks.register<Sync>("productSources") {
    from(repo.dir("mod/src/main/java")) { exclude(replaced) }
    into(layout.buildDirectory.dir("product-src/java"))
}

sourceSets.main {
    java.srcDir(repo.dir("core/src/main/java"))
    java.srcDir(productSources)
    resources.srcDir(repo.dir("mod/src/main/resources"))
}

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test { useJUnitPlatform() }

val modId = providers.gradleProperty("mod_id").get()

// -PautoJoin: the clients join the session's delay proxy by themselves.
val autoJoin = providers.gradleProperty("autoJoin").isPresent
// -PsessionDir=<absolute directory>: a session's server runs and records there.
val sessionDir = providers.gradleProperty("sessionDir").orNull

neoForge {
    version = libs.versions.neoforge.get()
    accessTransformers.from(repo.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        for ((run, letter) in listOf("client" to "A", "client2" to "B")) {
            create(run) {
                client()
                gameDirectory = layout.projectDirectory.dir("run/client$letter")
                programArguments.addAll("--username", "Player$letter")
                if (autoJoin) {
                    programArguments.addAll("--quickPlayMultiplayer", "127.0.0.1:25566")
                    systemProperty("region02.rejoin", "127.0.0.1:25566")
                }
                if (sessionDir != null) {
                    systemProperty("region02.output", sessionDir)
                }
            }
        }
        create("server") {
            server()
            gameDirectory = if (sessionDir == null) layout.projectDirectory.dir("run/server")
                    else layout.projectDirectory.dir("$sessionDir/server")
            programArgument("--nogui")
            if (sessionDir != null) {
                systemProperty("region02.output", sessionDir)
                systemProperty("region02.session", "true")
                systemProperty("region02.step", providers.gradleProperty("sessionStep").getOrElse("1"))
                if (providers.gradleProperty("baseline").isPresent) {
                    systemProperty("region02.baseline", "true")
                }
                if (providers.gradleProperty("fakePlayers").isPresent) {
                    systemProperty("region02.fake", "true")
                }
            }
            if (providers.gradleProperty("smokeStop").isPresent) {
                systemProperty("spacemod.smoke.autostop", "true")
            }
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

// Gradle does not forward typed input by default; without it `stop` never reaches the server.
tasks.withType<JavaExec>().matching { it.name == "runServer" }.configureEach {
    standardInput = System.`in`
}

// The GameTest server exits with code 0 when it has no tests, so require a completed test in the log.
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

// -Ptall replaces the space dimension type by the 4064-block one, for measurements only.
val tall = providers.gradleProperty("tall").isPresent

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    inputs.property("tall", tall)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
    if (tall) {
        val product = repo.file("mod/src/main/resources/data/spacemod/dimension_type/space.json").asFile.canonicalFile
        exclude { it.file.canonicalFile == product }
        from("tall")
    }
}

tasks.register<JavaExec>("scenarioTable") {
    description = "Each scenario's starting values and the merges and splits they should give."
    group = "verification"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "region02.math.ScenarioTable"
    args(layout.projectDirectory.dir("results").asFile.absolutePath)
}

// What tools/restarts.py needs to start a server itself, many times, without Gradle.
tasks.register("writeServerLaunch") {
    dependsOn("classes", "prepareServerRun")
    val run = tasks.named<JavaExec>("runServer")
    val out = layout.buildDirectory.file("server-launch.json")
    val copies = layout.buildDirectory.dir("server-launch-args")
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
