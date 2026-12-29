plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

val repo = layout.projectDirectory.dir("../..")

sourceSets.main {
    java.srcDir(repo.dir("core/src/main/java"))
    java.srcDir(repo.dir("mod/src/main/java"))
    // The prototype has its own neoforge.mods.toml, which adds a mixin configuration.
    resources.srcDir(repo.dir("mod/src/main/resources"))
}

val modId = providers.gradleProperty("mod_id").get()

neoForge {
    version = libs.versions.neoforge.get()
    accessTransformers.from(repo.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        create("server") {
            server()
            programArgument("--nogui")
        }
    }
    mods {
        create(modId) { sourceSet(sourceSets.main.get()) }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.processResources {
    val values = listOf("mod_id", "mod_name", "mod_version")
        .associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    val product = repo.file("mod/src/main/resources/META-INF/neoforge.mods.toml").asFile.canonicalFile
    exclude { it.file.canonicalFile == product }
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}

// What tools/probe.py needs to start a server itself, many times, without Gradle.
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
