import groovy.json.JsonOutput
import groovy.json.JsonSlurper

plugins {
    `java-library`
    id("net.neoforged.moddev")
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

/** What the launcher worked out from project.json and its options: absolute paths and plain values. */
@Suppress("UNCHECKED_CAST")
val plan = JsonSlurper().parse(File(providers.gradleProperty("session.plan").get())) as Map<String, Any?>
@Suppress("UNCHECKED_CAST")
fun list(name: String) = (plan[name] as List<String>?).orEmpty()
val modId = plan["mod"] as String

layout.buildDirectory = File(plan["build"] as String)

fun SourceSetContainer.product(set: String, sources: List<String>, resources: List<String>) = create(set) {
    java.setSrcDirs(sources)
    this.resources.setSrcDirs(resources)
}

// Sessions are compiled against this worktree's product and run with the one asked for, so that what an older one
// lacks is missed only by the code that uses it, when it does.
val current = sourceSets.product("current", list("sources"), list("resources"))
val run = if (plan["productSources"] == null) current
        else sourceSets.product("product", list("productSources"), list("productResources"))

// The tool itself is compiled without the product, and so cannot come to depend on it.
val tool = sourceSets.main.get()
val side = sourceSets.create(plan["side"] as String) {
    java.setSrcDirs(list("sideSources"))
    resources.setSrcDirs(listOf("src/side/resources"))
    compileClasspath += tool.output + current.output
}

dependencies {
    runtimeOnly(run.output)
    runtimeOnly(side.output)
}

neoForge {
    version = plan["neoforge"] as String
    setOf(current, run, side).forEach { addModdingDependenciesTo(it) }
    accessTransformers.from(list("accessTransformers"))
    runs {
        create("server") {
            server()
            programArgument("--nogui")
        }
        create("client") { client() }
        // Loads the mods with their client classes and opens no window: `session check --client`.
        create("clientData") {
            data()
            programArguments.addAll("--mod", "session", "--all", "--output", "generated")
        }
    }
    mods {
        create(modId) { sourceSet(run) }
        create("session") { sourceSet(tool) }
        create("session_project") { sourceSet(side) }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:-options")
}

@Suppress("UNCHECKED_CAST")
val values = plan["values"] as Map<String, String>
for (set in setOf(current, run)) {
    tasks.named<ProcessResources>(set.processResourcesTaskName) {
        inputs.properties(values)
        if (values.isNotEmpty()) {
            filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
        }
    }
}
tasks.named<ProcessResources>(side.processResourcesTaskName) {
    inputs.property("product", modId)
    filesMatching("META-INF/neoforge.mods.toml") { expand("product" to modId) }
}

// What the launcher needs to start the game itself, without Gradle.
tasks.register("writeLaunch") {
    dependsOn(tool.classesTaskName, side.classesTaskName, run.classesTaskName,
            "prepareServerRun", "prepareClientRun", "prepareClientDataRun")
    val runs = listOf("server", "client", "clientData")
            .associateWith { tasks.named<JavaExec>("run" + it.replaceFirstChar(Char::uppercase)) }
    val out = File(plan["launch"] as String)
    doLast {
        for ((kind, provider) in runs) {
            val task = provider.get()
            val directory = out.resolve(kind).apply { deleteRecursively(); mkdirs() }
            // Gradle rewrites these files at its next run.
            fun own(argument: String): String {
                if (!argument.startsWith("@")) {
                    return argument
                }
                val source = file(argument.substring(1))
                return "@" + source.copyTo(directory.resolve(source.name)).absolutePath
            }
            out.resolve("$kind.json").writeText(JsonOutput.toJson(mapOf(
                "java" to task.javaLauncher.get().executablePath.asFile.absolutePath,
                "jvm" to task.allJvmArgs.map(::own),
                "classpath" to (task.classpath
                        + task.withGroovyBuilder { "getClasspathProvider"() } as FileCollection).asPath,
                "main" to task.mainClass.orNull,
                "args" to (task.args.orEmpty() + task.argumentProviders.flatMap { it.asArguments() }).map(::own))))
        }
    }
}
