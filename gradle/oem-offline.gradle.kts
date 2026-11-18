// Offline OEM test orchestration (DEV-PLAN 2026-09-22-22-51-oem-tests).
//
// verifyOemOffline:
//   1. oemRunShared   — ONE profile-independent component run (root :test
//                       suites + :stubs:launcher), XML copied into
//                       <runId>/shared/ with a receipt.
//   2. oemRun<profile> (×4) — stubs:settings-oem Robolectric suite against
//                       exactly that profile's OEM slice (-PoemProfile) and
//                       that profile's SDK (-PoemProfileSdk), XML into
//                       <runId>/<profile>/ with a receipt.
//   3. verifyOemAcceptance — the Java run validator (tools/java, class
//                       whole runId tree (bindings profileScope decides
//                       shared vs per-profile tuples).
//
// Acceptance-review constraints implemented here (F1/F3/F6, R1 v3):
//   - --offline is PROPAGATED to every nested invocation (CI contract).
//   - v3 producer receipt (review 2026-09-25): ONE run receipt per runId,
//     two phases — oemReceiptOpen captures the ACTUAL start epoch and the
//     complete source/input digest set BEFORE the first suite subprocess;
//     oemReceiptClose re-digests after all suites (mid-run drift fails the
//     build), freshness-gates the ORIGINAL suite results dirs (a stale
//     original cannot be refreshed by copying) and stamps per-suite exits,
//     per-profile SDK and full XML identity. The validator (schema 3)
//     recomputes everything and rejects legacy per-suite receipts.
//   - no nested task may be UP-TO-DATE: --rerun-tasks --no-build-cache on
//     every invocation (stale XML is not acceptance evidence).
//   - the systemservice classes the root isolation suite reads are built
//     by an explicit task dependency, not assumed from a previous build.
//   - single-receipt integrity: oemSuiteExits/oemSuiteSdks are collected
//     by the suite tasks into a shared JSON file; oemReceiptClose runs
//     strictly after ALL suite tasks (dependsOn every oemRun*), so the
//     root receipt is neither raced nor overwritten. All tasks run
//     sequentially through Gradle's single-execution guarantee for this
//     task graph (mustRunAfter ordering across suite tasks keeps one
//     subprocess active at a time).

import groovy.json.JsonOutput

import javax.inject.Inject

val oemPlanDir = rootProject.file("stubs/oem-evidence")
val oemProfiles = listOf("free09-cn-603", "free11-cn-720", "free11-ru-rc71", "free11-ru-rc1")

// --- runId + output root ---------------------------------------------------
val oemRunIdValue: String =
    (providers.systemProperty("oemRunId").orNull)
        ?: java.util.UUID.randomUUID().toString().take(12)
val oemOutputRoot = rootProject.layout.buildDirectory.dir("oem-offline")

// Profile SDK (oem-profiles.json — per-profile runtime identity, F3).
val oemProfileSdk = mapOf(
    "free09-cn-603" to 28,
    "free11-cn-720" to 30,
    "free11-ru-rc71" to 30,
    "free11-ru-rc1" to 30,
)

// v3 run receipt plumbing (review 2026-09-25 R1): one receipt per runId,
// opened BEFORE the first suite subprocess, closed after the last.
// (oemInjectDirFinal hoisted here — Kotlin DSL evaluates top-down.)
val oemInjectDirEarly = providers.gradleProperty("oemInjectProjectDir").orElse("").get()
val oemReceiptMetaFile = oemOutputRoot.get().file("$oemRunIdValue/suite-meta.jsonl").asFile

open class OemReceiptTask @Inject constructor() : DefaultTask() {
    @get:Input
    val phase: Property<String> = project.objects.property(String::class.java)

    @get:Input
    val oemRunId: Property<String> = project.objects.property(String::class.java)

    @get:Input
    val injectDir: Property<String> = project.objects.property(String::class.java)

    @get:OutputDirectory
    val outputDir: DirectoryProperty = project.objects.directoryProperty()

    @get:InputFile
    val validator: RegularFileProperty = project.objects.fileProperty()

    /** i18nTools runtime classpath entries for the Java validator (tools/java). */
    @get:InputFiles
    val classpathProviders = project.objects.fileCollection()

    @get:Optional
    @get:Input
    val metaFile: Property<String> = project.objects.property(String::class.java)

    @get:Optional
    @get:Input
    val command: Property<String> = project.objects.property(String::class.java)

    @get:Optional
    @get:Input
    val driverSha: Property<String> = project.objects.property(String::class.java)

    @get:Input
    val matrix: Property<String> = project.objects.property(String::class.java)

    private fun tool(vararg args: String): Int {
        val javaBin = java.io.File(System.getProperty("java.home"), "bin/java").absolutePath
        val classpathEntries = classpathProviders.files.map { it.absolutePath }
        val cmd = mutableListOf(
            javaBin,
            "-cp", classpathEntries.joinToString(java.io.File.pathSeparator),
            "ru.voboost.oem.OemRunValidator",
            "emit-receipt",
            "--root", project.rootProject.projectDir.absolutePath,
            "--run-id", oemRunId.get(),
            "--matrix", matrix.get(),
            "--phase", phase.get())
        if (phase.get() == "open" && command.get().isNotEmpty()) {
            cmd.add("--command"); cmd.add(command.get())
        }
        if (phase.get() == "open" && driverSha.get().isNotEmpty()) {
            cmd.add("--driver-sha"); cmd.add(driverSha.get())
        }
        if (injectDir.get().isNotEmpty()) {
            cmd.add("--inject-dir"); cmd.add(injectDir.get())
        }
        if (phase.get() == "close") {
            if (driverSha.get().isNotEmpty()) {
                cmd.add("--driver-sha"); cmd.add(driverSha.get())
            }
            cmd.add("--suites")
            val lines = java.io.File(metaFile.get())
                .takeIf { it.isFile() }?.readLines().orEmpty()
                .filter { it.isNotBlank() }
                .map { groovy.json.JsonSlurper().parseText(it) as Map<*, *> }
            val suiteMap = LinkedHashMap<String, Any>()
            for (m in lines) {
                val name = m["suite"] as String
                val inner = LinkedHashMap<String, Any>()
                inner["exitCode"] = (m["exitCode"] as Number).toInt()
                if ((m["sdk"] as Number).toInt() != 0) inner["sdk"] = (m["sdk"] as Number).toInt()
                suiteMap[name] = inner
            }
            cmd.add(groovy.json.JsonOutput.toJson(suiteMap))
            for (m in lines) {
                for (ox in (m["origXml"] as List<*>).orEmpty()) {
                    cmd.add("--orig-xml"); cmd.add(ox as String)
                }
            }
        }
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        // review-003: close tool stdout/stderr used to be lost; keep it for
        // diagnosis in the build log area of the run.
        val sink = java.io.File(
            outputDir.get().asFile, oemRunId.get() + "-receipt-" + phase.get() + ".log")
        sink.parentFile.mkdirs()
        java.io.PrintStream(java.io.FileOutputStream(sink)).use { s ->
            val reader = java.io.BufferedReader(
                java.io.InputStreamReader(proc.inputStream))
            while (true) {
                val line = reader.readLine() ?: break
                s.println(line)
            }
        }
        return proc.waitFor()
    }

    @TaskAction
    fun act() {
        val code = tool()
        if (code != 0) {
            throw GradleException("run receipt ${phase.get()} FAILED (exit $code)")
        }
    }
}

val oemValidatorSource = rootProject.file("tools/java/ru/voboost/oem/OemRunValidator.java")
val oemValidatorClasspath = project.extensions.getByType(org.gradle.api.plugins.JavaPluginExtension::class.java)
    .sourceSets.getByName("i18nTools").runtimeClasspath

val oemReceiptOpen = tasks.register<OemReceiptTask>("oemReceiptOpen") {
    group = "oem-offline"
    description = "Open the v3 run receipt (actual start + pre-run source digests)"
    phase.set("open")
    oemRunId.set(oemRunIdValue)
    injectDir.set(oemInjectDirEarly)
    command.set("verifyOemOffline runId=$oemRunIdValue")
    driverSha.set(providers.gradleProperty("oemDriverSha").orElse(""))
    matrix.set(oemPlanDir.resolve("test-matrix.json").absolutePath)
    outputDir.set(oemOutputRoot)
    validator.set(oemValidatorSource)
    classpathProviders.from(oemValidatorClasspath)
    dependsOn(oemValidatorClasspath)
}

val oemReceiptClose = tasks.register<OemReceiptTask>("oemReceiptClose") {
    group = "oem-offline"
    description = "Close the v3 run receipt (post digests, freshness gate, XML identity)"
    phase.set("close")
    oemRunId.set(oemRunIdValue)
    injectDir.set(oemInjectDirEarly)
    metaFile.set(oemReceiptMetaFile.absolutePath)
    outputDir.set(oemOutputRoot)
    validator.set(oemValidatorSource)
    classpathProviders.from(oemValidatorClasspath)
    driverSha.set(providers.gradleProperty("oemDriverSha").orElse(""))
    matrix.set(oemPlanDir.resolve("test-matrix.json").absolutePath)
    dependsOn(oemValidatorClasspath)
}

// --offline propagation: the outer launcher received the flag; nested
// invocations must not silently go online.
val oemOffline = gradle.startParameter.isOffline

open class OemSuiteRun @Inject constructor() : DefaultTask() {

    /** Suite directory name under <runId>/: 'shared' or a profile id. */
    @get:Input
    val suiteName: Property<String> = project.objects.property(String::class.java)

    /** (gradle-log label, args) pairs — each a full nested test invocation. */
    @get:Input
    val invocations: ListProperty<String> = project.objects.listProperty(String::class.java)

    @get:Input
    val oemRunId: Property<String> = project.objects.property(String::class.java)

    @get:Input
    val offline: Property<Boolean> = project.objects.property(Boolean::class.java)

    @get:Optional
    @get:Input
    val sdk: Property<Int> = project.objects.property(Int::class.java)

    @get:InputFiles
    val resultsDirs: ListProperty<String> = project.objects.listProperty(String::class.java)

    @get:OutputDirectory
    val outputDir: DirectoryProperty = project.objects.directoryProperty()

    @get:Input
    val driverSha: Property<String> = project.objects.property(String::class.java)
        .convention(project.providers.gradleProperty("oemDriverSha").orElse(""))

    private fun runLogged(out: java.io.File, label: String, rawArgs: List<String>): Int {
        val wrapper = project.rootProject.projectDir.resolve("gradlew")
        val command = mutableListOf(wrapper.absolutePath)
        if (offline.get()) command.add("--offline")
        command.add("--continue")
        command.add("--no-build-cache")
        command.add("--rerun-tasks")
        command.add("-PoemDriverSha=${driverSha.get()}")
        command.addAll(rawArgs)
        val process =
            ProcessBuilder(command)
                .directory(project.rootProject.projectDir)
                .redirectErrorStream(true)
                .start()
        val log = out.resolve("gradle-$label.log")
        java.io.PrintStream(java.io.FileOutputStream(log)).use { sink ->
            val reader = java.io.BufferedReader(java.io.InputStreamReader(process.inputStream))
            while (true) {
                val line = reader.readLine() ?: break
                sink.println(line)
            }
        }
        return process.waitFor()
    }

    @TaskAction
    fun run() {
        val out = outputDir.get().asFile.resolve(oemRunId.get()).resolve(suiteName.get())
        out.mkdirs()
        // Each invocation entry: "label|arg1 arg2 ..." (a small serialization:
        // Gradle @Input properties stay simple strings).
        val inv = invocations.get()
        var lastExit = 0
        var failedLabel: String? = null
        // review-003: the shared root results dir accumulates TEST-*.xml from
        // earlier builds beyond this run's --tests selection. Copy — and prove —
        // only the XML this run actually produced: snapshot each results dir
        // BEFORE the invocations, then process only files newly written/updated.
        val resultsRoots = resultsDirs.get().map {
            java.io.File(project.rootProject.projectDir, it)
        }
        val preState = resultsRoots.map { dir ->
            dir to (dir.listFiles { f -> f.name.startsWith("TEST-") }
                ?.associate { it.name to it.lastModified() } ?: emptyMap())
        }.toMap()
        for (entry in inv) {
            val sep = entry.indexOf('|')
            val label = entry.substring(0, sep)
            val args = entry.substring(sep + 1).split(' ')
            val code = runLogged(out, label, args)
            if (code != 0) {
                lastExit = code
                if (failedLabel == null) failedLabel = label
            }
        }
        val produced = resultsRoots.flatMap { dir ->
            val before = preState[dir].orEmpty()
            dir.listFiles { f -> f.name.startsWith("TEST-") }?.map { dir to it }
                ?.filter { (d, f) -> before[f.name] == null || before[f.name] != f.lastModified() }
                ?: emptyList()
        }
        // Honor real exits: a failed suite records its exit for the run
        // receipt AND fails the task right after copying what exists (the
        // receipt close then reports suite-failed for this suite).
        var xmlCount = 0
        val rootPath = project.rootProject.projectDir.toPath()
        producedXmlRel = produced.map { (_, xml) ->
            rootPath.relativize(xml.toPath()).toString()
        }
        for ((dir, xml) in produced) {
            xml.copyTo(out.resolve(xml.name), overwrite = true)
            xmlCount++
        }
        if (lastExit != 0) {
            recordMeta(lastExit)
            throw GradleException(
                "oem suite run FAILED ($failedLabel): ${suiteName.get()} " +
                    "(see ${out.resolve("gradle-$failedLabel.log")})")
        }
        if (xmlCount == 0) {
            recordMeta(1)
            throw GradleException("oem suite run produced no JUnit XML: ${suiteName.get()}")
        }
        recordMeta(0)
    }

    /** Per-suite exit/SDK metadata appended to the run collection file
     * (consumed by oemReceiptClose). Each suite task appends its own JSON
     * entry under a unique aggregation key; Gradle executes the appends
     * inside the task action, sequential within this task graph. */
    @get:Input
    val metaFile: Property<String> = project.objects.property(String::class.java)

    private var producedXmlRel: List<String> = emptyList()

    private fun recordMeta(exitCode: Int) {
        val f = java.io.File(metaFile.get())
        f.parentFile.mkdirs()
        // one line per suite incl. exactly the original XML this run
        // produced: {"suite": "...", "exitCode": N, "sdk": N, "origXml": [...]}
        val entry = JsonOutput.toJson(mapOf(
            "suite" to suiteName.get(),
            "exitCode" to exitCode,
            "sdk" to (sdk.orNull ?: 0),
            "origXml" to producedXmlRel)) + "\n"
        synchronized(f) { f.appendText(entry) }
    }
}

// --- shared component run ----------------------------------------------------

// Final inject dir read once (Configuration-Cache-safe, review F6):
// kept as an alias of the hoisted early read.
val oemInjectDirFinal = oemInjectDirEarly

val oemSharedInvoker = tasks.register<OemSuiteRun>("oemRunShared") {
    group = "oem-offline"
    description = "One profile-independent component run (root suites + launcher)"
    suiteName.set("shared")
    oemRunId.set(oemRunIdValue)
    offline.set(oemOffline)
    sdk.set(0)
    invocations.set(listOf(
        "root-suites|" +
            ":test --tests ru.voboost.agents.vehicle.drive.* " +
            "--tests ru.voboost.agents.keyboard.* " +
            "--tests ru.voboost.agents.font.cyrillic.* " +
            "--tests ru.voboost.agents.AgentEntry* " +
            "--tests ru.voboost.agents.AgentOem* " +
            "--tests ru.voboost.ui.qinggan.* " +
            "-PoemInjectProjectDir=$oemInjectDirFinal",
        "launcher|:stubs:launcher:testBaseReleaseUnitTest -PoemInjectProjectDir=$oemInjectDirFinal",
        // stage 030: the A09 beta1 connected deferred-readback leaves live
        // in the systemservice suite; the shared gate must EXECUTE them
        // (their XML proves the CORE15-18@free09-cn-603 deferred leaves).
        "systemservice|" +
            ":stubs:systemservice:testReleaseUnitTest --tests *DeferredReadbackAndroidTest " +
            "-PoemInjectProjectDir=$oemInjectDirFinal",
        // stage 068 (review-067 step 4): the REAL-RESOLUTION font leaves
        // (drifted-but-valid SFNT through Resources.openRawResource ->
        // stock Typeface + stock cache) live in the stubs:settings
        // Robolectric module; the shared gate must EXECUTE them (their XML
        // proves the CORE-13 fail-closed seam at the resolution level).
        // Keep the filter broad: every FontCyrillicAndroidCallbackTest
        // leaf is a shared profile-independent contract.
        "settings-fontcallback|" +
            ":stubs:settings:testReleaseUnitTest --tests *FontCyrillicAndroidCallbackTest " +
            "-PoemInjectProjectDir=$oemInjectDirFinal",
    ))
    resultsDirs.set(listOf(
        "build/test-results/test",
        "stubs/launcher/build/test-results/testBaseReleaseUnitTest",
        "stubs/systemservice/build/test-results/testReleaseUnitTest",
        "stubs/settings/build/test-results/testReleaseUnitTest",
    ))
    outputDir.set(oemOutputRoot)
    metaFile.set(oemReceiptMetaFile.absolutePath)
    // The root isolation suite reads the systemservice prebuilt classes:
    // an explicit producer dependency (F6), not a side-channel.
    dependsOn(":stubs:systemservice:assembleRelease")
    dependsOn(oemReceiptOpen)
    mustRunAfter(oemReceiptOpen)
    // The check chain runs verifyOemOffline together with the producer Test
    // tasks whose result XML dirs are INPUTS above (@InputFiles). Each suite
    // task snapshots those dirs before its OWN nested invocations and copies
    // only the XML it produced, so a same-graph producer must not write the
    // dirs in the interim — declare ordering, not a dependency (the suites
    // re-run everything nested with --rerun-tasks and never consume the
    // outer producer's outputs).
    mustRunAfter(
        ":test",
        ":stubs:launcher:testBaseReleaseUnitTest",
        ":stubs:systemservice:testReleaseUnitTest",
        ":stubs:settings:testReleaseUnitTest",
    )
}

oemReceiptOpen {
    mustRunAfter(tasks.named("clean"))
}

// --- per-profile runs ---------------------------------------------------------

// stage 056: per-profile ime-oem module test filters AND results dirs. The
// A09 profile runs the whole A09 module suite (stages 031-053 leaves). The
// A11 CN profile runs ONLY the A11 identity/chain class at the profile SDK
// (30): the A09 leaves are NOT A11 evidence and must not land in the A11
// suite XML, and the A11 leaves must not be misread as A09 evidence. Each
// ime-filtered profile owns a SUFFIXED XML results dir — a filtered test
// run cleans the task's previous XML outputs, so a shared dir would wipe
// the other profile's originals before receipt close (pair: classes to
// results-suffix; empty suffix = the legacy unsuffixed dir).
val oemImeTestFilter: Map<String, Pair<List<String>, String>> = mapOf(
    "free09-cn-603" to (listOf(
        "ru.voboost.agents.keyboard.ru.KeyboardRuImeOemProcessKeySliceTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuImeOemPublicLifecycleStartTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuOemPublicLifecyclePositiveTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuOemSwitchModeForUserKeyChainTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuSaveInputModeHookBackupLegTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuSecondImeIdentitySliceTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuSkbPoolSliceTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuOemSwitcherMembersTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuOemSkbLoaderTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuOemQingganImeFaceTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuVisibleKeyboardChainTest",
        "ru.voboost.agents.keyboard.en.KeyboardEnPublicOemLifecycleChainTest",
        // review-0901 F3: the second-IME-target chains and their identity
        // boundary negatives run in the mandatory free09-CN profile suite.
        "ru.voboost.agents.keyboard.ru.KeyboardRuSecondTargetVisibleKeyboardChainTest",
        "ru.voboost.agents.keyboard.en.KeyboardEnPublicOemLifecycleChainSecondTargetTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuSecondTargetIdentityBoundaryTest",
        "ru.voboost.agents.keyboard.ru.KeyboardRuPrimaryTargetIdentityBoundaryTest",
        // review-0901 F3: the EN→RU→EN ownership flips through the
        // production controller with the real keyboard agents on the
        // second process identity (fail-closed per flip on the host JVM,
        // declared native boundary).
        "ru.voboost.agents.keyboard.ru.KeyboardRuSecondTargetControllerOwnershipTest",
        // review-1530 G3: the POSITIVE ownership leaf — the real agents
        // run their FULL successful lifecycle through the production
        // controller path (unhook-before-install, complete hook set,
        // working OEM input per flip) via the host ContextFactory seam.
        "ru.voboost.agents.keyboard.ru.KeyboardRuSecondTargetControllerOwnershipPositiveTest",
    ) to ""),
    "free11-cn-720" to (listOf(
        "ru.voboost.agents.keyboard.ru.KeyboardRuA11CnImeIdentitySliceTest",
    ) to "-a11cn"),
    // stage 057: one RU class serves both RU profiles; the -PoemProfile the
    // gate passes per suite selects the per-profile fixture inside the test.
    "free11-ru-rc71" to (listOf(
        "ru.voboost.agents.keyboard.ru.KeyboardRuA11RuImeIdentitySliceTest",
    ) to "-rc71"),
    "free11-ru-rc1" to (listOf(
        "ru.voboost.agents.keyboard.ru.KeyboardRuA11RuImeIdentitySliceTest",
    ) to "-rc1"),
)

oemProfiles.forEach { profile ->
    tasks.register<OemSuiteRun>("oemRun" + profile) {
        group = "oem-offline"
        description = "Run offline OEM tests for profile $profile"
        suiteName.set(profile)
        oemRunId.set(oemRunIdValue)
        offline.set(oemOffline)
        sdk.set(oemProfileSdk[profile] ?: 0)
        invocations.set(listOf(
            "settings-oem|:stubs:settings-oem:testReleaseUnitTest " +
                "-PoemProfile=$profile " +
                "-PoemProfileSdk=${oemProfileSdk[profile] ?: 0} " +
                "-PoemInjectProjectDir=$oemInjectDirFinal"))
        val imeEntry = oemImeTestFilter[profile]
        if (imeEntry != null) {
            val imeFilter: List<String> = imeEntry.first
            val imeResultsSuffix: String = imeEntry.second
            // stage 050/056: the mandatory IME host leaves live in the
            // test-owned :stubs:ime-oem module. They run as an additional
            // invoker of their OWN profile suite only — their fresh XML
            // lands in the ORIGINAL profile-owned result dir and the v3
            // suite receipt (origXml manifest) like every other product.
            val filterArgs = imeFilter.joinToString(" ") { "--tests $it" }
            val suffixArg = if (imeResultsSuffix.isEmpty()) ""
                else " -PoemImeResultsSuffix=$imeResultsSuffix"
            invocations.set(invocations.get() + listOf(
                "ime-oem|:stubs:ime-oem:testDebugUnitTest $filterArgs$suffixArg " +
                    "-PoemProfile=$profile " +
                    "-PoemProfileSdk=${oemProfileSdk[profile] ?: 0} " +
                    "-PoemInjectProjectDir=$oemInjectDirFinal"))
            resultsDirs.set(listOf(
                "stubs/settings-oem/build/test-results/testReleaseUnitTest",
                "stubs/ime-oem/build/test-results/testDebugUnitTest$imeResultsSuffix"))
        } else {
            resultsDirs.set(listOf(
                "stubs/settings-oem/build/test-results/testReleaseUnitTest"))
        }
        outputDir.set(oemOutputRoot)
        metaFile.set(oemReceiptMetaFile.absolutePath)
        mustRunAfter(oemReceiptOpen)
        // Same ordering rationale as oemRunShared: the result XML dirs are
        // @InputFiles produced by Test tasks that can share the check graph.
        mustRunAfter(
            ":stubs:settings-oem:testReleaseUnitTest",
            ":stubs:ime-oem:testDebugUnitTest",
        )
    }
}

tasks.register("verifyOemOffline") {
    group = "verification"
    description = "Offline OEM tests: shared run + four profile runs + acceptance check"
    dependsOn(oemSharedInvoker)
    oemProfiles.forEach { profile -> dependsOn("oemRun$profile") }
    // Strictly sequential (one subprocess at a time) and single receipt:
    // close depends on every suite task, suites run after open.
    dependsOn(oemReceiptClose)
}

oemReceiptClose.configure {
    dependsOn(oemSharedInvoker)
    oemProfiles.forEach { profile -> dependsOn("oemRun$profile") }
    mustRunAfter(oemSharedInvoker)
    oemProfiles.forEach { profile -> mustRunAfter(tasks.named("oemRun$profile")) }
}
oemSharedInvoker.configure { mustRunAfter(oemReceiptOpen) }
oemProfiles.forEach { profile ->
    tasks.named<OemSuiteRun>("oemRun$profile").configure {
        mustRunAfter(oemSharedInvoker)
    }
}

// --- final validator ------------------------------------------------------------

open class OemResultVerify : DefaultTask() {
    @get:InputDirectory
    val outputDir: DirectoryProperty = project.objects.directoryProperty()

    @get:InputFile
    val matrix: RegularFileProperty = project.objects.fileProperty()

    @get:InputFile
    val validator: RegularFileProperty = project.objects.fileProperty()

    /** i18nTools runtime classpath entries for the Java validator (tools/java). */
    @get:InputFiles
    val classpathProviders = project.objects.fileCollection()

    @get:Input
    val oemRunId: Property<String> = project.objects.property(String::class.java)

    @TaskAction
    fun verify() {
        val javaBin = java.io.File(System.getProperty("java.home"), "bin/java").absolutePath
        val classpathEntries = classpathProviders.map { it.absolutePath }
        val result = project.providers.exec {
            commandLine(
                javaBin,
                "-cp", classpathEntries.joinToString(java.io.File.pathSeparator),
                "ru.voboost.oem.OemRunValidator",
                "validate",
                "--output", outputDir.get().asFile.resolve(oemRunId.get()).absolutePath,
                "--matrix", matrix.get().asFile.absolutePath,
                "--checkout", project.rootProject.projectDir.absolutePath,
            )
        }
        if (result.result.get().exitValue != 0) {
            throw GradleException("oem offline acceptance FAILED (runId=${oemRunId.get()})")
        }
    }
}

tasks.register<OemResultVerify>("verifyOemAcceptance") {
    group = "verification"
    description = "Validate offlineAcceptance tuples against the run tree"
    outputDir.set(oemOutputRoot)
    matrix.set(oemPlanDir.resolve("test-matrix.json"))
    validator.set(oemValidatorSource)
    classpathProviders.from(oemValidatorClasspath)
    oemRunId.set(oemRunIdValue)
    dependsOn(tasks.named("verifyOemOffline"))
    dependsOn(oemValidatorClasspath)
}

tasks.named("verifyOemOffline") {
    finalizedBy(tasks.named("verifyOemAcceptance"))
}

// The coverage/critical verifiers in the check graph read full-suite
// execution data (jacoco *.exec + test-results XML) produced by the same
// Test tasks the OEM gate re-runs NESTED with --rerun-tasks and a --tests
// filter: the nested run rewrites those artifacts down to the filtered
// set. The suite tasks must run AFTER the verifiers have consumed the full
// artifacts (ordering only, not dependencies): oemRun*.mustRunAfter(X)
// forces X before the suite.
val oemAllSuiteRuns = listOf(
    oemSharedInvoker,
    tasks.named("oemRunfree09-cn-603"),
    tasks.named("oemRunfree11-cn-720"),
    tasks.named("oemRunfree11-ru-rc1"),
    tasks.named("oemRunfree11-ru-rc71"),
)
listOf(
    "verifyCriticalAgentBehavior",
    "verifyDialogTimeout",
    "verifyDialogInterruption",
    "verifyDialogTerminal",
    "verifyTboxGesture",
    "verifyDaemonSocketLifecycle",
    "verifyLauncherApplicationReadiness",
    "verifyLauncherUserApps",
    "verifyLauncherOrderPersistence",
    "verifyLauncherIconRendering",
    "verifyLauncherStockBindProvenance",
    "verifyTabRadioReplacement",
    "verifyRussianDeleteStyle",
    "verifySettingsPanelGeometry",
    "verifySettingsQueuedRefresh",
    "verifySettingsRadioAnimation",
    "verifySettingsSkinColors",
    "verifySettingsLayoutEvidence",
    "verifyReleaseCoverage",
    "jacocoReleaseReport",
    "jacocoCommonReport",
    "jacocoModulesReport",
).forEach { name ->
    val verifier = tasks.matching { it.name == name }
    if (verifier.isNotEmpty()) {
        oemAllSuiteRuns.forEach { suite ->
            suite.configure { mustRunAfter(verifier) }
        }
    }
}

// The aggregate belongs to the ordinary check chain (F6): verifyOemOffline
// is the plan's acceptance gate and must not dangle outside check.
tasks.named("check") {
    dependsOn(tasks.named("verifyOemOffline"))
}
