package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * Source audit (host-only): the cross-agent seam must stay byte-equal to the
 * production persistence constants of the physical media-apps runtimes, so a
 * steering consumer (task 02) can never read a drifted owner/key pair.
 * Pattern: HomeCardMediaTitleWidthContractTest.
 */
class MediaAppsActiveSourceContractTest {

    @Test
    void seamMatchesProductionPersistenceConstantsExactly() throws Exception {
        String production = read("MediaAppsRuntimeBase.java");
        assertTrue(production.contains("SHARED_STATE_OWNER = \"media-apps\""));
        assertTrue(production.contains("SHARED_SELECTION_KEY = \"media-selected-package\""));

        String seam = read("MediaAppsActiveSource.java");
        assertTrue(seam.contains("String OWNER = \"media-apps\""));
        assertTrue(seam.contains("String KEY = \"media-selected-package\""));
        // The publish path must route through the same owner/key pair.
        assertTrue(seam.contains("backend.set(OWNER, KEY,"));
        assertTrue(seam.contains("backend.read(OWNER, KEY)"));
    }

    @Test
    void productionRuntimePersistsThroughTheSeamPair() throws Exception {
        String production = read("MediaAppsRuntimeBase.java");
        // MediaAppsRuntimeBase writes the exact same pair on a user click…
        assertTrue(production.contains("AgentState.set(SHARED_STATE_OWNER, SHARED_SELECTION_KEY"));
        // …and reads it back on every completed scan.
        assertTrue(production.contains("AgentState.get(SHARED_STATE_OWNER, SHARED_SELECTION_KEY)"));
        // The SelectionPolicy is the pure reconciler over the shared pair.
        String policy = read("MediaAppsSelectionPolicy.java");
        assertTrue(policy.contains("static MediaAppsAppCatalog.Entry reconcile("));
    }

    private static String read(String name) throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents/media/apps", name);
        if (!Files.isRegularFile(path)) path = Paths.get("agents").resolve(path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
