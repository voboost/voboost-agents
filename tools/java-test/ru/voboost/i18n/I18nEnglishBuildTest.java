package ru.voboost.i18n;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import org.junit.jupiter.api.*;

class I18nEnglishBuildTest {
    Path project,work,source;
    JSONObject ledger;
    @BeforeEach void prepare()throws Exception {
        project=Path.of(System.getProperty("i18n.projectDirectory"));Path temp=project.resolve("build/i18n-tools-tests");Files.createDirectories(temp);work=Files.createTempDirectory(temp,"english-");source=work.resolve("source");Files.createDirectory(source);
        Files.writeString(source.resolve("strings.xml"),"<resources><string name=\"language\">Язык</string><string name=\"greeting\">Привет %1$s</string><array name=\"levels\"><item>Низкий</item><item>Высокий</item></array></resources>");
        Files.writeString(source.resolve("english.xml"),"<resources><string name=\"language\">Language</string><string name=\"greeting\">Hello %1$s</string><array name=\"levels\"><item>Low</item><item>High</item></array></resources>");
        Files.writeString(source.resolve("AndroidManifest.xml"),"<manifest xmlns:android=\""+I18nResources.ANDROID+"\" package=\"a.overlay\"><overlay android:targetPackage=\"a.target\" android:isStatic=\"false\"/><application android:hasCode=\"false\"/></manifest>");
        var ru=I18nResources.inventory(List.of(source.resolve("strings.xml")));JSONArray rows=new JSONArray();for(String key:ru.keySet())rows.put(new JSONObject().put("resource",key).put("source","ru"));
        ledger=new JSONObject().put("schema",1).put("scope","complete-ui-owner").put("targetPackage","a.target").put("overlayPackage","a.overlay").put("russianResources",3).put("englishFallbackResources",0).put("resources",rows).put("expectedReadback",new JSONObject().put("language","Язык")).put("compatibility",I18nBuild.compatibility(ru,"a.target"));
        I18nResources.writeJson(source.resolve("completion-ledger.json"),ledger);I18nBuild.englishReadback(source);
        ledger=I18nResources.readJson(source.resolve("completion-ledger.json"));
        save();
        Path nativeRoot=work.resolve("native/res");Files.createDirectories(nativeRoot.resolve("values"));
        Files.writeString(nativeRoot.resolve("values/strings.xml"),"<resources><string name=\"language\">Stock Language</string><string name=\"greeting\">你好 %1$s</string><array name=\"levels\"><item>Stock low</item><item>高</item></array></resources>");
        I18nEnglishDelta.materialize(nativeRoot,source,compiler(),framework(),work.resolve("temporary"));
    }
    @AfterEach void cleanup()throws Exception{I18nBuild.deleteOwnedTree(work);}
    void save()throws Exception{I18nResources.writeJson(source.resolve("completion-ledger.json"),ledger);}
    Path compiler(){return project.getParent().resolve(".toolchains/android-sdk/build-tools/34.0.0/aapt2");}
    Path framework(){return project.getParent().resolve(".toolchains/android-sdk/platforms/android-34/android.jar");}
    String dump(Path apk)throws Exception{Process p=new ProcessBuilder(compiler().toString(),"dump","resources",apk.toString()).redirectErrorStream(true).start();String out=new String(p.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertEquals(0,p.waitFor(),out);return out;}
    static SortedMap<String,String> localized(String dump,String locale){
        SortedMap<String,String> result=new TreeMap<>();Matcher resources=Pattern.compile("(?ms)^    resource 0x[0-9a-f]+ ([^\\n]+)\\n(.*?)(?=^    resource |^  type |\\z)").matcher(dump);
        while(resources.find()){String body=resources.group(2);Matcher configs=Pattern.compile("(?ms)^      \\(([^)]*)\\) (.*?)(?=^      \\(|\\z)").matcher(body);while(configs.find())if(configs.group(1).equals(locale))assertNull(result.put(resources.group(1),configs.group(2).stripTrailing()));}
        return result;
    }
    @Test void compiledEnglishAndRussianPreserveRussianOnlyValues()throws Exception {
        Path baseline=work.resolve("baseline");Files.createDirectories(baseline.resolve("res/values-ru"));Files.copy(source.resolve("strings.xml"),baseline.resolve("res/values-ru/strings.xml"));Files.copy(source.resolve("AndroidManifest.xml"),baseline.resolve("AndroidManifest.xml"));
        String russianOnly=dump(I18nBuild.compile(baseline,compiler(),framework()));Path output=work.resolve("output");I18nBuild.build(source,output,compiler(),framework());String bilingual=dump(output.resolve("resource-i18n-ru-setting-a9.apk"));
        assertEquals(localized(russianOnly,"ru"),localized(bilingual,"ru"));assertEquals(3,localized(bilingual,"ru").size());
        assertEquals(Map.of(),localized(bilingual,"en"));
        Matcher configs=Pattern.compile("(?m)^      \\(([^)]*)\\)").matcher(bilingual);Set<String> locales=new TreeSet<>();while(configs.find())locales.add(configs.group(1));assertEquals(Set.of("ru"),locales);
    }
    @Test void independentEnglishContainsOnlyReviewedEnglishAndItsOwnIdentity()throws Exception {
        Path output=work.resolve("english-output");
        I18nEnglishBuild.build(source,output,compiler(),framework(),"resource-i18n-en-setting-a9");
        String english=dump(output.resolve("resource-i18n-en-setting-a9.apk"));
        JSONObject corrected=I18nCompiledReadback.read(compiler(),output.resolve("resource-i18n-en-setting-a9.apk"));
        assertEquals(Set.of("string/greeting","array/levels"),corrected.keySet());
        assertEquals("Hello %1$s",corrected.getString("string/greeting"));
        assertEquals(List.of("Stock low","High"),new JSONArray(corrected.getString("array/levels")).toList());
        assertFalse(corrected.has("string/language")); // Native English differs from our dictionary and stays untouched.
        assertEquals(Map.of(),localized(english,"ru"));
        Matcher configs=Pattern.compile("(?m)^      \\(([^)]*)\\)").matcher(english);Set<String> locales=new TreeSet<>();while(configs.find())locales.add(configs.group(1));assertEquals(Set.of("en"),locales);
        JSONObject paired=I18nResources.readJson(output.resolve("resource-i18n-en-setting-a9.json"));
        assertEquals("a.overlay.en",paired.getString("overlayPackage"));
        assertEquals("english-delta",paired.getString("scope"));
        assertEquals(0,paired.getInt("russianResources"));assertEquals(2,paired.getInt("englishFallbackResources"));
        assertTrue(paired.getJSONArray("preservedResources").isEmpty());
        assertEquals("你好 %1$s",paired.getJSONObject("nativeReadback").getString("string/greeting"));
        assertTrue(corrected.similar(paired.getJSONObject("expectedReadback")));
        assertEquals("Язык",I18nResources.readJson(source.resolve("completion-ledger.json")).getJSONObject("expectedReadback").getString("language"));
    }
    @Test void independentEnglishRejectsIncompleteInputBeforeCompiler()throws Exception {
        Files.delete(source.resolve("english.xml"));
        assertEquals("resource-English-input-required",assertThrows(IllegalArgumentException.class,()->I18nEnglishBuild.build(source,work.resolve("english-output"),work.resolve("compiler-must-not-run"),work.resolve("framework-must-not-open"),"resource-i18n-en-setting-a9")).getMessage());
    }
    @Test void independentEnglishRejectsForgedSourceContractAndReadbackBeforeCompiler()throws Exception {
        ledger.getJSONObject("compatibility").getJSONArray("resources").getJSONObject(0).put("type","string");save();
        assertEquals("resource-compatibility-contract-mismatch",assertThrows(IllegalArgumentException.class,()->I18nEnglishBuild.build(source,work.resolve("english-output"),work.resolve("compiler-must-not-run"),work.resolve("framework-must-not-open"),"resource-i18n-en-setting-a9")).getMessage());
        ledger.put("compatibility",I18nBuild.compatibility(I18nResources.inventory(List.of(source.resolve("strings.xml"))),"a.target"));
        save();
        JSONObject inputs=I18nResources.readJson(source.resolve("english-delta-ledger.json"));
        inputs.getJSONArray("deltaKeys").put("string/language");I18nResources.writeJson(source.resolve("english-delta-ledger.json"),inputs);
        assertEquals("english-delta-source-inventory",assertThrows(IllegalArgumentException.class,()->I18nEnglishBuild.build(source,work.resolve("english-output"),work.resolve("compiler-must-not-run"),work.resolve("framework-must-not-open"),"resource-i18n-en-setting-a9")).getMessage());
    }
    @Test void combinedIndexDeclaresIndependentPairsWithoutChangingRussianArtifacts()throws Exception {
        Path russian=work.resolve("russian"),english=work.resolve("english");
        I18nBuild.buildAll(List.of(source),russian,compiler(),framework());
        byte[] before=Files.readAllBytes(russian.resolve("resource-i18n-ru-source.apk"));
        I18nEnglishBuild.buildAll(List.of(source),russian,english,compiler(),framework());
        assertArrayEquals(before,Files.readAllBytes(russian.resolve("resource-i18n-ru-source.apk")));
        JSONObject index=I18nResources.readJson(english.resolve("resource-artifacts.json"));
        assertEquals(Set.of("schemaVersion","artifacts"),index.keySet());assertEquals(2,index.getInt("schemaVersion"));
        assertEquals(2,index.getJSONArray("artifacts").length());
        Set<String> owners=new HashSet<>();for(Object value:index.getJSONArray("artifacts"))owners.add(((JSONObject)value).getString("owner"));
        assertEquals(Set.of("i18n-ru","i18n-en"),owners);
        assertEquals(Set.of("string/greeting","array/levels"),localized(dump(english.resolve("resource-i18n-en-source.apk")),"en").keySet());
    }
    @Test void emptyDeltaPublishesNoDummyPairAndRemovesItsPreviousGeneratedOutput()throws Exception {
        Path russian=work.resolve("russian"),english=work.resolve("english");
        I18nBuild.buildAll(List.of(source),russian,compiler(),framework());
        I18nEnglishBuild.buildAll(List.of(source),russian,english,compiler(),framework());
        assertTrue(Files.isRegularFile(english.resolve("resource-i18n-en-source.apk")));
        JSONObject inputs=I18nResources.readJson(source.resolve("english-delta-ledger.json"));
        inputs.put("deltaKeys",new JSONArray()).put("nativeReadback",new JSONObject());
        I18nResources.writeJson(source.resolve("english-delta-ledger.json"),inputs);
        I18nEnglishBuild.buildAll(List.of(source),russian,english,compiler(),framework());
        assertFalse(Files.exists(english.resolve("resource-i18n-en-source.apk")));
        assertFalse(Files.exists(english.resolve("resource-i18n-en-source.json")));
        assertEquals(1,I18nResources.readJson(english.resolve("resource-artifacts.json")).getJSONArray("artifacts").length());
    }
    String rejected()throws Exception{return assertThrows(IllegalArgumentException.class,()->I18nBuild.build(source,work.resolve("out"),work.resolve("compiler-must-not-run"),work.resolve("framework-must-not-open"))).getMessage();}
    @Test void invalidEnglishRejectedBeforeCompiler()throws Exception {
        String original=Files.readString(source.resolve("english.xml"));Files.delete(source.resolve("english.xml"));assertEquals("resource-English-input-required",rejected());
        Files.writeString(source.resolve("english.xml"),original.replace("<string name=\"language\">Language</string>",""));assertEquals("resource-English-key-set-mismatch",rejected());
        Files.writeString(source.resolve("english.xml"),original.replace("</resources>","<string name=\"extra\">Extra</string></resources>"));assertEquals("resource-English-key-set-mismatch",rejected());
        Files.writeString(source.resolve("english.xml"),original.replace("Hello %1$s","Hello %1$d"));assertTrue(rejected().startsWith("placeholder-mismatch:"));
        Files.writeString(source.resolve("english.xml"),original.replace("<array name=\"levels\"><item>Low</item><item>High</item></array>","<string name=\"levels\">Low</string>"));assertEquals("resource-English-key-set-mismatch",rejected());
        Files.writeString(source.resolve("english.xml"),original.replace("<item>High</item>",""));assertTrue(rejected().startsWith("array-length-mismatch:"));
        Files.writeString(source.resolve("english.xml"),original.replace("<item>High</item>",""));assertTrue(rejected().startsWith("array-length-mismatch:"));
    }
    @Test void hiddenRowsRejectedBeforeCompiler()throws Exception {
        String english=Files.readString(source.resolve("english.xml"));
        Files.writeString(source.resolve("english.xml"),english.replace("</resources>","<string name=\"hidden\" translatable=\"false\">Hidden</string></resources>"));
        assertEquals("non-translatable-resource:hidden",rejected());
        Files.writeString(source.resolve("english.xml"),english.replace("</resources>","<integer name=\"hidden\">7</integer></resources>"));
        assertEquals("unsupported-resource-row:integer",rejected());
        Files.writeString(source.resolve("english.xml"),english);
        Files.writeString(source.resolve("strings.xml"),Files.readString(source.resolve("strings.xml")).replace("</resources>","<string name=\"hidden\" translatable=\"false\">Скрыто</string></resources>"));
        assertEquals("non-translatable-resource:hidden",rejected());
    }
    @Test void englishReadbackMaterializedOnceAndValidatedByBuild()throws Exception {
        JSONObject expected=new JSONObject().put("language","Language");
        assertTrue(expected.similar(ledger.getJSONObject("expectedEnglishReadback")));
        save();assertEquals("english-readback-already-exists",assertThrows(IllegalArgumentException.class,()->I18nBuild.englishReadback(source)).getMessage());
        Path output=work.resolve("output");I18nBuild.build(source,output,compiler(),framework());
        JSONObject paired=I18nResources.readJson(output.resolve("resource-i18n-ru-setting-a9.json"));
        assertEquals("Stock Language",paired.getJSONObject("expectedEnglishReadback").getString("language"));
    }
    @Test void invalidEnglishReadbackRejectedBeforeCompiler()throws Exception {
        ledger.getJSONObject("expectedEnglishReadback").put("language","Forged");save();
        assertEquals("english-readback-value-mismatch:language",rejected());
        ledger.put("expectedEnglishReadback",new JSONObject().put("unknown","Language"));save();
        assertEquals("english-readback-key-invalid:unknown",rejected());
        ledger.getJSONObject("expectedEnglishReadback").put("language",42);save();
        assertEquals("english-readback-value-invalid:language",rejected());
        ledger.remove("expectedEnglishReadback");save();
        assertEquals("english-readback-required",rejected());
    }
}
