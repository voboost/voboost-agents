package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Retained-evidence checks shared by the IME identity slice suites.
 *
 * The raw stage dex dumps and diffs the parity claims were proven on are OEM
 * evidence and are not retained in this repository; the slice manifests
 * carry their measured records ({@code stage}, {@code artifact},
 * {@code bytes}, {@code lines}) instead. A manifest pointing nowhere is not
 * evidence: every checkout path a manifest cites must resolve and no
 * citation may point into the raw-evidence tree. The profile a fixture pins
 * must be a confirmed profile of the retained OEM matrix
 * ({@code stubs/oem-evidence/test-matrix.json}) at the suite SDK, with
 * every leaf of the suite bound as required offline acceptance for it.
 */
final class KeyboardRuImeSliceEvidence {

    /** The retained OEM matrix (relative to the checkout root). */
    static final String MATRIX_REL = "stubs/oem-evidence/test-matrix.json";

    /** The raw OEM dex-dump tree is not retained: a manifest must not cite it. */
    private static final String RAW_EVIDENCE_PREFIX = "stubs/oem-evidence/ime/";

    /** Manifest values that name a checkout file start with this prefix. */
    private static final String CHECKOUT_PATH_PREFIX = "stubs/";

    private KeyboardRuImeSliceEvidence() {}

    static JSONObject read(String root, String relative) throws Exception {
        return new JSONObject(
                new String(
                        Files.readAllBytes(Paths.get(root, relative)),
                        StandardCharsets.UTF_8));
    }

    /**
     * Every path-valued string in the manifest resolves in this checkout and
     * none cites the raw OEM evidence tree.
     */
    static void assertCitationsResolve(JSONObject manifest, String root) throws JSONException {
        List<String> problems = new ArrayList<>();
        collectCitationProblems(manifest, "", root, problems);
        assertTrue(
                "manifest citations must resolve in this checkout: " + problems,
                problems.isEmpty());
    }

    private static void collectCitationProblems(
            Object node, String at, String root, List<String> problems)
            throws JSONException {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                collectCitationProblems(object.get(key), at + "." + key, root, problems);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                collectCitationProblems(array.get(i), at + "[" + i + "]", root, problems);
            }
        } else if (node instanceof String) {
            String value = (String) node;
            if (value.startsWith(RAW_EVIDENCE_PREFIX)) {
                problems.add(at + " cites the raw OEM evidence tree, which is not"
                        + " retained: " + value);
            } else if (value.startsWith(CHECKOUT_PATH_PREFIX)
                    && !Files.exists(Paths.get(root, value))) {
                problems.add(at + " -> missing " + value);
            }
        }
    }

    /** The manifest carries the measured record of one raw stage artifact. */
    static void assertRecord(
            JSONObject record, String stage, String artifact, int lines)
            throws JSONException {
        assertEquals(stage, record.getString("stage"));
        assertEquals(artifact, record.getString("artifact"));
        assertEquals(lines, record.getInt("lines"));
    }

    static JSONObject matrixProfile(JSONObject matrix, String profileId)
            throws JSONException {
        JSONArray profiles = matrix.getJSONArray("profiles");
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject profile = profiles.getJSONObject(i);
            if (profileId.equals(profile.getString("id"))) {
                return profile;
            }
        }
        throw new AssertionError("profile not in the OEM matrix: " + profileId);
    }

    /**
     * Every {@code @Test} leaf of the suite is bound as required offline
     * acceptance for the profile, and the profile binds no other leaf of the
     * suite.
     */
    static void assertLeavesRequired(
            JSONObject matrix, String profileId, Class<?> suite) throws JSONException {
        JSONArray required =
                matrix.getJSONObject("offlineSupplementalRequired").getJSONArray(profileId);
        String prefix = suite.getName() + ".";
        List<String> bound = new ArrayList<>();
        for (int i = 0; i < required.length(); i++) {
            String leaf = required.getString(i);
            if (leaf.startsWith(prefix)) {
                bound.add(leaf);
            }
        }
        List<String> leaves = new ArrayList<>();
        for (Method method : suite.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Test.class)) {
                leaves.add(prefix + method.getName());
            }
        }
        assertEquals(
                "every leaf of " + suite.getSimpleName() + " is bound to " + profileId,
                leaves.size(),
                bound.size());
        for (String leaf : leaves) {
            assertTrue("leaf not required for " + profileId + ": " + leaf, bound.contains(leaf));
        }
    }
}
