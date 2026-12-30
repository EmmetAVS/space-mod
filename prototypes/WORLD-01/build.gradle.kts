plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

val repo = layout.projectDirectory.dir("../..")

// The product as it was when this prototype was begun (spec R1), whatever main holds now.
val productCommit = providers.gradleProperty("product_commit").get()

// Product files this prototype replaces with its own modified copies; README.md says why.
val replaced = listOf(
    "mod/src/main/java/spacemod/client/craft/CraftDrawing.java",
    "mod/src/main/java/spacemod/craft/CraftEntity.java",
    "mod/src/main/java/spacemod/craft/CraftPresence.java",
    "mod/src/main/java/spacemod/universe/CraftRecord.java",
    "mod/src/main/java/spacemod/universe/UniverseFile.java",
    "mod/src/main/resources/META-INF/neoforge.mods.toml",
    "mod/src/main/resources/assets/spacemod/shaders/core/celestial_earth.fsh",
    "mod/src/main/resources/data/spacemod/dimension_type/space.json",
)

val productArchive = tasks.register<Exec>("productArchive") {
    val tar = layout.buildDirectory.file("product.tar")
    inputs.property("commit", productCommit)
    outputs.file(tar)
    workingDir(repo)
    commandLine("git", "archive", "--format=tar", "-o", tar.get().asFile.absolutePath, productCommit,
            "core/src/main", "mod/src/main")
}
val productSources = tasks.register<Sync>("productSources") {
    inputs.property("replaced", replaced)
    from(tarTree(productArchive.map { it.outputs.files.singleFile })) { exclude(replaced) }
    into(layout.buildDirectory.dir("product"))
}
fun product(path: String) = productSources.map { it.destinationDir.resolve(path) }

sourceSets.main {
    java.srcDir(product("core/src/main/java"))
    java.srcDir(product("mod/src/main/java"))
    resources.srcDir(product("mod/src/main/resources"))
}

// It looks for an access transformer among the resources, which are the product's.
tasks.named { it == "createMinecraftArtifacts" }.configureEach { dependsOn(productSources) }

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    testLogging { showStandardStreams = true }
}

val modId = providers.gradleProperty("mod_id").get()

// -PautoJoin: the clients join the session's delay proxy by themselves.
val autoJoin = providers.gradleProperty("autoJoin").isPresent
// -PsessionDir=<absolute directory>: a session's server and clients record there.
val sessionDir = providers.gradleProperty("sessionDir").orNull

neoForge {
    version = libs.versions.neoforge.get()
    // Unchanged from the product: another one would make the build tool rebuild Minecraft.
    accessTransformers.from(repo.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        for ((run, letter) in listOf("client" to "A", "client2" to "B")) {
            create(run) {
                client()
                gameDirectory = layout.projectDirectory.dir("run/client$letter")
                programArguments.addAll("--username", "Player$letter", "--width", "1280", "--height", "720")
                if (autoJoin) {
                    programArguments.addAll("--quickPlayMultiplayer", "127.0.0.1:25566")
                }
                if (sessionDir != null) {
                    systemProperty("world01.output", "$sessionDir/client$letter")
                }
            }
        }
        create("server") {
            server()
            gameDirectory = if (sessionDir == null) layout.projectDirectory.dir("run/server")
                    else layout.projectDirectory.dir("$sessionDir/server")
            programArgument("--nogui")
            if (sessionDir != null) {
                systemProperty("world01.output", sessionDir)
                systemProperty("world01.session", "true")
                systemProperty("world01.step", providers.gradleProperty("sessionStep").getOrElse("1"))
            }
            if (providers.gradleProperty("smokeStop").isPresent) {
                systemProperty("spacemod.smoke.autostop", "true")
            }
        }
        // Applies the client's mixins without a window: world01.check.Audit.
        create("audit") {
            data()
            gameDirectory = layout.projectDirectory.dir("run/audit")
            programArguments.addAll("--mod", modId, "--all", "--output",
                    layout.buildDirectory.dir("audit").get().asFile.absolutePath)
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

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}

// What the tools need to start servers themselves, many at a time, without Gradle.
tasks.register("writeServerLaunch") {
    dependsOn("classes", "prepareServerRun", "prepareGameTestServerRun")
    val runs = mapOf("server" to tasks.named<JavaExec>("runServer"),
            "gametest" to tasks.named<JavaExec>("runGameTestServer"))
    val outDirectory = layout.buildDirectory.dir("launch")
    doLast {
        for ((name, run) in runs) {
            val task = run.get()
            // The run's argument files are rewritten by every other Gradle run, a session's among them.
            val directory = outDirectory.get().asFile.resolve(name).apply { deleteRecursively(); mkdirs() }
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
            outDirectory.get().asFile.resolve("$name.json").writeText(groovy.json.JsonOutput.toJson(launch))
        }
    }
}
