plugins {
    id("com.android.application")
}

// Test-only OEM IME slice (DEV-PLAN step 5, stage 031 minimal PoC).
//
// The slice hosts the source-derived A09 CN 6.0.3 QGIME member used by the
// production keyboard-ru hook chain: EnglishInputProcessor.processKey
// (extracted verbatim from the retained decompiled origin, see
// stubs/fixtures/free09-cn-603/ime-a09-slice-manifest.json) plus the minimal
// OEM doubles the member needs (InputModeSwitcher mode constants, a
// QingganIME-shaped dispatch frame). The Robolectric EditText/InputConnection
// test proves the OEM key handler -> production hook -> actual resulting
// text/mode chain on the host JVM; no device/AVD is claimed.

android {
    namespace = "com.qinggan.app.qgime"
    compileSdk = providers.gradleProperty("compile.sdk.version").orElse("34").get().toInt()

    defaultConfig {
        applicationId = "com.qinggan.app.qgime"
        minSdk = 26
        // OEM passport fact from the retained APK manifest (targetSdk 28 on
        // the Android 9 / API28 head unit; slice manifest evidence).
        targetSdk = 28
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
        unitTests {
            isIncludeAndroidResources = true
            // The slice test reads the production KeyboardRuLayout.json from
            // the checkout root; test workers do not run from the project
            // dir (settings-oem oemInjectProjectDir pattern).
            all {
                it.systemProperty(
                    "voboostAgentsRoot",
                    providers.gradleProperty("voboostAgentsRoot").getOrElse(rootDir.path))
                // RED protocol switch: -PoemSliceRedMode=true binds the
                // processKey hook to a wrong target (hook disabled).
                it.systemProperty(
                    "oemSliceRedMode",
                    providers.gradleProperty("oemSliceRedMode").getOrElse("false"))
                // stage 057: the RU identity slice selects its per-profile
                // fixture through the profile the gate passes (-PoemProfile).
                it.systemProperty(
                    "oemProfile",
                    providers.gradleProperty("oemProfile").getOrElse(""))
            }
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java")
            manifest.srcFile("src/main/AndroidManifest.xml")
            // Stage-062 (059b): the decoded A09 skb corpus (skb_qwerty,
            // skb_number, skb_template1) + placeholder drawables/colors/
            // strings, so XmlKeyboardLoader parses the REAL corpus through
            // Resources.getXml as the origin does.
            res.srcDirs("src/main/res")
        }
        getByName("test") {
            java.srcDirs("src/test/java", "../test-support/src/main/java")
        }
    }

    tasks.withType<Test>().configureEach {
        // review-1530 G4: the lifecycle resolution test loads the root
        // keyboardLifecycleFixture classes dir — compile it first.
        dependsOn(rootProject.tasks.named("compileKeyboardLifecycleFixtureJava"))

        // stage 056: per-profile XML results relocation. The gate runs this
        // module once per ime-filtered profile suite; a filtered test run
        // cleans the task's previous XML outputs, so each profile must own
        // its results dir or the receipt-close originals check would see
        // the other profile's XML wiped. free09 keeps the legacy unsuffixed
        // dir; every other profile passes -PoemImeResultsSuffix=-<tag>.
        val resultsSuffix = providers.gradleProperty("oemImeResultsSuffix").getOrElse("")
        if (resultsSuffix.isNotEmpty()) {
            binaryResultsDirectory.set(
                layout.buildDirectory.dir("test-results/$name$resultsSuffix"))
            reports.junitXml.outputLocation.set(
                layout.buildDirectory.dir("test-results/$name$resultsSuffix"))
        }
    }

    afterEvaluate {
        // AGP re-configures the unit-test task during its own afterEvaluate;
        // re-assert the stage-056 relocation after that so the suffix wins.
        tasks.withType<Test>().named("testDebugUnitTest").configure {
            val resultsSuffix = providers.gradleProperty("oemImeResultsSuffix").getOrElse("")
            if (resultsSuffix.isNotEmpty()) {
                binaryResultsDirectory.set(
                    layout.buildDirectory.dir("test-results/$name$resultsSuffix"))
                reports.junitXml.outputLocation.set(
                    layout.buildDirectory.dir("test-results/$name$resultsSuffix"))
            }
        }
    }
    // Test-only slice host (same rationale as settings-oem): never published,
    // so distribution lint checks (ExpiredTargetSdkVersion at the OEM-passport
    // targetSdk 28) do not apply; the corpus drawables are decoded OEM
    // evidence and their duplicates/locations are not ours to re-package.
    lint {
        checkReleaseBuilds = false
        checkDependencies = false
        abortOnError = false
    }
    afterEvaluate {
        tasks.matching {
            it.name.startsWith("lint") || it.name.contains("LintModel")
        }.configureEach {
            enabled = false
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // 4.11.1 worker-exit hang: the hooked processKey commit left the Gradle
    // Test Executor JVM alive in MessageHub.stop forever (gradle daemon then
    // waits for the process). 4.14.1 carries the looper/shutdown fixes; all
    // artifacts are present in the offline cache.
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.5.0")
    // shadows-framework 4.14.1 pulls monitor:1.7.2 which wants the beta
    // androidx.annotation; the offline cache only carries releases, so pin
    // the release the cache actually has.
    constraints {
        testImplementation("androidx.annotation:annotation:1.8.1")
            .because("offline cache has no 1.7.0-beta01; 1.8.1 supersedes it")
    }
    testImplementation(project(":"))
}

// AGP unit-test tasks live on the debug variant: keep only debug. The
// slice is a test-only host and is never published (settings-oem pattern).
androidComponents {
    beforeVariants { variant ->
        variant.enable = variant.buildType == "debug"
    }
}
