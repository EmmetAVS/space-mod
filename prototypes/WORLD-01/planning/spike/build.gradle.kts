plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

val repo = layout.projectDirectory.dir("../../../..")

sourceSets.main {
    java.srcDir(repo.dir("core/src/main/java"))
    java.srcDir(repo.dir("mod/src/main/java"))
    resources.srcDir(repo.dir("mod/src/main/resources"))
}

val modId = providers.gradleProperty("mod_id").get()

neoForge {
    version = libs.versions.neoforge.get()
    accessTransformers.from(repo.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        create("server") {
            server()
            gameDirectory = layout.projectDirectory.dir("run/server")
            programArgument("--nogui")
            systemProperty("world01.spike", providers.gradleProperty("spike").getOrElse("handover"))
        }
    }
    mods {
        create(modId) { sourceSet(sourceSets.main.get()) }
    }
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}

// A new world every time: the spike measures terrain that has never been generated.
val directory = neoForge.runs.getByName("server").gameDirectory
val viewDistance = providers.gradleProperty("view").getOrElse("10")
tasks.named { it == "runServer" }.configureEach {
    val run = directory
    val view = viewDistance
    doFirst {
        val at = run.get().asFile
        delete(at.resolve("world"))
        at.mkdirs()
        at.resolve("eula.txt").writeText("eula=true\n")
        at.resolve("server.properties").writeText("""
            online-mode=false
            server-ip=127.0.0.1
            server-port=25577
            level-seed=1
            view-distance=$view
            simulation-distance=$view
            allow-flight=true
            gamemode=creative
            spawn-protection=0
            max-tick-time=-1
        """.trimIndent() + "\n")
    }
}
