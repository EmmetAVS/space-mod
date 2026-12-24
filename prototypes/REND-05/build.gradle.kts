plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

val repo = layout.projectDirectory.dir("../..")

// Product and REGION-02 sources this prototype replaces or leaves out; README.md says why.
val replacedProduct = listOf("spacemod/craft/CraftEntity.java", "spacemod/client/craft/CraftDrawing.java")
val replacedRegion = listOf(
    "spacemod/craft/CraftEntity.java",
    "region02/client/ClientSetup.java",
    "region02/client/SessionHud.java",
    "region02/Transfer.java",
)

// Copies, not source-set excludes: a replacement has the same path and would be excluded too.
val productSources = tasks.register<Sync>("productSources") {
    from(repo.dir("mod/src/main/java")) { exclude(replacedProduct) }
    into(layout.buildDirectory.dir("product-src/java"))
}
val regionSources = tasks.register<Sync>("regionSources") {
    from(repo.dir("prototypes/REGION-02/src/main/java")) { exclude(replacedRegion) }
    into(layout.buildDirectory.dir("region-src/java"))
}

sourceSets.main {
    java.srcDir(repo.dir("core/src/main/java"))
    java.srcDir(productSources)
    java.srcDir(regionSources)
    resources.srcDir(repo.dir("mod/src/main/resources"))
    resources.srcDir(repo.dir("prototypes/REGION-02/src/main/resources"))
}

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

// -PautoJoin: the client joins the session's delay proxy by itself.
val autoJoin = providers.gradleProperty("autoJoin").isPresent
// -PsessionDir=<absolute directory>: a session's server and client record there.
val sessionDir = providers.gradleProperty("sessionDir").orNull

neoForge {
    version = libs.versions.neoforge.get()
    accessTransformers.from(repo.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        create("client") {
            client()
            gameDirectory = layout.projectDirectory.dir("run/client")
            programArguments.addAll("--username", "Viewer")
            if (autoJoin) {
                programArguments.addAll("--quickPlayMultiplayer", "127.0.0.1:25566")
            }
            if (sessionDir != null) {
                systemProperty("rend05.output", sessionDir)
            }
        }
        create("server") {
            server()
            gameDirectory = if (sessionDir == null) layout.projectDirectory.dir("run/server")
                    else layout.projectDirectory.dir("$sessionDir/server")
            programArgument("--nogui")
            if (sessionDir != null) {
                systemProperty("rend05.output", sessionDir)
                systemProperty("rend05.session", "true")
                systemProperty("rend05.step", providers.gradleProperty("sessionStep").getOrElse("1"))
                if (providers.gradleProperty("fakePlayers").isPresent) {
                    systemProperty("rend05.fake", "true")
                }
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

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
    // Both prototypes' language files have their own namespaces; nothing should collide.
}
