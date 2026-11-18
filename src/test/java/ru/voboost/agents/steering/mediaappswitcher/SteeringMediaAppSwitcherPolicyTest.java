package ru.voboost.agents.steering.mediaappswitcher;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SteeringMediaAppSwitcherPolicyTest {
    @Test
    void ownsOnlyTheExactSourceShortTranslation() {
        assertTrue(SteeringMediaAppSwitcherPolicy.ownsValues(3090, 8192, 1, 65, 8192));
        assertFalse(SteeringMediaAppSwitcherPolicy.ownsValues(3090, 4096, 1, 65, 4096));
        assertFalse(SteeringMediaAppSwitcherPolicy.ownsValues(3090, 8192, 1, 3123, 8192));
        assertFalse(SteeringMediaAppSwitcherPolicy.ownsValues(3090, 8192, 1, 65, 65536));
        assertFalse(SteeringMediaAppSwitcherPolicy.ownsValues(3090, 8192, 2, 65, 8192));
        assertFalse(SteeringMediaAppSwitcherPolicy.ownsValues(3, 8192, 1, 65, 8192));
    }
}
