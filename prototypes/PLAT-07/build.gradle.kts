plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

// The probe is compiled against this worktree's product and run with the one in -Pproduct=<directory>, so that a
// class or method that the older one lacks is missed only by what uses it, when it does.
val here = layout.projectDirectory.dir("../..")
val other = providers.gradleProperty("product").orNull
val name = providers.gradleProperty("productName").getOrElse("worktree")
layout.buildDirectory = layout.projectDirectory.dir("build/$name")

fun SourceSetContainer.product(set: String, from: Directory) = create(set) {
    java.srcDir(from.dir("core/src/main/java"))
    java.srcDir(from.dir("mod/src/main/java"))
    resources.srcDir(from.dir("mod/src/main/resources"))
}
val current = sourceSets.product("current", here)
val run = if (other == null) current else sourceSets.product("run", layout.projectDirectory.dir(other))

// Compiled without the product, as the tool must be.
val tool = sourceSets.create("tool")

dependencies {
    implementation(tool.output)
    compileOnly(current.output)
    runtimeOnly(run.output)
}

neoForge {
    version = libs.versions.neoforge.get()
    setOf(current, run, tool).forEach { addModdingDependenciesTo(it) }
    accessTransformers.from(here.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        create("server") {
            server()
            programArgument("--nogui")
        }
        create("client") { client() }
    }
    mods {
        create("spacemod") { sourceSet(run) }
        create("plat07tool") { sourceSet(tool) }
        create("plat07") { sourceSet(sourceSets.main.get()) }
    }
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

for (set in setOf(current, run)) {
    tasks.named<ProcessResources>(set.processResourcesTaskName) {
        val values = listOf("mod_id", "mod_name", "mod_version").associateWith { providers.gradleProperty(it).get() }
        inputs.properties(values)
        filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
    }
}

// What the launcher needs to start the game itself, without Gradle.
tasks.register("writeLaunch") {
    dependsOn("classes", tool.classesTaskName, run.classesTaskName, "prepareServerRun", "prepareClientRun")
    val runs = mapOf("server" to tasks.named<JavaExec>("runServer"), "client" to tasks.named<JavaExec>("runClient"))
    val out = layout.buildDirectory.dir("launch")
    doLast {
        for ((kind, provider) in runs) {
            val task = provider.get()
            val directory = out.get().asFile.resolve(kind).apply { deleteRecursively(); mkdirs() }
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
                "classpath" to (task.classpath
                        + task.withGroovyBuilder { "getClasspathProvider"() } as FileCollection).asPath,
                "main" to task.mainClass.orNull,
                "args" to (task.args.orEmpty() + task.argumentProviders.flatMap { it.asArguments() }).map(::own))
            out.get().asFile.resolve("$kind.json").writeText(groovy.json.JsonOutput.toJson(launch))
        }
    }
}
