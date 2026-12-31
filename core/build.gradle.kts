plugins {
    `java-library`
    application
    alias(libs.plugins.jmh)
}

// The mod embeds this jar (jar-in-jar), which needs a version; it is released with the mod.
version = providers.gradleProperty("mod_version").get()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    mainClass = "spacemod.orbit.cli.PropagateCli"
}

jmh {
    jmhVersion = libs.versions.jmh.get()
    // The benchmark reads the reference fixtures from the test resources, so it measures the
    // same workloads as the accuracy report.
    includeTests = true
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform {
        excludeTags("slow", "comparison")
    }
    maxHeapSize = "1g"
    // The documentation tests read these pages, so a change to them must rerun the tests.
    inputs.file(rootProject.file("docs/orbit-engine.md"))
    inputs.file(rootProject.file("docs/manoeuvre-planning.md"))
}

tasks.register<Test>("slowTest") {
    description = "Runs long-running report tests (tag: slow)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("slow") }
    maxHeapSize = "1g"
    testLogging { showStandardStreams = true }
}

tasks.register<Test>("comparisonTest") {
    description = "Runs the numerical-integrator comparison spike (tag: comparison)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("comparison") }
    testLogging { showStandardStreams = true }
}

apply(from = rootProject.file("gradle/core-boundary.gradle.kts"))
