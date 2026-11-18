package ru.voboost.i18n;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import org.json.*;
import org.junit.jupiter.api.*;

class I18nOwnerInputsTest {
    Path work;
    @BeforeEach void setup() throws Exception {
        Path parent=Path.of(System.getProperty("i18n.projectDirectory")).resolve("build/i18n-tools-tests");
        Files.createDirectories(parent); work=Files.createTempDirectory(parent,"owner-inputs-");
        xml("values","<string name='base_only'>Navigate home</string><array name='weeks'><item>Sunday</item><item>Monday</item></array>");
        xml("values-en","<array name='weeks'><item>Неділя</item><item>Понеділок</item></array>");
        xml("values-ru","<string name='base_only'>Домой</string>");
    }
    void xml(String locale,String text)throws Exception {Path directory=work.resolve(locale);Files.createDirectories(directory);Files.writeString(directory.resolve("strings.xml"),"<resources>"+text+"</resources>");}
    @AfterEach void cleanup()throws Exception {I18nBuild.deleteOwnedTree(work);}
    @Test void wrongEnglishArrayIsReportedWithOriginalItemOrder()throws Exception {
        JSONObject result=I18nOwnerInputs.audit(work);
        assertEquals(1,result.getJSONArray("nonEnglishCandidates").length());
        JSONObject candidate=result.getJSONArray("nonEnglishCandidates").getJSONObject(0);
        assertEquals("array/weeks",candidate.getString("resource"));
        assertTrue(candidate.getString("english").indexOf("Неділя")<candidate.getString("english").indexOf("Понеділок"));
    }
    @Test void missingEnglishIsExplicitRatherThanSilentlyDropped()throws Exception {
        JSONObject result=I18nOwnerInputs.audit(work);
        assertEquals(2,result.getInt("baseResources"));
        assertEquals("string/base_only",result.getJSONArray("missingEnglish").getJSONObject(0).getString("resource"));
        assertEquals(1,result.getInt("russianResources"));
    }
    @Test void absentLocaleFailsClosed()throws Exception {Files.delete(work.resolve("values-en/strings.xml"));assertThrows(IllegalArgumentException.class,()->I18nOwnerInputs.audit(work));}
    @Test void duplicateResourceAcrossArraysAndStringsFailsClosed()throws Exception {
        Files.writeString(work.resolve("values/arrays.xml"),"<resources><array name='weeks'><item>Changed</item></array></resources>");
        assertThrows(IllegalArgumentException.class,()->I18nOwnerInputs.audit(work));
    }
    @Test void generatedA11PreservesOriginalAvrcpMachineValues()throws Exception {
        Path owner=Path.of(System.getProperty("i18n.projectDirectory")).resolve("src/i18n/ru/setting-a11");
        assertFalse(I18nResources.inventory(java.util.List.of(owner.resolve("strings.xml"))).containsKey("array/bluetooth_avrcp_version_values"));
        JSONObject ledger=I18nResources.readJson(owner.resolve("completion-ledger.json"));
        assertTrue(ledger.getJSONArray("preservedResources").toList().stream().anyMatch(row->row instanceof java.util.Map && "array/bluetooth_avrcp_version_values".equals(((java.util.Map<?,?>)row).get("resource"))));
    }
}
