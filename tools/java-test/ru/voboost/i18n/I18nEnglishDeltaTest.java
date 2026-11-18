package ru.voboost.i18n;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class I18nEnglishDeltaTest {
    Path work;
    @BeforeEach void prepare() throws Exception {
        Path parent = Path.of(System.getProperty("i18n.projectDirectory")).resolve("build/i18n-tools-tests");
        Files.createDirectories(parent);
        work = Files.createTempDirectory(parent, "english-delta-");
    }
    @AfterEach void cleanup() throws Exception { I18nBuild.deleteOwnedTree(work); }
    SortedMap<String, Element> values(String xml) throws Exception {
        Path input = Files.createTempFile(work, "values-", ".xml");
        Files.writeString(input, "<resources>" + xml + "</resources>");
        return I18nResources.inventory(List.of(input));
    }

    @Test void nativeEnglishWordingIsExcludedEvenWhenTheDictionaryDiffers() throws Exception {
        var nativeValues = values("<string name=\"stock\">Stock wording</string><string name=\"missing\">中文</string>");
        var dictionary = values("<string name=\"stock\">Our wording</string><string name=\"missing\">English correction</string>");
        var delta = I18nEnglishDelta.select(nativeValues, dictionary, Set.of());
        assertEquals(Set.of("string/missing"), delta.replacements.keySet());
        assertEquals("English correction", delta.replacements.get("string/missing").getTextContent());
        assertEquals("Stock wording", nativeValues.get("string/stock").getTextContent());
        assertEquals(1, delta.preservedEnglish);
    }

    @Test void missingEnglishQualifierUsesDefaultAndLocalAliasesResolve() throws Exception {
        Path root = work.resolve("native");
        Files.createDirectories(root.resolve("values"));
        Files.writeString(root.resolve("values/strings.xml"), "<resources><string name=\"source\">中文</string><item type=\"string\" name=\"alias\">@string/source</item></resources>");
        var dictionary = values("<string name=\"alias\">English correction</string>");
        var delta = I18nEnglishDelta.select(I18nEnglishDelta.nativeEnglish(root), dictionary, Set.of());
        assertEquals(Set.of("string/alias"), delta.replacements.keySet());
        assertEquals("中文", delta.nativeValues.get("string/alias").getTextContent());
        assertEquals("alias", delta.replacements.get("string/alias").getAttribute("name"));
    }

    @Test void nativeEnglishQualifierTakesPrecedenceOverChineseDefault() throws Exception {
        Path root = work.resolve("native");
        Files.createDirectories(root.resolve("values"));
        Files.createDirectories(root.resolve("values-en"));
        Files.writeString(root.resolve("values/strings.xml"), "<resources><string name=\"label\">中文</string></resources>");
        Files.writeString(root.resolve("values-en/strings.xml"), "<resources><string name=\"label\">Native English</string></resources>");
        var delta = I18nEnglishDelta.select(I18nEnglishDelta.nativeEnglish(root), values("<string name=\"label\">Dictionary English</string>"), Set.of());
        assertTrue(delta.replacements.isEmpty());
        assertEquals(1, delta.preservedEnglish);
    }

    @Test void mixedArrayPreservesEnglishLeavesAndIgnoresUnusedDictionaryWording() throws Exception {
        var nativeValues = values("<array name=\"labels\"><item>Stock %1$s wording</item><item>中文 %1$s</item></array>");
        var dictionary = values("<array name=\"labels\"><item>Different %1$d wording</item><item>Correct %1$s</item></array>");
        var delta = I18nEnglishDelta.select(nativeValues, dictionary, Set.of());
        assertEquals(Set.of("array/labels"), delta.replacements.keySet());
        List<Element> items = I18nResources.children(delta.replacements.get("array/labels"));
        assertEquals("Stock %1$s wording", items.get(0).getTextContent());
        assertEquals("Correct %1$s", items.get(1).getTextContent());
        var unsafe = values("<array name=\"labels\"><item>unused</item><item>Wrong %1$d</item></array>");
        assertTrue(I18nEnglishDelta.select(nativeValues, unsafe, Set.of()).replacements.isEmpty());
    }

    @Test void englishPluralFormsPreserveTheNativeOtherAndIgnoreUnusedChineseCategories() throws Exception {
        var nativeValues = values("<plurals name=\"count\"><item quantity=\"one\">%d 项</item><item quantity=\"other\">%d stock items</item><item quantity=\"few\">中文</item></plurals>");
        var dictionary = values("<plurals name=\"count\"><item quantity=\"one\">%d item</item><item quantity=\"other\">%s different items</item></plurals>");
        var delta = I18nEnglishDelta.select(nativeValues, dictionary, Set.of());
        List<Element> forms = I18nResources.children(delta.replacements.get("plurals/count"));
        assertEquals("%d item", forms.get(0).getTextContent());
        assertEquals("%d stock items", forms.get(1).getTextContent());
        var unusedOnly = values("<plurals name=\"count\"><item quantity=\"one\">one item</item><item quantity=\"other\">items</item><item quantity=\"few\">中文</item></plurals>");
        assertTrue(I18nEnglishDelta.select(unusedOnly, dictionary, Set.of()).replacements.isEmpty());
    }

    @Test void unverifiedAliasAndQualifierDependenciesCannotProduceAnOverlay() throws Exception {
        var source = values("<string name=\"cycle\">@string/cycle</string><string name=\"external\">@android:string/unknown</string><string name=\"alias\">@string/source</string><string name=\"source\">中文</string>");
        var dictionary = values("<string name=\"cycle\">Cycle</string><string name=\"external\">External</string><string name=\"alias\">Correction</string>");
        var delta = I18nEnglishDelta.select(source, dictionary, Set.of("string/source"));
        assertTrue(delta.replacements.isEmpty());
        assertEquals("native-alias-cycle", delta.excluded.get("string/cycle"));
        assertEquals("native-external-alias-unverified", delta.excluded.get("string/external"));
        assertEquals("additional-native-qualifier-unverified", delta.excluded.get("string/alias"));
    }
}
