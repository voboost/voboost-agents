package ru.voboost.agents.media.popupexternalapps;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * Source audit (host-only, B02 review F5 regression): the agent-level
 * duplicate-track structure complements the actual MediaController adapter,
 * late-init retry and 3 s lifecycle regressions in MediaPopupOemChainTest.
 * Real MediaSession access permissions still require a device. Two invariants
 * of the F5 fix remain pinned structurally:
 *
 * <ul>
 *   <li>the render tail is GATED on {@code decision.show()} — a duplicate
 *       evaluation (policy {@code show()==false}) returns BEFORE the
 *       render tail, so repeat metadata callbacks can neither re-pop the
 *       island nor restart the 3 s hide timer through a fresh generation;
 *   <li>the duplicate path still RESOLVES the winner and hands it to
 *       {@code watchController} — the same-session track change keeps
 *       arriving through the watched controller's metadata callback
 *       (original inline-loop semantics, F2).
 * </ul>
 *
 * The pure dedupe semantics ({@code evaluate} returns {@code
 * Decision.deduplicated} with {@code show()==false}) are covered by
 * {@code MediaPopupExternalAppsSessionPolicyTest}; the stock precedence
 * and lifecycle cadence live in the extra-oem island chain tests.
 * Pattern: MediaAppsActiveSourceContractTest (HomeCardMediaTitleWidth
 * contract family).
 */
class MediaPopupExternalAppsDuplicateTrackRenderContractTest {

    @Test
    void renderTailIsGatedOnDecisionShowNotOnWinnerResolution() throws Exception {
        String evaluate = read("MediaPopupExternalAppsAgent.java");
        // The dedupe/no-eligible early return must consult decision.show()
        // (winner-only resolution would re-render duplicates: review F5).
        assertTrue(
                evaluate.contains("if (winner == null || !decision.show())"),
                "evaluateSessions must return before the render tail unless decision.show()");
        // lastShownKey advances only on an actual show — the re-render tail
        // (requestAttachIsland + fresh hide generation) is unreachable on
        // duplicate evaluations.
        int gate = evaluate.indexOf("if (winner == null || !decision.show())");
        int keyValue = evaluate.indexOf("lastShownKey = shownKey;");
        assertTrue(gate >= 0 && keyValue > gate, "dedupe gate must precede lastShownKey advance");
        int attach = evaluate.indexOf("r.callRequired(client, \"requestAttachIsland\", item)");
        assertTrue(attach > gate && keyValue > attach, "only accepted attach acknowledges a track");
        // decision.show() must be the gate, not decision != NONE (the F5
        // regression resolved a winner on dedupe and fell into the tail).
        assertNotEquals(
                -1,
                evaluate.indexOf("!decision.show()"),
                "the render gate must use !decision.show()");
    }

    @Test
    void duplicateWinnerIsStillResolvedAndWatched() throws Exception {
        String evaluate = read("MediaPopupExternalAppsAgent.java");
        // The winner resolves for BOTH outcomes (decision != NONE), so the
        // dedupe path keeps watching the eligible controller instead of
        // clearing the watch (review F2 semantics on the original loop).
        assertTrue(
                evaluate.contains(
                        "if (decision != MediaPopupExternalAppsSessionPolicy.Decision.NONE)"),
                "winner resolution must not be narrowed to decision.show() only");
        // watchController receives the resolved winner before the gate.
        int resolve =
                evaluate.indexOf(
                        "if (decision != MediaPopupExternalAppsSessionPolicy.Decision.NONE)");
        int watch = evaluate.indexOf("watchController(winner);");
        assertTrue(
                resolve >= 0 && watch > resolve,
                "watchController(winner) must run after the BOTH-outcome resolution");
        // The dedupe log line stays outside the render tail.
        assertTrue(evaluate.contains("\"ignored-duplicate-track\""));
    }

    private static String read(String name) throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents/media/popupexternalapps", name);
        if (!Files.isRegularFile(path)) path = Paths.get("agents").resolve(path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
