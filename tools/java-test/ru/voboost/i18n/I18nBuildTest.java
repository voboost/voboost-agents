package ru.voboost.i18n;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.*;

class I18nBuildTest {
    Path work,source;
    JSONObject ledger;
    @BeforeEach void fixture()throws Exception{
        Path root=Paths.get(System.getProperty("i18n.projectDirectory")).resolve("build/i18n-tools-tests");Files.createDirectories(root);work=Files.createTempDirectory(root,"build-");source=work.resolve("source");Files.createDirectory(source);
        Files.writeString(source.resolve("strings.xml"),"<resources><string name=\"language\">Язык</string></resources>");
        Files.writeString(source.resolve("AndroidManifest.xml"),"<manifest xmlns:android=\""+I18nResources.ANDROID+"\" package=\"a.overlay\"><overlay android:targetPackage=\"a.target\" android:isStatic=\"false\"/><application android:hasCode=\"false\"/></manifest>");
        ledger=new JSONObject().put("schema",1).put("scope","complete-ui-owner").put("targetPackage","a.target").put("overlayPackage","a.overlay").put("russianResources",1).put("englishFallbackResources",0)
            .put("resources",new JSONArray().put(new JSONObject().put("resource","string/language").put("source","ru")))
            .put("compatibility",I18nBuild.compatibility(I18nResources.inventory(List.of(source.resolve("strings.xml"))),"a.target"))
            .put("expectedReadback",new JSONObject().put("language","Язык"));
    }
    @AfterEach void cleanup()throws Exception{I18nBuild.deleteOwnedTree(work);}
    void build()throws Exception{I18nResources.writeJson(source.resolve("completion-ledger.json"),ledger);I18nBuild.build(source,work.resolve("out"),work.resolve("compiler-must-not-run"),work.resolve("framework-must-not-open"));}
    @Test void explicitOwnersHaveDistinctSafeArtifactNamesBeforeCompilation(){
        assertEquals(List.of("resource-i18n-ru-setting-a9","resource-i18n-ru-setting-a11"),I18nBuild.profileNames(List.of(Path.of("inputs/setting-a9"),Path.of("other/setting-a11"))));
        assertThrows(IllegalArgumentException.class,()->I18nBuild.profileNames(List.of()));
        assertThrows(IllegalArgumentException.class,()->I18nBuild.profileNames(List.of(Path.of("first/setting-a9"),Path.of("second/setting-a9"))));
        assertThrows(IllegalArgumentException.class,()->I18nBuild.profileNames(List.of(Path.of("bad owner"))));
    }
    @Test void multiOwnerFailureDoesNotPublishIndexOrLeaveTemporaryFiles()throws Exception {
        Path output=work.resolve("owners");
        assertThrows(Exception.class,()->I18nBuild.buildAll(List.of(source),output,work.resolve("missing-compiler"),work.resolve("unused-framework")));
        try(var files=Files.list(output)){assertEquals(0,files.count());}
    }
    @Test void resourceOwnerOutputRejectsUnknownFilesAndForgedOldInventory()throws Exception {
        Path output=work.resolve("owners");Files.createDirectory(output);Files.writeString(output.resolve("foreign.txt"),"keep");
        assertThrows(IllegalArgumentException.class,()->I18nBuild.declaredOutputs(output));assertEquals("keep",Files.readString(output.resolve("foreign.txt")));
        Files.delete(output.resolve("foreign.txt"));
        JSONObject index=new JSONObject().put("schemaVersion",1).put("owner","i18n-ru").put("artifacts",new JSONArray().put(new JSONObject().put("apk","../foreign.apk").put("ledger","../foreign.json")));
        I18nResources.writeJson(output.resolve("resource-artifacts.json"),index);
        assertThrows(IllegalArgumentException.class,()->I18nBuild.declaredOutputs(output));
    }
    @Test void pairedLedgerIsCompactSortedEquivalentAndHasOneFinalNewline()throws Exception{
        JSONObject value=new JSONObject().put("z",new JSONArray().put("line one\nline two").put(42)).put("a",new JSONObject().put("text","Язык"));
        Path input=work.resolve("pretty.json"),output=work.resolve("paired.json");String pretty=value.toString(2)+"\n";Files.writeString(input,pretty);
        I18nBuild.writePairedLedger(input,output);String compact=Files.readString(output);
        assertTrue(value.similar(new JSONObject(compact)));assertEquals(1,compact.lines().count());assertTrue(compact.endsWith("\n"));assertFalse(compact.endsWith("\n\n"));assertTrue(compact.startsWith("{\"a\":"));assertTrue(compact.length()<pretty.length());assertEquals(pretty,Files.readString(input));
    }
    @Test void changedResourceProbeRejectedBeforeCompiler()throws Exception{
        ledger.getJSONObject("compatibility").getJSONArray("resources").getJSONObject(0).put("type","array");
        IllegalArgumentException failure=assertThrows(IllegalArgumentException.class,()->build());assertEquals("resource-compatibility-contract-mismatch",failure.getMessage());
    }
    @Test void forgedReadbackRejectedBeforeCompiler()throws Exception{
        ledger.getJSONObject("expectedReadback").put("language","forged");
        IllegalArgumentException failure=assertThrows(IllegalArgumentException.class,()->build());assertEquals("resource-readback-value-mismatch:language",failure.getMessage());
    }
    @Test void missingDeclaredResourceRejectedBeforeCompiler()throws Exception{
        ledger.getJSONArray("resources").getJSONObject(0).put("resource","string/missing");
        IllegalArgumentException failure=assertThrows(IllegalArgumentException.class,()->build());assertEquals("resource-completion-count-mismatch",failure.getMessage());
    }
    @Test void wrongOverlayTargetRejectedBeforeCompiler()throws Exception{
        String manifest=Files.readString(source.resolve("AndroidManifest.xml")).replace("targetPackage=\"a.target\"","targetPackage=\"other.target\"");Files.writeString(source.resolve("AndroidManifest.xml"),manifest);
        assertEquals("resource-manifest-target-mismatch",assertThrows(IllegalArgumentException.class,()->build()).getMessage());
    }
    @Test void missingOverlayRejectedBeforeCompiler()throws Exception{
        String manifest=Files.readString(source.resolve("AndroidManifest.xml")).replaceAll("<overlay[^>]*/>","");Files.writeString(source.resolve("AndroidManifest.xml"),manifest);
        assertEquals("resource-manifest-one-overlay-required",assertThrows(IllegalArgumentException.class,()->build()).getMessage());
    }
    @Test void duplicateOverlayRejectedBeforeCompiler()throws Exception{
        String manifest=Files.readString(source.resolve("AndroidManifest.xml")).replace("<application","<overlay android:targetPackage=\"a.target\" android:isStatic=\"false\"/><application");Files.writeString(source.resolve("AndroidManifest.xml"),manifest);
        assertEquals("resource-manifest-one-overlay-required",assertThrows(IllegalArgumentException.class,()->build()).getMessage());
    }
    @Test void staticOverlayRejectedBeforeCompiler()throws Exception{
        String manifest=Files.readString(source.resolve("AndroidManifest.xml")).replace("isStatic=\"false\"","isStatic=\"true\"");Files.writeString(source.resolve("AndroidManifest.xml"),manifest);
        assertEquals("resource-manifest-must-be-mutable",assertThrows(IllegalArgumentException.class,()->build()).getMessage());
    }
    @Test void formattedFalseAppliesToArrayItems()throws Exception{
        Path array=work.resolve("array.xml");Files.writeString(array,"<resources><array name=\"a\" formatted=\"false\"><item>%d</item></array></resources>");
        JSONObject row=I18nBuild.compatibility(I18nResources.inventory(List.of(array)),"a.target").getJSONArray("resources").getJSONObject(0);
        assertFalse(row.getBoolean("formatted"));assertFalse(row.getJSONArray("items").getJSONObject(0).getBoolean("formatted"));assertEquals(0,row.getJSONArray("items").getJSONObject(0).getJSONArray("format").length());
    }
}
