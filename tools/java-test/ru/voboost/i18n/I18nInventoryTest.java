package ru.voboost.i18n;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.*;

class I18nInventoryTest {
    Path work,b,en,ru,c;
    JSONObject policy;
    @BeforeEach void fixture()throws Exception{
        Path root=Paths.get(System.getProperty("i18n.projectDirectory")).resolve("build/i18n-tools-tests");Files.createDirectories(root);work=Files.createTempDirectory(root,"inventory-");
        b=xml("base","<array name=\"a\"><item>中文</item></array>");en=xml("en","<array name=\"a\"><item>Анімацію вимкнено</item></array>");ru=xml("ru","<array name=\"a\"><item>Анимация отключена</item></array>");c=xml("corrected","<array name=\"a\"><item>Animation off</item></array>");
        policy=new JSONObject().put("missingEnglish",new JSONObject()).put("englishCorrections",new JSONObject().put("array/a",new JSONObject().put("expectedSource",I18nResources.xml(I18nResources.inventory(List.of(en)).get("array/a")))));
    }
    @AfterEach void cleanup()throws Exception{I18nBuild.deleteOwnedTree(work);}
    Path xml(String name,String value)throws Exception{Path p=work.resolve(name+".xml");Files.writeString(p,"<resources>"+value+"</resources>");return p;}
    JSONObject build()throws Exception{return I18nInventory.build(List.of(b),List.of(en),List.of(en),List.of(ru),policy,List.of(c),work.resolve("out"));}
    @Test void mislabeledEnglishIsCorrectedByConcreteResource()throws Exception{JSONObject r=build();assertEquals(0,r.getInt("russianResources"));assertEquals(1,r.getInt("englishFallbackResources"));assertEquals("Animation off",I18nResources.children(I18nResources.inventory(List.of(work.resolve("out/english.xml"))).get("array/a")).get(0).getTextContent());}
    @Test void sourceSemanticDriftRejectedWithoutDigest()throws Exception{en=xml("changed","<array name=\"a\"><item>Different</item></array>");assertThrows(IllegalArgumentException.class,()->build());}
    @Test void correctionCannotChangeItemOrderContractLength()throws Exception{c=xml("long","<array name=\"a\"><item>One</item><item>Two</item></array>");assertThrows(IllegalArgumentException.class,()->build());}
    @Test void matchingEnglishMeaningAdmitsRussian()throws Exception{
        en=xml("english","<array name=\"a\"><item>Animation off</item></array>");policy.put("englishCorrections",new JSONObject());JSONObject value=I18nInventory.build(List.of(b),List.of(en),List.of(en),List.of(ru),policy,List.of(),work.resolve("out"));assertEquals(1,value.getInt("russianResources"));
    }
    @Test void concreteExcludedDonorKeepsTargetOrder()throws Exception{
        en=xml("english","<array name=\"a\"><item>Animation off</item></array>");policy.put("englishCorrections",new JSONObject()).put("russianExclusions",new JSONObject().put("array/a",new JSONObject().put("expectedSource",I18nResources.xml(I18nResources.inventory(List.of(ru)).get("array/a"))).put("reason","item-order-differs")));
        JSONObject value=I18nInventory.build(List.of(b),List.of(en),List.of(en),List.of(ru),policy,List.of(),work.resolve("out"));assertEquals(0,value.getInt("russianResources"));
    }    @Test void preservedRowsDoNotDependOnJSONObjectInsertionOrder()throws Exception{
        Path original=xml("preserved","<string name=\"Aa\">A</string><string name=\"BB\">B</string><string name=\"hello\">中文</string>");
        Path english=xml("ui","<string name=\"hello\">Hello</string>");
        var entries=I18nResources.inventory(List.of(original));JSONObject first=new JSONObject(),second=new JSONObject();
        for(String key:List.of("string/Aa","string/BB"))first.put(key,new JSONObject().put("kind","machine-grammar").put("expectedSource",I18nResources.xml(entries.get(key))));
        for(String key:List.of("string/BB","string/Aa"))second.put(key,first.get(key));
        JSONObject a=I18nInventory.build(List.of(original),List.of(english),List.of(english),List.of(),new JSONObject().put("missingEnglish",new JSONObject()).put("preserveResources",first),List.of(),work.resolve("a"));
        JSONObject b=I18nInventory.build(List.of(original),List.of(english),List.of(english),List.of(),new JSONObject().put("missingEnglish",new JSONObject()).put("preserveResources",second),List.of(),work.resolve("b"));
        assertEquals(I18nResources.canonicalJson(a),I18nResources.canonicalJson(b));
    }

}
