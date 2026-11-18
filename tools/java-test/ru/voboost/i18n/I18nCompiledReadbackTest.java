package ru.voboost.i18n;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class I18nCompiledReadbackTest {
    Path project, work;
    @BeforeEach void prepare() throws Exception {
        project = Path.of(System.getProperty("i18n.projectDirectory"));
        Path parent = project.resolve("build/i18n-tools-tests");
        Files.createDirectories(parent);
        work = Files.createTempDirectory(parent, "compiled-readback-");
        Files.createDirectories(work.resolve("res/values-en"));
        Files.writeString(work.resolve("AndroidManifest.xml"), "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"a.overlay\"><overlay android:targetPackage=\"a.target\" android:isStatic=\"false\"/><application android:hasCode=\"false\"/></manifest>");
    }
    @AfterEach void cleanup() throws Exception { I18nBuild.deleteOwnedTree(work); }
    JSONObject compile(String values) throws Exception {
        Files.writeString(work.resolve("res/values-en/strings.xml"), "<resources>" + values + "</resources>");
        Path compiler = project.getParent().resolve(".toolchains/android-sdk/build-tools/34.0.0/aapt2");
        Path framework = project.getParent().resolve(".toolchains/android-sdk/platforms/android-34/android.jar");
        Path apk = I18nBuild.compile(work, compiler, framework);
        return I18nCompiledReadback.read(compiler, apk);
    }

    @Test void realCompilerResolvesEscapingAndTypedArraysForTheNativeBaseline() throws Exception {
        JSONObject decoded = compile("<string name=\"quoted\">\"Native  English\"</string><string name=\"line\">Line\\nnext</string><string name=\"quote_inside\">Use \\&quot;English\\&quot;</string><string name=\"path\">C:\\\\docs</string><string-array name=\"labels\"><item>Stock wording</item><item>中文 %1$s</item></string-array>");
        assertEquals(Set.of("string/quoted", "string/line", "string/quote_inside", "string/path", "array/labels"), decoded.keySet());
        assertEquals("Native  English", decoded.getString("string/quoted"));
        assertEquals("Line\nnext", decoded.getString("string/line"));
        assertEquals("Use \"English\"", decoded.getString("string/quote_inside"));
        assertEquals("C:\\docs", decoded.getString("string/path"));
        JSONArray items = new JSONArray(decoded.getString("array/labels"));
        assertEquals("Stock wording", items.getString(0));
        assertEquals("中文 %1$s", items.getString(1));
    }

    @Test void realCompilerPreservesEnglishPluralFormsInCanonicalReadback() throws Exception {
        JSONObject decoded = compile("<plurals name=\"count\"><item quantity=\"one\">%d item</item><item quantity=\"other\">%d stock items</item></plurals>");
        JSONObject quantities = new JSONObject(decoded.getString("plurals/count"));
        assertEquals(Set.of("one", "other"), quantities.keySet());
        assertEquals("%d item", quantities.getString("one"));
        assertEquals("%d stock items", quantities.getString("other"));
    }

    @Test void nonEnglishConfigurationsCannotBecomeANativeEnglishProof() {
        String dump = "    resource 0x7f010000 string/label\n      (ru) \"Example\"\n";
        assertEquals("compiled-readback-non-English-qualifier", assertThrows(IllegalArgumentException.class, () -> I18nCompiledReadback.parse(dump)).getMessage());
    }
}
