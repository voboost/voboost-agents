plugins {
    id("com.android.application")
}

android {
    namespace = "com.qinggan.systemservice"
    compileSdk = providers.gradleProperty("compile.sdk.version").orElse("34").get().toInt()

    defaultConfig {
        applicationId = "com.qinggan.systemservice"
        minSdk = 28
        targetSdk = 33
        versionCode = 1
        versionName = "1.0"

        ndk {
            abiFilters.addAll(listOf("arm64-v8a"))
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Single release build; debug variant disabled below.
            isDebuggable = (project.findProperty("debuggable")?.toString() == "true")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // Strip build-type suffix: systemservice.apk, not systemservice-release.apk
    applicationVariants.all {
        outputs.forEach { output ->
            val apk = output as com.android.build.gradle.api.ApkVariantOutput
            apk.outputFileName = apk.outputFileName.replace("-release", "")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Host-JVM Robolectric tests cover the Forced EV fixture contract:
    // enable/disable observer lifecycle, cold check, Electric-only apply,
    // provider query shape name=?/value, retry on early application
    // unavailability, and the observable 2 -> 5 result. Robolectric gives a real
    // ContentResolver/ContentProvider/Looper on the host JVM, which is exactly
    // what the ForcedEvAgent reflects on; androidTest would need a device.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java")
            manifest.srcFile("src/main/AndroidManifest.xml")
        }
        getByName("test") {
            java.srcDirs("src/test/java", "../test-support/src/main/java")
        }
    }
}

dependencies {
    // Forced EV fixture tests. Robolectric provides a real
    // ContentResolver/ContentProvider/ContentObserver/Looper on the host JVM.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("androidx.test:core:1.5.0")
    testImplementation(project(":"))
    // OEM widget shape stubs (BoldTextView/QGRadioGroup/CommonSwitch/...) for
    // host composition tests of the qinggan settings-panel materializer. The
    // canbus surface is EXCLUDED: this module owns its own com.qinggan.canbus
    // classes (VehicleState is an int-class here, an enum in the widget API
    // jar), and a duplicate would shadow the DFVehicleState value handles.
    testImplementation(
        files(
            tasks.register<Zip>("qingganWidgetsWithoutCanbus") {
                archiveFileName.set("qinggan-widgets-without-canbus.jar")
                destinationDirectory.set(layout.buildDirectory.dir("qingganWidgets"))
                dependsOn(rootProject.tasks.named("qingganWidgetsApiJar"))
                from(
                    zipTree(
                        rootProject.layout.projectDirectory.file(
                            "build/libs/voboost-agents-qinggan-widgets-api.jar"))
                )
                exclude("com/qinggan/canbus/**")
            }
                .map { it.outputs.files }
        )
    )
}

// Release-only: drop the debug variant entirely.
androidComponents {
    beforeVariants { variant ->
        variant.enable = variant.buildType != "debug"
    }
}

// No per-module Checkstyle script is applied here: the shared external scripts
// assume a module directly below the repository root and would resolve their
// relative paths incorrectly from stubs/systemservice. The Android check/build
// lifecycle still covers this fixture; Checkstyle ownership, if enabled, must
// be wired at the repository root. This does not affect the APK SDK, JVM,
// applicationId, process, signing, or output-name contracts above.
