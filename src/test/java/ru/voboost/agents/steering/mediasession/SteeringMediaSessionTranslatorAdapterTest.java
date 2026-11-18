package ru.voboost.agents.steering.mediasession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SteeringMediaSessionTranslatorAdapterTest {
    private final SteeringMediaSessionTranslatorAdapter adapter =
            new SteeringMediaSessionTranslatorAdapter();

    @Test
    void ownsOnlyExactShortMediaTranslations() {
        for (int code : new int[] {3, 4, 6}) {
            for (int phase : new int[] {4096, 8192, 65536}) {
                SteeringMediaSessionTranslatorAdapter.Event event =
                        adapter.adaptValues(phase, code, 1, phase, code, true);
                assertEquals(code, event.code);
                assertEquals(phase, event.phase);
            }
        }
        for (int phase : new int[] {0, 16384, 32768, 131072, 262144, 524288}) {
            assertNull(adapter.adaptValues(phase, 3, 1, phase, 3, true));
        }
        assertNull(adapter.adaptValues(8192, 7, 1, 8192, 7, true));
        assertNull(adapter.adaptValues(8192, 3, 0, 8192, 3, true));
        assertNull(adapter.adaptValues(8192, 3, 2, 8192, 3, true));
        assertNull(adapter.adaptValues(8192, 3, 1, 8192, 3, false));
        assertNull(adapter.adaptValues(8192, 3, 1, 8192, 4, true));
        assertNull(adapter.adaptValues(8192, 3, 1, 4096, 3, true));
    }
}
