package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.vehicle.drive.forcedev.VehicleDriveForcedEvContracts;

class AgentContractGeneratedCatalogTest {
    private static final Path SOURCE =
            Paths.get(
                    "src/main/java/ru/voboost/agents/vehicle/drive/forcedev/"
                            + "VehicleDriveForcedEvContracts.json");

    @Test
    void generatedTypedCatalogCarriesSchemaIdsAndExactSourceDigest() throws Exception {
        AgentContractCatalog catalog = VehicleDriveForcedEvContracts.catalog();
        assertEquals(1, catalog.schemaVersion());
        assertEquals("vehicle-drive-forced-ev", catalog.feature());
        assertEquals(4, catalog.contracts().size());
        assertEquals("free-ui-intent-v1", catalog.contracts().get(0).id());
        assertEquals("dreamer-ui-intent-v1", catalog.contracts().get(1).id());
        assertEquals("free-launcher-intent", catalog.contracts().get(2).id());
        assertEquals("canbus-command-v1", catalog.contracts().get(3).id());
        assertEquals(
                hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(SOURCE))),
                VehicleDriveForcedEvContracts.SOURCE_SHA256);
        assertEquals(VehicleDriveForcedEvContracts.SOURCE_SHA256, catalog.sourceSha256());
        assertEquals(
                java.util.Arrays.asList(
                        "free-ui-intent-v1",
                        "dreamer-ui-intent-v1",
                        "free-launcher-intent",
                        "canbus-command-v1"),
                VehicleDriveForcedEvContracts.contractIds());
        org.junit.jupiter.api.Assertions.assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        VehicleDriveForcedEvContracts.contractIds().set(0, "changed");
                    }
                });
        org.junit.jupiter.api.Assertions.assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        catalog.contracts().clear();
                    }
                });
    }

    @Test
    void runtimeContractPathContainsNoJsonParserOrSourceByteLoader() throws Exception {
        Path runtime = Paths.get("src/main/java/ru/voboost/agents");
        StringBuilder contractSources = new StringBuilder();
        Stream<Path> paths = Files.walk(runtime);
        try {
            Iterator<Path> iterator = paths.sorted().iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (path.getFileName().toString().startsWith("AgentContract")
                        && path.toString().endsWith(".java")) {
                    contractSources.append(new String(Files.readAllBytes(path), "UTF-8"));
                }
            }
        } finally {
            paths.close();
        }
        String source = contractSources.toString();
        assertFalse(source.contains("org.json"));
        assertFalse(source.contains("JSONObject"));
        assertFalse(source.contains("ContractBytes"));
        assertFalse(source.contains("AgentContractLoader"));
    }

    @Test
    void buildCompilerDeclaresStrictDuplicateShapeBoundAndReferenceChecks() throws Exception {
        String build = new String(Files.readAllBytes(Paths.get("build.gradle.kts")), "UTF-8");
        for (String token :
                new String[] {
                    "rejectDuplicateKeys(raw)",
                    "Duplicate JSON key",
                    "Unknown or missing keys",
                    "Match depth out of bounds",
                    "Match node count out of bounds",
                    "Invalid method descriptor",
                    "Unknown semantic read",
                    "Verification semantic/read mismatch",
                    "Duplicate allowed value"
                }) {
            assertTrue(build.contains(token), token);
        }
    }

    @Test
    void authoredJsonIsBuildInputOnlyAndAbsentFromGeneratedPayloadTrees() throws Exception {
        String build = new String(Files.readAllBytes(Paths.get("build.gradle.kts")), "UTF-8");
        assertTrue(build.contains("include(\"**/*Contracts.json\")"));
        assertTrue(build.contains("sourceDirectory.set("));
        assertTrue(build.contains("generated/sources/agentContractCatalog"));
        assertFalse(build.contains("VehicleDriveForcedEvContractBytes"));
        String compiler =
                build.substring(
                        build.indexOf("abstract class GenerateAgentContractCatalogTask"),
                        build.indexOf("abstract class GenerateAgentRegistryTask"));
        assertFalse(compiler.contains("Base64"));
        assertFalse(compiler.contains("bytes()"));

        for (String tree :
                new String[] {
                    "build/agents-dex", "build/generated", "build/resources", "build/libs"
                }) {
            Path root = Paths.get(tree);
            if (!Files.exists(root)) continue;
            Stream<Path> outputs = Files.walk(root);
            try {
                Iterator<Path> iterator = outputs.iterator();
                while (iterator.hasNext()) {
                    Path output = iterator.next();
                    assertFalse(
                            output.getFileName().toString().endsWith("Contracts.json"),
                            output.toString());
                }
            } finally {
                outputs.close();
            }
        }
    }

    @Test
    void buildCompilerRejectsCrossFileCatalogAndFeatureAmbiguity() throws Exception {
        String build = new String(Files.readAllBytes(Paths.get("build.gradle.kts")), "UTF-8");
        assertTrue(build.contains("Duplicate generated contract catalog"));
        assertTrue(build.contains("Duplicate agent contract feature"));
        assertTrue(build.contains("sources.isNotEmpty()"));
        assertTrue(build.contains("sources.forEach { source ->"));
    }

    @Test
    void bindingDefinitionsHaveASeparateStrict128EntryBound() throws Exception {
        String build = new String(Files.readAllBytes(Paths.get("build.gradle.kts")), "UTF-8");
        assertTrue(
                build.contains("bindingDefinitions(contract[\"bindings\"], \"$path.bindings\")"));
        assertTrue(build.contains("map.size <= 128"));
        assertTrue(build.contains("expectInvalid(\"binding-count-bound\")"));
        assertTrue(build.contains("(0..128).associate"));
        assertTrue(build.contains("max: Int = 24"));
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format("%02x", value & 0xff));
        return result.toString();
    }
}
