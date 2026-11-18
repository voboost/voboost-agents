plugins {
    id("com.android.application")
}

// Test-only OEM host-app slices for the extra families (review-tail C):
// launcher, media, island, keys, audio, login, phone, systemservice,
// canbus, cluster, pateo, yandex, setting, vehicleair. The per-family
// sources hold method-extracts of the locked decompiled hosts
// (plans/2026-09-27 chain lock); collisions of equal OEM FQCNs across
// families are isolated because exactly one family compiles per run.
//
// Selection: -PoemFamily=<family> -PoemProfile=<profile> [-PoemProfileSdk=28|30].
// Default: none — a property-less build stays compilable and red-neutral.

val oemFamily = providers.gradleProperty("oemFamily").orElse("")
val oemProfile = providers.gradleProperty("oemProfile").orElse("")
val knownProfiles = listOf("free09-cn-603", "free11-cn-720", "free11-ru-rc71", "free11-ru-rc1")
val oemProfileSdk = providers.gradleProperty("oemProfileSdk").orElse("")
if (oemFamily.isPresent && oemFamily.get().isNotEmpty()) {
    if (oemProfile.get().isEmpty()) {
        throw GradleException(
            "-PoemFamily selects an extra-oem slice but no -PoemProfile was given")
    }
}
if (oemProfile.isPresent && oemProfile.get().isNotEmpty() && oemProfileSdk.get().isEmpty()) {
    throw GradleException(
        "-PoemProfile selects the slice but no -PoemProfileSdk was given " +
            "(per-profile SDK is mandatory: free09=28, free11=30)")
}
if (oemProfileSdk.get().isNotEmpty() &&
    oemProfileSdk.get() !in listOf("17", "26", "28", "30", "33")) {
    throw GradleException("unknown oemProfileSdk '${oemProfileSdk.get()}'")
}
val robolectricPropsDir = layout.buildDirectory.dir("robolectric-extra-family-sdk")

/** Real OEM host process package per extra family (chain gate identity). */
val FAMILY_HOST_PACKAGE =
    mapOf(
        "phone" to "com.qinggan.bluetoothphone",
        "login" to "com.qinggan.app.login",
        "setting" to "com.qinggan.app.setting",
        // steering chain family (plan rows steering-media-app-switcher /
        // steering-media-session): the fabricated host process is the
        // KeyManagerService itself — both agents gate on its exact
        // package (SteeringKeyManagerProfile) and hook the TranslatorSink
        // translate contract inside it.
        "keys" to "com.qinggan.keymanager.service",
        "island" to "com.qinggan.app.islandapp",
        "launcher" to "com.qinggan.app.launcher",
        // drive-mode-visibility settings surface (plan row
        // vehicle-drive-mode-visibility): the drive preference screen lives
        // in the separate VehicleSetting OEM host process.
        "vehiclesetting" to "com.qinggan.app.vehiclesetting",
        // cluster-unsupported package fabrication (plan row quad
        // cluster-fullscreen-9/…/media-projection/…/tbt): these agents
        // verify the EXACT Pateo/Yandex host profile, so the fabricated
        // host process is the Pateo navigation app.
        "cluster" to "com.pateonavi.naviapp",
        // canbus chain family (plan rows
        // vehicle-drive-suspension-highway-lock / -observer): the
        // fabricated host process is the CanBusService OEM service
        // package — the highway agents gate on its exact loaded classes
        // and read the component owner through the service field.
        "canbus" to "com.qinggan.canbus.service",
        // audio rhythm chain family (plan row
        // vehicle-lighting-rhythm-external-media): the fabricated host
        // process is the AudioPolicy OEM service package; the rhythm
        // agent additionally gates on the :fft process suffix through
        // the process-name fixture — the real host runs the FFT service
        // in that named :fft child process.
        "audio" to "com.qinggan.audiopolicy.service",
        // yandex projected-navigation chain family (plan row
        // yandex-projected-navigation): the fabricated host process is the
        // Yandex Navigator package itself — the runtime probe gates on the
        // exact ru.yandex.yandexnavi process before resolving the Car App
        // validator contract.
        "yandex" to "ru.yandex.yandexnavi",
        // multidisplay allowlist chain family (plan row
        // display-app-transfer-three-finger): the fabricated host process
        // is the SystemService package itself — the contract gates on the
        // exact com.qinggan.systemservice process before hooking the
        // MultiDisplayImpl allowlist member.
        "systemservice" to "com.qinggan.systemservice",
        // climate lowered-layout chain family (plan row
        // climate-layout-lowered): the fabricated host process is the
        // VehicleAir OEM app itself — the agent gates on the exact
        // com.qinggan.app.vehicle package before hooking the
        // AirActivity/AirConditionFrontFragment lifecycle members.
        "vehicleair" to "com.qinggan.app.vehicle",
    )

android {
    namespace = "ru.voboost.oem.extra"
    compileSdk = 34

    defaultConfig {
        // Per-family host identity: the chain agents gate on the host
        // package/process name (e.g. PhoneBluetoothFullNumbersAgent requires
        // com.qinggan.bluetoothphone), so the selected family pins the
        // applicationId to its real OEM host process (Robolectric resolves
        // both getPackageName() and ActivityThread.currentProcessName() from
        // it). The namespace stays generic — resource prefixes don't matter
        // for these host slices.
        applicationId =
            if (oemFamily.get().isNotEmpty()) FAMILY_HOST_PACKAGE[oemFamily.get()]
                ?: "ru.voboost.oem.extra"
            else "ru.voboost.oem.extra"
        // androidx.fragment (the shared slice dependency) requires 21; the
        // per-fixture targetSdk facts (e.g. the A09 targetSdk17 passports)
        // stay pinned through the locked source manifests, not module SDK.
        minSdk = 21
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
        unitTests.all {
            val resultsSuffix = providers.gradleProperty("oemFamilyResultsSuffix").getOrElse("")
            if (resultsSuffix.isNotEmpty()) {
                it.binaryResultsDirectory.set(
                    layout.buildDirectory.dir("test-results/${it.name}$resultsSuffix"))
                it.reports.junitXml.outputLocation.set(
                    layout.buildDirectory.dir("test-results/${it.name}$resultsSuffix"))
            }
            it.systemProperty(
                "oemFamily", oemFamily.get())
            it.systemProperty(
                "oemProfile", oemProfile.get())
            it.systemProperty(
                "oemProfileSdk", oemProfileSdk.get())
            it.systemProperty(
                "oemInjectProjectDir",
                providers.gradleProperty("oemInjectProjectDir").getOrElse(""))
            it.systemProperty(
                "oemCargoOffline",
                if (project.gradle.startParameter.isOffline) "1" else "0")
        }
    }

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

    sourceSets {
        getByName("main") {
            java.srcDir(rootProject.file("stubs/test-support/src/main/java"))
        }
    }
}

if (oemFamily.get().isNotEmpty()) {
    if (oemProfile.get() !in knownProfiles) {
        if (oemProfile.isPresent && oemProfile.get().isNotEmpty() &&
            oemProfile.get() !in knownProfiles) {
            throw GradleException(
                "unknown oemProfile '${oemProfile.get()}' (known: $knownProfiles)")
        }
    }
    val familyDir = file("src/${oemFamily.get()}")
    if (!familyDir.isDirectory) {
        throw GradleException("unknown oemFamily '${oemFamily.get()}': $familyDir missing")
    }
    android {
        sourceSets {
            getByName("main") {
                if (oemProfile.get().isNotEmpty()) {
                    val profileDir = file("src/${oemFamily.get()}/${oemProfile.get()}")
                    if (!profileDir.isDirectory) {
                        throw GradleException(
                            "no slice for family '${oemFamily.get()}' profile " +
                                "'${oemProfile.get()}': $profileDir missing")
                    }
                    java.srcDir(file("src/${oemFamily.get()}/${oemProfile.get()}/java"))
                    res.srcDir(file("src/${oemFamily.get()}/${oemProfile.get()}/res"))
                }
            }
            // Family chain tests live per family (not per profile): each
            // family owns its own test package mirrors of the production
            // host packages, so equal FQCNs across families never collide.
            getByName("test") {
                java.srcDir(file("src/${oemFamily.get()}/test/java"))
            }
            if (oemProfileSdk.get().isNotEmpty()) {
                getByName("test") {
                    resources.srcDir(robolectricPropsDir)
                }
            }
        }
    }
}

if (oemProfileSdk.get().isNotEmpty()) {
    val genSdkProps = tasks.register("generateOemExtraFamilySdk") {
        outputs.dir(robolectricPropsDir.get())
        outputs.upToDateWhen { false }
        doLast {
            val out = robolectricPropsDir.get().asFile
            out.mkdirs()
            val scope =
                if (oemFamily.get().isNotEmpty()) "${oemFamily.get()}/${oemProfile.get()}"
                else "default"
            out.resolve("robolectric.properties").writeText(
                "# Generated per-family/profile SDK pin (review-tail C); scope=$scope\n" +
                    "sdk=${oemProfileSdk.get()}\n")
        }
    }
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
    implementation(project(":"))
    implementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("org.json:json:20240303")
    testImplementation("androidx.test:core:1.5.0")
    testImplementation(project(":"))
}
