// Independent acceptance suite for Task 001 / roadmap node CORE-01.
// Maintained separately from the engine; see acceptance/README.md.

plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(project(":core"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

// Command-line contract: the cases below run the main class, classpath and JVM arguments of
// :core:run (the contract's `./gradlew -q :core:run --args=...`) and record stdout and the exit
// code under build/cli for CliTest. The arguments are part of the suite, not the engine.
evaluationDependsOn(":core")
val cliDir = layout.buildDirectory.dir("cli")
val cliCases = mapOf(
    "success" to "--mu 3.986004418e14 --r 7000000,0,0 --v 0,7546.053290107542,0 --dt 1457.1291594215038",
    "success3d" to "--mu 3.986004418e14 --r -3000000,4000000,12000000 --v 2000.5,-1500.25,750.125 --dt -2500.75",
    "negzero" to "--mu 3.986004418e14 --r 7000000,0,0 --v 0,9241.990066306838,0 --dt -0.0",
    "settings" to "--mu 3.986004418e14 --r 7000000,0,0 --v 0,9241.990066306838,0 --dt 2809.5064817909283 " +
        "--max-iterations 32 --tolerance 1e-10 --min-distance-fraction 1e-5",
    "invalid" to "--mu -1 --r 7000000,0,0 --v 0,7546,0 --dt 1000",
    "radial" to "--mu 3.986004418e14 --r 7000000,0,0 --v 1000,0,0 --dt 1000",
    "mindist" to "--mu 3.986004418e14 --r 7000000,0,0 --v -5000,0.001,0 --dt 2000",
    "argMissing" to "--mu 3.986004418e14 --r 7000000,0,0 --v 0,7546,0",
    "argBadNumber" to "--mu abc --r 7000000,0,0 --v 0,7546,0 --dt 1",
    "argBadVector" to "--mu 3.986004418e14 --r 7000000,0 --v 0,7546,0 --dt 1",
)
val coreRun = project(":core").tasks.findByName("run") as? JavaExec
interface InjectedExec {
    @get:javax.inject.Inject
    val exec: org.gradle.process.ExecOperations
}
val execOps = objects.newInstance<InjectedExec>().exec
val cliTasks = cliCases.map { (name, argLine) ->
    tasks.register("cli-$name") {
        description = "Runs :core:run's main class for CLI acceptance case $name."
        val out = cliDir.map { it.file("$name.out") }
        val code = cliDir.map { it.file("$name.exit") }
        outputs.file(out)
        outputs.file(code)
        outputs.upToDateWhen { false }
        dependsOn(project(":core").tasks.named("classes"))
        doLast {
            val o = out.get().asFile
            o.parentFile.mkdirs()
            if (coreRun == null) {
                o.writeText("")
                code.get().asFile.writeText("missing :core:run task")
                return@doLast
            }
            val result = execOps.javaexec {
                mainClass.set(coreRun.mainClass)
                classpath = coreRun.classpath
                jvmArgs(coreRun.allJvmArgs)
                args(argLine.split(" "))
                standardOutput = o.outputStream()
                isIgnoreExitValue = true
            }
            code.get().asFile.writeText(result.exitValue.toString())
        }
    }
}

// Optional: run the suite against another engine implementation (used to evaluate the
// suite itself with deliberately wrong "mutant" engines; see evaluate-mutants.sh).
val engineOverride = providers.gradleProperty("acceptance.engine")
val reportDir = layout.buildDirectory.dir("reports/acceptance")

fun Test.common() {
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    maxHeapSize = "1g"
    inputs.property("acceptance.engine", engineOverride.orElse("default"))
    engineOverride.orNull?.let { systemProperty("acceptance.engine", it) }
    // V2 held-out set: -Pacceptance.heldout=DIR (a verified snapshot directory)
    providers.gradleProperty("acceptance.heldout").orNull?.let { systemProperty("acceptance.heldout", it) }
    inputs.property("acceptance.heldout", providers.gradleProperty("acceptance.heldout").orElse("none"))
    systemProperty("acceptance.cliDir", cliDir.get().asFile.absolutePath)
    systemProperty("acceptance.reportDir", reportDir.get().asFile.absolutePath)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    description = "Runs the independent acceptance tests (pass/fail)."
    common()
    useJUnitPlatform { excludeTags("performance") }
    dependsOn(cliTasks)
}

tasks.register<Test>("performanceTest") {
    description = "Runs the acceptance performance measurement (tag: performance)."
    group = "verification"
    common()
    useJUnitPlatform { includeTags("performance") }
    testLogging { showStandardStreams = true }
    outputs.upToDateWhen { false }
}

// On a branch without the engine (e.g. main before CORE-01 is merged) the suite cannot
// compile. Skip it there so the rest of the build still works, but refuse to "pass"
// when an acceptance task is requested explicitly.
if (!rootProject.file("core/src/main/java/spacemod/orbit/KeplerPropagator.java").exists()) {
    val requested = gradle.startParameter.taskNames.any { it.startsWith(":acceptance") || it.startsWith("acceptance:") }
    if (requested) {
        throw GradleException("acceptance: the engine (spacemod.orbit.KeplerPropagator) is not in this tree; " +
            "run the suite on a tree that contains the CORE-01 implementation.")
    }
    logger.warn("acceptance: engine not present in this tree; acceptance tasks are disabled.")
    tasks.configureEach { enabled = false }
}
