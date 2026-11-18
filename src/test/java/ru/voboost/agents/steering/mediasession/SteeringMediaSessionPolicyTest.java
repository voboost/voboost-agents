package ru.voboost.agents.steering.mediasession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class SteeringMediaSessionPolicyTest {
    private final SteeringMediaSessionPolicy policy = new SteeringMediaSessionPolicy();

    @Test
    void playingMediaSessionWinsAndRequiresTheAdvertisedAction() {
        SteeringMediaSessionPolicy.Decision decision =
                policy.select(
                        SteeringMediaSessionTranslatorAdapter.NEXT,
                        Arrays.asList(
                                session(0, 2, 3, 32), session(1, 1, 3, 0), session(2, 1, 3, 32)));
        assertEquals(2, decision.sessionIndex);
        assertEquals(SteeringMediaSessionPolicy.Command.NEXT, decision.command);
        assertNull(
                policy.select(
                        SteeringMediaSessionTranslatorAdapter.PREVIOUS,
                        Collections.singletonList(session(0, 1, 3, 32))));
    }

    @Test
    void pausedSessionIsEligibleOnlyForPlayPausePlay() {
        SteeringMediaSessionPolicy.Session paused = session(4, 1, 2, 4);
        assertNull(
                policy.select(
                        SteeringMediaSessionTranslatorAdapter.NEXT,
                        Collections.singletonList(paused)));
        SteeringMediaSessionPolicy.Decision decision =
                policy.select(
                        SteeringMediaSessionTranslatorAdapter.PLAY_PAUSE,
                        Collections.singletonList(paused));
        assertEquals(4, decision.sessionIndex);
        assertEquals(SteeringMediaSessionPolicy.Command.PLAY, decision.command);
    }

    @Test
    void nullUnknownAndNonMediaInputsFailClosed() {
        assertNull(policy.select(SteeringMediaSessionTranslatorAdapter.NEXT, null));
        assertNull(
                policy.select(
                        SteeringMediaSessionTranslatorAdapter.NEXT,
                        Arrays.asList(null, session(0, 0, 3, 32))));
        assertNull(policy.select(999, Collections.singletonList(session(0, 1, 3, -1L))));
    }

    private static SteeringMediaSessionPolicy.Session session(
            int index, int usage, int state, long actions) {
        return new SteeringMediaSessionPolicy.Session(index, usage, state, actions);
    }
}
