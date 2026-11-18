package ru.voboost.agents.steering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SteeringKeyPolicyTest {
    @Test
    void starOwnsOnlySourceMappedShort() {
        assertTrue(SteeringKeyPolicy.ownsStarShort(3090, 8192, 1, 65));
        assertFalse(SteeringKeyPolicy.ownsStarShort(65, 8192, 1, 65));
        assertFalse(SteeringKeyPolicy.ownsStarShort(3090, 4096, 1, 65));
        assertFalse(SteeringKeyPolicy.ownsStarShort(3090, 8192, 1, 5));
        assertFalse(SteeringKeyPolicy.ownsStarShort(3090, 8192, 2, 65));
    }

    @Test
    void nextAndPreviousUsePlatformActionBits() {
        assertEquals(SteeringKeyPolicy.Command.NEXT, command(3, 3, 32));
        assertEquals(SteeringKeyPolicy.Command.PREVIOUS, command(4, 3, 16));
        assertEquals(SteeringKeyPolicy.Command.NONE, command(3, 3, 4));
        assertEquals(SteeringKeyPolicy.Command.NONE, command(4, 3, 8));
    }

    @Test
    void playPauseIsStateAwareAndResumesPausedSession() {
        assertEquals(SteeringKeyPolicy.Command.PAUSE, command(6, 3, 2));
        assertEquals(SteeringKeyPolicy.Command.PAUSE, command(6, 3, 512));
        assertEquals(SteeringKeyPolicy.Command.PLAY, command(6, 2, 4));
        assertEquals(SteeringKeyPolicy.Command.PLAY, command(6, 2, 512));
        assertEquals(SteeringKeyPolicy.Command.NONE, command(6, 1, 512));
        assertEquals(SteeringKeyPolicy.Command.NONE, command(6, 2, 2));
    }

    @Test
    void nonShortOrRemappedMediaKeyFailsOpen() {
        assertEquals(
                SteeringKeyPolicy.Command.NONE,
                SteeringKeyPolicy.sessionCommand(3, 4096, 1, 3, 3, 32));
        assertEquals(
                SteeringKeyPolicy.Command.NONE,
                SteeringKeyPolicy.sessionCommand(3, 8192, 1, 87, 3, 32));
        assertEquals(
                SteeringKeyPolicy.Command.NONE,
                SteeringKeyPolicy.sessionCommand(3, 8192, 2, 3, 3, 32));
    }

    private static SteeringKeyPolicy.Command command(int rawCode, int state, long actions) {
        return SteeringKeyPolicy.sessionCommand(rawCode, 8192, 1, rawCode, state, actions);
    }
}
