// Keeps the applying project free of game code (PLAT-02 R3). Applied by core/build.gradle.kts.
//
// Checks, in this order: declared dependencies, resolved components and jar contents, Java sources.
// Declared problems are thrown before anything is resolved, so that an unresolvable game
// dependency still gets this message rather than a resolution error.

val gameGroups = listOf("net.minecraft", "net.neoforged", "com.mojang")
val forbiddenProject = ":mod"

fun isGameGroup(group: String?) = group != null && gameGroups.any { group == it || group.startsWith("$it.") }

// Comments, and the literals that may contain comment markers. Literals are kept: naming a game
// class in a string (for example for reflection) is a reference.
val commentOrLiteral = Regex(
    "\"\"\"(?:[^\"\\\\]++|\\\\[\\s\\S]|\"(?!\"\"))*+\"\"\"" +
        "|\"(?:[^\"\\\\\\n]++|\\\\.)*+\"" +
        "|'(?:[^'\\\\\\n]++|\\\\.)*+'" +
        "|//[^\\n]*+" +
        "|/\\*[\\s\\S]*?\\*/"
)
val gameReference = Regex("\\b(?:net\\s*\\.\\s*(?:minecraft|neoforged)|com\\s*\\.\\s*mojang)\\b")

fun withoutComments(source: String) = commentOrLiteral.replace(source) { match ->
    if (match.value.startsWith("/")) match.value.replace(Regex("[^\\n]"), " ") else match.value
}

val sourceSetContainer = the<SourceSetContainer>()
val allConfigurations = configurations
val rootDirectory = rootDir

val checkCoreBoundary = tasks.register("checkCoreBoundary") {
    group = "verification"
    description = "Fails if this project uses Minecraft, NeoForge or Mojang code, or the mod project."

    doLast {
        fun fail(problems: Collection<String>) {
            if (problems.isNotEmpty()) {
                throw GradleException(
                    "Core boundary violated (core must not use game code):\n" +
                        problems.joinToString("\n") { "  - $it" }
                )
            }
        }

        val declared = sortedSetOf<String>()
        allConfigurations.toList().forEach { configuration ->
            configuration.dependencies.forEach { dependency ->
                if (dependency is ProjectDependency) {
                    if (dependency.path == forbiddenProject) {
                        declared += "${configuration.name} declares project dependency ${dependency.path}"
                    }
                } else if (isGameGroup(dependency.group)) {
                    declared += "${configuration.name} declares game dependency " +
                        "${dependency.group}:${dependency.name}:${dependency.version ?: "?"}"
                }
            }
        }
        fail(declared)

        val resolved = sortedSetOf<String>()
        val classpaths = sourceSetContainer.flatMap {
            listOf(it.compileClasspathConfigurationName, it.runtimeClasspathConfigurationName,
                it.annotationProcessorConfigurationName)
        }
        classpaths.forEach { name ->
            val incoming = allConfigurations.getByName(name).incoming
            incoming.resolutionResult.allComponents.forEach { component ->
                val id = component.id
                if (id is ModuleComponentIdentifier && isGameGroup(id.group)) {
                    resolved += "$name resolves game artifact ${id.displayName}"
                }
                if (id is ProjectComponentIdentifier && id.projectPath == forbiddenProject) {
                    resolved += "$name resolves project ${id.projectPath}"
                }
            }
            // Catches game classes under other coordinates or added as plain files.
            incoming.artifactView { componentFilter { it !is ProjectComponentIdentifier } }.files
                .filter { it.exists() }
                .forEach { file ->
                    val tree = if (file.isDirectory) fileTree(file) else if (file.extension == "jar") zipTree(file) else null
                    val gameClass = tree?.matching {
                        gameGroups.forEach { include(it.replace('.', '/') + "/**/*.class") }
                    }?.files?.isNotEmpty() == true
                    if (gameClass) {
                        resolved += "$name resolves ${file.name}, which contains game classes"
                    }
                }
        }
        fail(resolved)

        val references = sortedSetOf<String>()
        sourceSetContainer.flatMap { it.allJava.files }.distinct().forEach { file ->
            val code = withoutComments(file.readText())
            gameReference.findAll(code).forEach { match ->
                val line = code.substring(0, match.range.first).count { it == '\n' } + 1
                references += "${file.relativeTo(rootDirectory).invariantSeparatorsPath}:$line references " +
                    match.value.replace(Regex("\\s"), "")
            }
        }
        fail(references)
    }
}

tasks.named("check") { dependsOn(checkCoreBoundary) }
tasks.withType<JavaCompile>().configureEach { dependsOn(checkCoreBoundary) }
