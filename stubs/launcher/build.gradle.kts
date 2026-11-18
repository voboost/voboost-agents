plugins {
    id("com.android.application")
}

android {
    namespace = "com.qinggan.app.launcher"
    compileSdk = providers.gradleProperty("compile.sdk.version").orElse("34").get().toInt()

    defaultConfig {
        applicationId = "com.qinggan.app.launcher"
        minSdk = 28
        targetSdk = 33
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "capability"
    productFlavors {
        create("base") {
            dimension = "capability"
            buildConfigField("String", "CAPABILITY_MODE", "\"base\"")
        }
        create("complete") {
            dimension = "capability"
            buildConfigField("String", "CAPABILITY_MODE", "\"complete\"")
        }
        create("partial") {
            dimension = "capability"
            buildConfigField("String", "CAPABILITY_MODE", "\"partial\"")
        }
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
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java")
            manifest.srcFile("src/main/AndroidManifest.xml")
        }
        getByName("base") {
            java.srcDirs("src/base/java")
        }
        getByName("complete") {
            java.srcDirs("src/quick/java", "src/complete/java")
        }
        getByName("partial") {
            java.srcDirs("src/quick/java", "src/partial/java")
        }
        getByName("test") {
            java.srcDirs("src/test/java", "../test-support/src/main/java")
        }
    }
}

dependencies {
    testImplementation(project(":"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("androidx.test:core:1.5.0")
}

androidComponents {
    beforeVariants { variant ->
        variant.enable = variant.buildType == "release"
    }
}
