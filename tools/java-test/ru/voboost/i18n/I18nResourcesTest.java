package ru.voboost.i18n;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import org.junit.jupiter.api.*;
import org.w3c.dom.Element;

class I18nResourcesTest {
    Path work,base,en,ru;
    @BeforeEach void prepare() throws Exception {
        Path project=Paths.get(System.getProperty("i18n.projectDirectory"));
        Files.createDirectories(project.resolve("build/i18n-tools-tests"));
        work=Files.createTempDirectory(project.resolve("build/i18n-tools-tests"),"case-");
        base=xml("base","<string name=\"hello\">中文</string><string name=\"extra\">更多</string>");
        en=xml("en","<string name=\"hello\">Hello %1$s</string><string name=\"extra\">More</string>");
        ru=xml("ru","<string name=\"hello\">Привет %1$s</string>");
    }
    @AfterEach void cleanup() throws Exception { I18nBuild.deleteOwnedTree(work); }
    Path xml(String name,String contents)throws Exception{Path path=work.resolve(name+".xml");Files.writeString(path,"<resources>"+contents+"</resources>");return path;}
    Element element(String contents)throws Exception{return I18nResources.parse(contents).getDocumentElement();}
    JSONObject generate(Path out)throws Exception{return I18nResources.generate(List.of(base),List.of(en),List.of(ru),"a.target","a.overlay",out,null,null);}
    @Test void englishFillsMissingRussianWithoutChineseBase()throws Exception{
        JSONObject ledger=generate(work.resolve("out"));
        var values=I18nResources.inventory(List.of(work.resolve("out/res/values-ru/strings.xml")));
        assertEquals("More",values.get("string/extra").getTextContent());assertEquals("Привет %1$s",values.get("string/hello").getTextContent());
        assertEquals(1,ledger.getInt("russianResources"));assertEquals(1,ledger.getInt("englishFallbackResources"));
        assertFalse(Files.exists(work.resolve("out/res/values")));assertFalse(ledger.has("targetApkSha256"));
    }
    @Test void readbackComesFromChosenPlainValue()throws Exception{
        base=xml("base2","<string name=\"language\">语言</string>");en=xml("en2","<string name=\"language\">Language</string>");ru=xml("ru2","<string name=\"language\">Язык</string>");
        assertEquals("Язык",generate(work.resolve("out")).getJSONObject("expectedReadback").getString("language"));
    }
    @Test void subsetCannotClaimCompleteOwner()throws Exception{
        JSONObject value=I18nResources.generate(List.of(base),List.of(en),List.of(ru),"a.target","a.overlay",work.resolve("out"),Set.of("string/hello"),null);
        assertEquals("admission-subset",value.getString("scope"));
    }
    @Test void missingEnglishRejectedBeforeOutput()throws Exception{en=xml("empty","");assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));assertFalse(Files.exists(work.resolve("out")));}
    @Test void wrongPlaceholderTypeRejected()throws Exception{ru=xml("bad","<string name=\"hello\">%1$d</string>");assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));}
    @Test void wrongPlaceholderIndexRejected()throws Exception{ru=xml("bad","<string name=\"hello\">%2$s</string>");assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));}
    @Test void styledSpacingSurvivesSerialization()throws Exception{
        base=xml("b2","<string name=\"hello\">中文</string>");en=xml("e2","<string name=\"hello\"><b>One</b> <i>Two</i> %1$s</string>");ru=xml("r2","<string name=\"hello\"><b>Один</b> <i>Два</i> %1$s</string>");
        generate(work.resolve("out"));assertEquals("Один Два %1$s",I18nResources.inventory(List.of(work.resolve("out/res/values-ru/strings.xml"))).get("string/hello").getTextContent());
    }
    @Test void inheritedXliffNamespaceAndMixedTextSurvive()throws Exception{
        Path namespaced=work.resolve("namespace.xml");
        Files.writeString(namespaced,"<resources xmlns:xliff=\"urn:oasis:names:tc:xliff:document:1.2\"><string name=\"hello\">Hello <xliff:g id=\"person\">%1$s</xliff:g> !</string></resources>");
        var values=I18nResources.inventory(List.of(namespaced));
        Path out=work.resolve("roundtrip.xml");I18nResources.writeXml(out,values.values());
        assertEquals("Hello %1$s !",I18nResources.inventory(List.of(out)).get("string/hello").getTextContent());
    }
    @Test void outputNeverOverwritten()throws Exception{generate(work.resolve("out"));assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));}
    @Test void duplicateInputRejected()throws Exception{assertThrows(IllegalArgumentException.class,()->I18nResources.inventory(List.of(base,base)));}
    @Test void unknownRussianResourceRejected()throws Exception{ru=xml("unknown","<string name=\"unknown\">Нет</string>");assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));}
    @Test void manifestIsCodeFreeMutableVersioned()throws Exception{
        generate(work.resolve("out"));Element m=I18nResources.parse(work.resolve("out/AndroidManifest.xml")).getDocumentElement();
        assertEquals("1",m.getAttributeNS(I18nResources.ANDROID,"versionCode"));
        assertEquals("false",I18nResources.children(m).get(0).getAttributeNS(I18nResources.ANDROID,"isStatic"));
        assertEquals("false",I18nResources.children(m).get(1).getAttributeNS(I18nResources.ANDROID,"hasCode"));
    }
    @Test void pluralExtraQuantitiesUseEnglishOther()throws Exception{
        I18nResources.validate(element("<plurals><item quantity=\"one\">%d item</item><item quantity=\"other\">%d items</item></plurals>"),element("<plurals><item quantity=\"one\">%d штука</item><item quantity=\"few\">%d штуки</item><item quantity=\"many\">%d штук</item><item quantity=\"other\">%d</item></plurals>"),"plurals/items");
    }
    @Test void pluralDuplicateQuantityRejected()throws Exception{assertThrows(IllegalArgumentException.class,()->I18nResources.validate(element("<plurals><item quantity=\"other\">%d</item></plurals>"),element("<plurals><item quantity=\"other\">%d</item><item quantity=\"other\">%d</item></plurals>"),"plurals/a"));}
    @Test void arrayLengthRejected()throws Exception{assertThrows(IllegalArgumentException.class,()->I18nResources.validate(element("<array><item>1</item></array>"),element("<array/>"),"array/a"));}
    @Test void arrayPlaceholderTypeRejected()throws Exception{assertThrows(IllegalArgumentException.class,()->I18nResources.validate(element("<array><item>%1$s</item></array>"),element("<array><item>%1$d</item></array>"),"array/a"));}
    @Test void relativeFormatIndexIsPreserved()throws Exception{I18nResources.validate(element("<string>%1$s %&lt;s</string>"),element("<string>%1$s %1$s</string>"),"string/a");}
    @Test void relativeFormatNeedsPreviousArgument()throws Exception{assertThrows(IllegalArgumentException.class,()->I18nResources.placeholders(element("<string>%&lt;s</string>")));}
    @Test void formattedFalseLiteralPercentPreserved()throws Exception{I18nResources.validate(element("<string formatted=\"false\">%d</string>"),element("<string formatted=\"false\">100%</string>"),"string/a");}
    @Test void uncompletedReferenceRejected()throws Exception{en=xml("ref","<string name=\"hello\">@string/absent</string><string name=\"extra\">More</string>");ru=xml("none","");assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));assertFalse(Files.exists(work.resolve("out")));}
    @Test void cdataReferenceCannotEscapeCompletionClosure()throws Exception{
        en=xml("ref","<string name=\"hello\"><![CDATA[@string/missing]]></string><string name=\"extra\">More</string>");ru=xml("none","");
        assertThrows(IllegalArgumentException.class,()->generate(work.resolve("out")));assertFalse(Files.exists(work.resolve("out")));
    }
    @Test void formattedFalseArrayParentMakesItemPercentsLiteral()throws Exception{
        I18nResources.validate(element("<array formatted=\"false\"><item>%d</item></array>"),element("<array formatted=\"false\"><item>100%</item></array>"),"array/a");
    }
    @Test void camelCaseResourceAccepted()throws Exception{assertTrue(I18nResources.inventory(List.of(xml("camel","<string name=\"dialogCancel\">Cancel</string>"))).containsKey("string/dialogCancel"));}
    @Test void jadxGenericArrayRetained()throws Exception{assertTrue(I18nResources.inventory(List.of(xml("array","<array name=\"a\"><item>One</item></array>"))).containsKey("array/a"));}
    @Test void typedStringArrayUsesAndroidArrayKey()throws Exception{assertTrue(I18nResources.inventory(List.of(xml("array","<string-array name=\"a\"><item>One</item></string-array>"))).containsKey("array/a"));}
    @Test void nonTranslatableExcluded()throws Exception{assertTrue(I18nResources.inventory(List.of(xml("x","<string name=\"x\" translatable=\"false\">No</string>"))).isEmpty());}
    @Test void xmlExternalEntitiesRejected()throws Exception{Path hostile=work.resolve("hostile.xml");Files.writeString(hostile,"<!DOCTYPE resources [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><resources><string name=\"x\">&x;</string></resources>");assertThrows(Exception.class,()->I18nResources.inventory(List.of(hostile)));}
    @Test void manifestStoredWithoutPixelOrResourceChanges()throws Exception{
        Path zip=work.resolve("input.apk"),out=work.resolve("stored.apk");
        try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip))){z.putNextEntry(new ZipEntry("AndroidManifest.xml"));z.write(new byte[]{1,2,3});z.closeEntry();z.putNextEntry(new ZipEntry("resources.arsc"));z.write(new byte[]{4,5});z.closeEntry();}
        I18nBuild.storeManifest(zip,out);
        try(ZipFile z=new ZipFile(out.toFile())){assertEquals(ZipEntry.STORED,z.getEntry("AndroidManifest.xml").getMethod());assertArrayEquals(new byte[]{1,2,3},z.getInputStream(z.getEntry("AndroidManifest.xml")).readAllBytes());assertArrayEquals(new byte[]{4,5},z.getInputStream(z.getEntry("resources.arsc")).readAllBytes());}
    }
    @Test void generationIsDeterministic()throws Exception{
        generate(work.resolve("a"));generate(work.resolve("b"));for(String file:List.of("AndroidManifest.xml","ledger.json","res/values-ru/strings.xml"))assertArrayEquals(Files.readAllBytes(work.resolve("a/"+file)),Files.readAllBytes(work.resolve("b/"+file)));
    }
    @Test void actualDurableResourceCoverageIncludesArrays()throws Exception{
        Path source=Paths.get(System.getProperty("i18n.projectDirectory")).resolve("src/i18n/ru/setting-a9");JSONObject ledger=I18nResources.readJson(source.resolve("completion-ledger.json"));var resources=I18nResources.inventory(List.of(source.resolve("strings.xml")));
        assertEquals(1670,resources.size());assertTrue(resources.containsKey("array/weeks"));assertTrue(resources.containsKey("array/wifi_status"));assertFalse(resources.containsKey("array/anim_soundwave"));assertFalse(resources.containsKey("array/bluetooth_avrcp_version_values"));assertEquals(resources.size(),ledger.getInt("russianResources")+ledger.getInt("englishFallbackResources"));
    }
    @Test void actualWeekdaysSundayFirstAndPhoneRemainsPhone()throws Exception{
        var resources=I18nResources.inventory(List.of(Paths.get(System.getProperty("i18n.projectDirectory")).resolve("src/i18n/ru/setting-a9/strings.xml")));
        assertEquals("Sunday",I18nResources.children(resources.get("array/weeks")).get(0).getTextContent());assertEquals("Phone",I18nResources.children(resources.get("array/bottom_tabs")).get(4).getTextContent());
    }
    @Test void resourceTypeMismatchRejected()throws Exception{assertThrows(IllegalArgumentException.class,()->I18nResources.validate(element("<string>One</string>"),element("<array><item>Один</item></array>"),"string/a"));}
    @Test void canonicalJsonDeterministicAndUnicodeUnescaped() {assertEquals("{\"a\":\"Язык\",\"z\":1}",I18nResources.canonicalJson(new JSONObject().put("z",1).put("a","Язык")));}
}
