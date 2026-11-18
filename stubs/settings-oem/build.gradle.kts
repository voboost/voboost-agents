plugins {
    id("com.android.application")
}

// Test-only OEM Settings slices (four fixed profiles). Each profile source
// set holds a method-extract of the retained OEM MainActivity critical
// control flow (menu radio group, performMenuOpen, changeOrCreateFragment,
// createFragmentByTag) verified structurally by OemFixtureVerifier against
// stubs/fixtures/<profile>/setting-manifest.json.
//
// All four slices share the FQCN com.qinggan.app.setting.activity.MainActivity,
// so exactly ONE profile source set is compiled per test run, selected by
// -PoemProfile=<profile-id>. Default: none (task suite stays red-neutral —
// running without the property builds only the shell module).

val oemProfile =
    providers.gradleProperty("oemProfile")
        .orElse(providers.gradleProperty("oemProfiles").map { it.split(",").first() })
        .orElse("")
val knownProfiles = listOf("free09-cn-603", "free11-cn-720", "free11-ru-rc71", "free11-ru-rc1")

// Per-profile Robolectric SDK (oem-profiles.json androidApi — review F3):
// the A9 run must exercise the API28 framework, the A11 runs API30. The
// profile's robolectric.properties is generated into the build dir and
// added as a test resource root, so the runner resolves the SDK per profile.
val oemProfileSdk =
    providers.gradleProperty("oemProfileSdk").orElse("").get()
if (oemProfile.isPresent && oemProfile.get().isNotEmpty() && oemProfileSdk.isEmpty()) {
    throw GradleException(
        "-PoemProfile selects the OEM slice but no -PoemProfileSdk was given; " +
            "per-profile SDK is mandatory (free09=*28*, free11=*30*)")
}
if (oemProfileSdk.isNotEmpty() && oemProfileSdk !in listOf("28", "30")) {
    throw GradleException("unknown oemProfileSdk '$oemProfileSdk' (28|30)")
}
val robolectricPropsDir = layout.buildDirectory.dir("robolectric-profile-sdk")

android {
    // The OEM slice sources import com.qinggan.app.setting.R verbatim, so the
    // resource namespace mirrors the host package (same choice as the legacy
    // stubs/settings fixture module).
    namespace = "com.qinggan.app.setting"
    compileSdk = providers.gradleProperty("compile.sdk.version").orElse("34").get().toInt()

    defaultConfig {
        applicationId = "ru.voboost.oem.settings"
        minSdk = 26
        // OEM passport fact, not an axis: every retained Setting APK declares
        // targetSdk 30 (evidence per setting-manifest.json).
        targetSdk = 30
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // OEM driver contract tests resolve the pinned inject checkout
        // (DEV-PLAN step 2): -PoemInjectProjectDir → test JVM system
        // property, so the test never guesses a working directory.
        unitTests.all {
            it.systemProperty(
                "oemInjectProjectDir",
                providers.gradleProperty("oemInjectProjectDir").getOrElse(""))
            // Propagate the offline contract to the nested cargo build (F6).
            it.systemProperty(
                "oemCargoOffline",
                if (project.gradle.startParameter.isOffline) "1" else "0")
            // Per-profile SDK evidence (F3): the probe compares Robolectric's
            // resolved framework against this value.
            it.systemProperty(
                "oemProfileSdk",
                providers.gradleProperty("oemProfileSdk").getOrElse(""))
        }
    }

    // Test-only slice host: never published, so distribution lint checks
    // (ExpiredTargetSdkVersion etc.) do not apply; the OEM passport fixes
    // targetSdk 30 per setting-manifest.json and must not be bumped to
    // satisfy lint. Lint/anroidTest model building is off entirely: its
    // dependency graph drags in androidx artifacts outside the offline
    // verification metadata (core-runtime aar), which the acceptance flow
    // never needs.
    lint {
        checkReleaseBuilds = false
        checkDependencies = false
        abortOnError = false
    }
    // The androidTest lint-model task drags a dependency graph outside the
    // offline verification metadata; a test-only slice host has no
    // instrumented tests, so the model is pointless — disable the lint
    // anchor tasks outright (they are not part of the acceptance flow).
    afterEvaluate {
        tasks.matching {
            it.name.startsWith("lint") || it.name.contains("LintModel")
        }.configureEach {
            enabled = false
        }
    }

    sourceSets {
        // Shared runtime widget doubles (pateo FQCNs) available to the
        // selected slice at compile and test-runtime time.
        getByName("main") {
            java.srcDir("src/testShared/java")
            // Shared fixture contexts source-compiled with this module (the
            // root project compiles AgentFixtureContexts only into its test
            // source set, so the API is not on the project(":") classpath).
            java.srcDir(rootProject.file("stubs/test-support/src/main/java"))
        }
        // Per-profile robolectric.properties (generated): pins the runner SDK
        // to the profile's androidApi. Declared as a test resource root so
        // PackagePropertiesLoader finds it on the test classpath. Only wired
        // when the profile is selected (a profile-less run has no SDK claim).
        // Per-profile slices: only the selected one is wired in below.
    }
}

// Wire the selected profile slice into both main compile and Robolectric
// runtime. Done after evaluation so an unknown -PoemProfile fails loudly.
if (oemProfile.get().isNotEmpty()) {
    if (oemProfile.get() !in knownProfiles) {
        throw GradleException(
            "unknown oemProfile '$oemProfile' (known: $knownProfiles)")
    }
    android {
        sourceSets {
            getByName("main") {
                java.srcDir(file("src/${oemProfile.get()}/java"))
                res.srcDir(file("src/${oemProfile.get()}/res"))
            }
            // The per-profile SDK must be a CLASSPATH resource, so the
            // generated dir is a test resources source root. The
            // slice-dependent tests (MainActivity imports) compile only
            // when a profile slice is wired: a profile-less run stays
            // red-neutral instead of failing compilation.
            if (oemProfileSdk.isNotEmpty()) {
                getByName("test") {
                    resources.srcDir(robolectricPropsDir)
                }
            }
            getByName("test") {
                java.srcDir(file("src/oemSliceTest/java"))
            }
        }
    }
}

// Generate the per-profile robolectric.properties right before test
// compilation starts (never up-to-date across profile switches: the SDK
// travels through the property, task output content depends on it).
if (oemProfileSdk.isNotEmpty()) {
    val genSdkProps = tasks.register("generateOemProfileRobolectricSdk") {
        outputs.dir(robolectricPropsDir)
        // The content depends on -PoemProfile/-PoemProfileSdk which Gradle
        // does not track as task inputs; without this the task stays
        // up-to-date across profile switches and the previous SDK leaks
        // into the next profile run (red probe: OemProfileSdkProbeTest).
        outputs.upToDateWhen { false }
        doLast {
            val out = robolectricPropsDir.get().asFile
            out.mkdirs()
            val scope = if (oemProfile.get().isNotEmpty()) oemProfile.get() else "default"
            out.resolve("robolectric.properties").writeText(
                "# Generated per-profile SDK pin (review F3); scope=$scope\n" +
                    "sdk=$oemProfileSdk\n")
        }
    }
    // The generated properties directory is a test resource root, so every
    // task consuming unit-test resources must run after the generator
    // (Gradle's implicit-dependency validation requires the full wiring).
    tasks.matching {
        it.name.startsWith("processReleaseUnitTest") ||
            it.name.startsWith("compileReleaseUnitTest") ||
            it.name.startsWith("testReleaseUnitTest") ||
            it.name.startsWith("packageReleaseUnitTest") ||
            it.name.startsWith("mergeReleaseUnitTest")
    }.configureEach {
        dependsOn(genSdkProps)
    }
}

dependencies {
    implementation("androidx.fragment:fragment:1.8.5")
    // Production agents runtime the tests drive (HookEngine/HookCallback and
    // the ui-qinggan HookSetting binding) plus the shared test-support
    // fixture contexts compiled together with them.
    implementation(project(":"))
    implementation("org.json:json:20240303")
    testImplementation(project(path = ":", configuration = "hostToolsClasses"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    // AgentOemDaemonClient/test-support JSON-lines protocol uses the same
    // org.json artifact the root tests do.
    testImplementation("org.json:json:20240303")
    testImplementation("androidx.test:core:1.5.0")
    // Production agents runtime under test: the main :agents artifact with
    // the hook runtime (HookEngine/HookCallback) and ui-qinggan binding.
    testImplementation(project(":"))
    // The compile-only OEM dialog widget the production Dialog composes
    // (remediation 2026-10-04 R6 dialog terminal delivery tests).
    testImplementation(project(path = ":", configuration = "qingganWidgetsApiClasses"))
}
