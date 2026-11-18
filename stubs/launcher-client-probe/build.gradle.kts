plugins {
    id("com.android.application") version "8.7.3"
}
android {
    namespace = "ru.voboost.test.launcherclient"
    compileSdk = 34
    defaultConfig {
        applicationId = "ru.voboost.test.launcherclient"
        minSdk = 28
        targetSdk = 30
        versionCode = 1
        versionName = "1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}
repositories { google(); mavenCentral() }
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
}
android.testOptions.unitTests.isIncludeAndroidResources = true
