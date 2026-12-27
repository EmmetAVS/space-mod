plugins {
    `java-library`
    alias(libs.plugins.moddev)
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories { mavenCentral() }

// -Pproduct=<directory>: the product's sources, unchanged; this worktree's unless said otherwise.
val productDir = providers.gradleProperty("product").orNull
val product = if (productDir == null) layout.projectDirectory.dir("../../..") else layout.projectDirectory.dir(productDir)
layout.buildDirectory = layout.projectDirectory.dir(if (productDir == null) "build/candidate" else "build/baseline")

val productSet = sourceSets.create("product") {
    java.srcDir(product.dir("core/src/main/java"))
    java.srcDir(product.dir("mod/src/main/java"))
    resources.srcDir(product.dir("mod/src/main/resources"))
}

// main from before REGION-04 has no regions.
sourceSets.main { java.srcDir(if (productDir == null) "src/regions/java" else "src/noregions/java") }

dependencies { implementation(productSet.output) }

val autoJoin = providers.gradleProperty("autoJoin").orNull
val sessionDir = providers.gradleProperty("sessionDir").orNull

neoForge {
    version = libs.versions.neoforge.get()
    addModdingDependenciesTo(productSet)
    accessTransformers.from(product.file("mod/src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        for ((run, letter) in listOf("client" to "A", "client2" to "B")) {
            create(run) {
                client()
                gameDirectory = layout.projectDirectory.dir("run/client$letter")
                programArguments.addAll("--username", "Player$letter")
                if (autoJoin != null) {
                    programArguments.addAll("--quickPlayMultiplayer", autoJoin)
                    systemProperty("region04.join", autoJoin)
                }
                if (sessionDir != null) {
                    systemProperty("region04.output", sessionDir)
                }
            }
        }
        create("server") {
            server()
            if (sessionDir != null) {
                gameDirectory = layout.projectDirectory.dir("$sessionDir/server")
                systemProperty("region04.output", sessionDir)
            }
            programArgument("--nogui")
            for (name in listOf("first", "last", "fake", "rate", "keys")) {
                providers.gradleProperty("session.$name").orNull?.let { systemProperty("region04.$name", it) }
            }
        }
    }
    mods {
        create("spacemod") { sourceSet(productSet) }
        create("region04session") { sourceSet(sourceSets.main.get()) }
    }
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

tasks.named<ProcessResources>("processProductResources") {
    val values = listOf("mod_id", "mod_name", "mod_version").associateWith { providers.gradleProperty(it).get() }
    inputs.properties(values)
    filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
}
