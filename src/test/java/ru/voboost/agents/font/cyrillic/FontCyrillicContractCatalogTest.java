package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentContractDefinition.BindingKind;
import ru.voboost.agents.AgentContractDefinition.NamePolicy;

class FontCyrillicContractCatalogTest {
    @Test
    void generatedCatalogCarriesOnlyRuntimeCapabilities() throws Exception {
        AgentContractCatalog catalog = FontCyrillicContracts.catalog();
        assertEquals("font-cyrillic", catalog.feature());
        assertEquals(1, catalog.contracts().size());
        assertEquals("system-semibold-runtime-v1", catalog.contracts().get(0).id());
        assertEquals(5, catalog.contracts().get(0).bindings().size());
        assertEquals(
                BindingKind.METHOD,
                catalog.contracts().get(0).bindings().get("resources-get-font").kind);
        assertEquals(
                BindingKind.METHOD,
                catalog.contracts().get(0).bindings().get("typed-array-get-font").kind);
        assertEquals(
                BindingKind.METHOD,
                catalog.contracts().get(0).bindings().get("typed-array-get-resource-id").kind);
        assertEquals(
                BindingKind.METHOD,
                catalog.contracts().get(0).bindings().get("typed-array-get-resources").kind);
        Path source =
                Paths.get(
                        "src/main/java/ru/voboost/agents/font/cyrillic/FontCyrillicContracts.json");
        if (!Files.isRegularFile(source)) source = Paths.get("agents").resolve(source);
        String json = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
        assertFalse(json.contains("binaryPatches"));
        assertFalse(json.contains("operations"));
        assertFalse(json.contains("sha256"));
        assertEquals(1_644_272, FontCyrillicPatchPlan.generated().inputBytes());
        assertEquals(
                "305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000",
                FontCyrillicPatchPlan.generated().inputSha256());
        assertEquals(
                "e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777",
                FontCyrillicPatchPlan.generated().outputSha256());
        assertEquals(53, FontCyrillicPatchPlan.generated().operations().size());
        assertTrue(FontCyrillicPatchPlan.generated().requiresSfntChecksum());
    }

    @Test
    void publicFrameworkHooksAndOptionalExactOemGetterAreTypedSeparately() {
        AgentContractCatalog catalog = FontCyrillicContracts.catalog();
        ru.voboost.agents.AgentContractDefinition.BindingDefinition resources =
                catalog.contracts().get(0).bindings().get("resources-get-font");
        assertEquals(NamePolicy.EXACT, resources.selector.namePolicy);
        assertEquals("getFont", resources.selector.name);
        assertEquals("(I)Landroid/graphics/Typeface;", resources.selector.descriptor);

        ru.voboost.agents.AgentContractDefinition.BindingDefinition asset =
                catalog.contracts().get(0).bindings().get("assets-create-font");
        assertEquals(BindingKind.STATIC_METHOD, asset.kind);
        assertEquals("createFromAsset", asset.selector.name);
        assertEquals(
                "(Landroid/content/res/AssetManager;Ljava/lang/String;)Landroid/graphics/Typeface;",
                asset.selector.descriptor);

        AgentContractCatalog optional = FontCyrillicOptionalOemContracts.catalog();
        assertEquals("font-cyrillic-oem-guard", optional.feature());
        assertEquals(1, optional.contracts().size());
        assertEquals("pateo-bold-text-view-v1", optional.contracts().get(0).id());
        ru.voboost.agents.AgentContractDefinition.BindingDefinition getter =
                optional.contracts().get(0).bindings().get("oem-typeface-getter");
        assertEquals(NamePolicy.EXACT, getter.selector.namePolicy);
        assertEquals("getTypeface", getter.selector.name);
        assertEquals(
                "(Landroid/content/Context;I)Landroid/graphics/Typeface;",
                getter.selector.descriptor);
    }
}
