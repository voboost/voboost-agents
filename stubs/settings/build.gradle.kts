plugins {
    id("com.android.application")
}

val generatedFontFixtureResources = layout.buildDirectory.dir("generated/font-fixture/res")
// Exact OEM integration is opt-in; default APK fixtures contain only original synthetic fonts.
val fontFixtureDirectory = providers.gradleProperty("oemFontFixturesDir")
    .map { rootProject.file(it) }
    .getOrElse(rootProject.file("src/test/resources/font/cyrillic"))
val validateFontFixtureInputs = tasks.register("validateFontFixtureInputs") {
    val names = listOf("regular-defective.ttf", "regular-corrected.ttf",
        "semibold-defective.ttf", "semibold-corrected.ttf")
    inputs.files(names.map { fontFixtureDirectory.resolve(it) })
    doLast {
        names.forEach { name ->
            check(fontFixtureDirectory.resolve(name).isFile) { "Missing font fixture: $name" }
        }
    }
}
val prepareFontFixtureResources =
    tasks.register<Copy>("prepareFontFixtureResources") {
        dependsOn(validateFontFixtureInputs)
        from(fontFixtureDirectory.resolve("semibold-defective.ttf"))
        into(generatedFontFixtureResources.map { it.dir("raw") })
        rename { "semibold_defective.ttf" }
    }

val generatedFontFixtureAssets = layout.buildDirectory.dir("generated/font-fixture/assets")
val prepareFontFixtureAssets = tasks.register<Copy>("prepareFontFixtureAssets") {
    dependsOn(validateFontFixtureInputs)
    from(fontFixtureDirectory.resolve("regular-defective.ttf"))
    into(generatedFontFixtureAssets.map { it.dir("font") })
    rename { "regular.ttf" }
}

android {
    namespace = "com.qinggan.app.setting"
    compileSdk = providers.gradleProperty("compile.sdk.version").orElse("34").get().toInt()

    defaultConfig {
        applicationId = "com.qinggan.app.setting"
        minSdk = 28
        targetSdk = 33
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
    }

    sourceSets.getByName("test").java.srcDir("../test-support/src/main/java")
    sourceSets.getByName("main").res.srcDir(generatedFontFixtureResources)
    sourceSets.getByName("main").assets.srcDir(generatedFontFixtureAssets)
}

// A drifted-but-VALID SFNT fixture for the real-resolution fail-closed
// leaf (FontCyrillicAndroidCallbackTest.driftedValidRawFontResolvesToStock:
// unknown-but-valid bytes through the REAL Resources.openRawResource path).
// Derived deterministically from the selected input font: one hmtx
// byte moved, both publication words (the hmtx directory checksum and the
// whole-file head.checkSumAdjustment) recalculated — the same drift the
// FontCyrillicFixtureCommitmentTest oracle derives in-test. Not an
// independent asset: it must stay allowlist-unknown (SHA differs from both
// production OEM pins).
val generateDriftedFontFixture =
    tasks.register("generateDriftedFontFixture") {
        dependsOn(validateFontFixtureInputs)
        val source = fontFixtureDirectory.resolve("semibold-defective.ttf")
        val output = file(generatedFontFixtureResources.map { it.dir("raw") })
        inputs.file(source)
        outputs.file(output.resolve("drifted_valid.ttf"))
        outputs.file(
            file(generatedFontFixtureResources.map { it.dir("raw-ru") }).resolve("semibold_defective.ttf"))
        doLast {
            val font = source.readBytes()
            // hmtx table record: 12-byte sfnt header + 16 bytes per record.
            val tableCount = ((font[4].toInt() and 0xff) shl 8) or (font[5].toInt() and 0xff)
            var hmtxOffset = -1
            var hmtxLength = -1
            var hmtxChecksumOffset = -1
            var headOffset = -1
            for (i in 0 until tableCount) {
                val record = 12 + i * 16
                val tag = String(font, record, 4, Charsets.US_ASCII)
                val off = readU32(font, record + 8)
                val len = readU32(font, record + 12)
                if (tag == "hmtx") {
                    hmtxOffset = off.toInt(); hmtxLength = len.toInt(); hmtxChecksumOffset = record + 4
                }
                if (tag == "head") headOffset = off.toInt()
            }
            check(hmtxOffset >= 0 && headOffset >= 0) { "sfnt tables not found" }
            // First glyph's advance: move one byte.
            font[hmtxOffset + 4] = (font[hmtxOffset + 4].toInt() xor 0x01).toByte()
            // hmtx directory checksum word (head's own checksum untouched: it is
            // computed with checkSumAdjustment zeroed and the head bytes did
            // not change).
            writeU32(font, hmtxChecksumOffset, tableChecksum(font, hmtxOffset, hmtxLength))
            // Whole-file adjustment so that sum-of-words == 0xB1B0AFBA.
            writeU32(font, headOffset + 8, (0xb1b0afbaL - fileSumAdjustmentZeroed(font)) and 0xffffffffL)
            output.mkdirs()
            File(output, "drifted_valid.ttf").writeBytes(font)

            // review-069 R5 second valid input: a DIFFERENT but equally
            // valid drift of the same source font (a different hmtx byte
            // moved), shipped under raw-ru/ for the semibold_defective id
            // so the SAME resource id resolves to different bytes once the
            // locale qualifier changes. Must stay allowlist-unknown (SHA
            // differs from both production OEM pins). With external OEM
            // inputs the default bytes resolve fixed and the ru-qualified
            // drift resolves stock; default synthetic inputs both resolve stock.
            val alt = source.readBytes()
            alt[hmtxOffset + 5] = (alt[hmtxOffset + 5].toInt() xor 0x02).toByte()
            writeU32(alt, hmtxChecksumOffset, tableChecksum(alt, hmtxOffset, hmtxLength))
            writeU32(alt, headOffset + 8, (0xb1b0afbaL - fileSumAdjustmentZeroed(alt)) and 0xffffffffL)
            val altDir = file(generatedFontFixtureResources.map { it.dir("raw-ru") })
            altDir.mkdirs()
            File(altDir, "semibold_defective.ttf").writeBytes(alt)
        }
    }

fun readU32(b: ByteArray, at: Int): Long {
    return ((b[at].toLong() and 0xff) shl 24) or ((b[at + 1].toLong() and 0xff) shl 16) or
        ((b[at + 2].toLong() and 0xff) shl 8) or (b[at + 3].toLong() and 0xff)
}

fun writeU32(b: ByteArray, at: Int, value: Long) {
    b[at] = ((value shr 24) and 0xff).toByte()
    b[at + 1] = ((value shr 16) and 0xff).toByte()
    b[at + 2] = ((value shr 8) and 0xff).toByte()
    b[at + 3] = (value and 0xff).toByte()
}

/** SFNT table checksum: 4-byte-word wrapping sum over the padded table. */
fun tableChecksum(b: ByteArray, offset: Int, length: Int): Long {
    var sum = 0L
    val padded = (length + 3) and 3.inv()
    var cursor = 0
    while (cursor < padded) {
        var word = 0L
        for (i in 0 until 4) {
            word = (word shl 8) or (if (cursor + i < length) b[offset + cursor + i].toLong() and 0xff else 0L)
        }
        sum = (sum + word) and 0xffffffffL
        cursor += 4
    }
    return sum
}

/** Whole-file 4-byte-word sum with head.checkSumAdjustment zeroed. */
fun fileSumAdjustmentZeroed(font: ByteArray): Long {
    val tableCount = ((font[4].toInt() and 0xff) shl 8) or (font[5].toInt() and 0xff)
    var headData = -1
    for (i in 0 until tableCount) {
        val record = 12 + i * 16
        if (String(font, record, 4, Charsets.US_ASCII) == "head") headData = readU32(font, record + 8).toInt()
    }
    check(headData >= 0)
    var sum = 0L
    var cursor = 0
    val n = font.size
    while (cursor < n) {
        if (cursor != headData + 8) {
            var word = 0L
            for (i in 0 until 4) {
                if (cursor + i < n) word = (word shl 8) or (font[cursor + i].toLong() and 0xff)
                else word = word shl 8
            }
            sum = (sum + word) and 0xffffffffL
        }
        cursor += 4
    }
    return sum
}

tasks.named("preBuild").configure {
    dependsOn(prepareFontFixtureResources)
    dependsOn(prepareFontFixtureAssets)
    dependsOn(generateDriftedFontFixture)
}

dependencies {
    implementation("androidx.fragment:fragment:1.8.5")
    testImplementation(project(":"))
    // Robolectric regressions over the family executor widgets (Radio rows,
    // BoldButton actions) run against the same OEM widget-api classes the
    // root test source set already puts on its runtime classpath.
    val qingganWidgetsApiJar =
        rootProject.tasks.named<Jar>("qingganWidgetsApiJar").flatMap { it.archiveFile }
    compileOnly(files(qingganWidgetsApiJar))
    // The API-only ItemSwitcherView is empty. Use the real-shape application fixture
    // for measured layout tests while retaining the other compile-only OEM symbols.
    val measuredWidgetApi = tasks.register<Jar>("measuredWidgetApi") {
        dependsOn(qingganWidgetsApiJar)
        archiveFileName.set("measured-widget-api.jar")
        inputs.property("applicationFixtureClasses", listOf(
            "com/qinggan/app/setting/widget/rc4/ItemSwitcherView.class",
            "com/pateo/material/widgets/QGRadioGroup.class",
            "com/qinggan/setting/netlib/widget/TitleSwitcherView.class"))
        from(qingganWidgetsApiJar.map { zipTree(it) }) {
            exclude("com/qinggan/app/setting/widget/rc4/ItemSwitcherView.class")
            exclude("com/pateo/material/widgets/QGRadioGroup.class")
            exclude("com/qinggan/setting/netlib/widget/TitleSwitcherView.class")
        }
    }
    testImplementation(files(measuredWidgetApi.flatMap { it.archiveFile }))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("androidx.test:core:1.5.0")
}

androidComponents {
    beforeVariants { variant ->
        variant.enable = variant.buildType == "release"
    }
}
