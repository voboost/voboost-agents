package ru.voboost.agents.steering.mediasession;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class SteeringMediaSessionPressTestUnit {
    @Test
    void shortDispatchOwnsBothTailOrdersAndFailureReplaysOriginalEdges() {
        for (int code : new int[] {3, 4, 6})
            for (boolean success : new boolean[] {true, false}) {
                SteeringMediaSessionPress press = new SteeringMediaSessionPress();
                AtomicInteger calls = new AtomicInteger();
                SteeringMediaSessionPress.Dispatch dispatch =
                        ignored -> {
                            calls.incrementAndGet();
                            return success;
                        };
                assertEquals(
                        Collections.singletonList("short"),
                        press.handle(
                                code, 8192, Collections.singletonList("short"), true, dispatch));
                assertNull(
                        press.handle(
                                code, 4096, Collections.singletonList("down"), true, dispatch));
                assertEquals(0, calls.get());
                List<?> result =
                        press.handle(
                                code, 8192, Collections.singletonList("short"), true, dispatch);
                if (success) assertNull(result);
                else assertEquals(Arrays.asList("down", "short"), result);
                result = press.handle(code, 65536, Collections.singletonList("up"), true, dispatch);
                if (success) assertNull(result);
                else assertEquals(Collections.singletonList("up"), result);
                assertEquals(1, calls.get());
                assertEquals(
                        Collections.singletonList("standalone"),
                        press.handle(
                                code,
                                8192,
                                Collections.singletonList("standalone"),
                                true,
                                dispatch));
                assertEquals(1, calls.get());
            }
    }

    @Test
    void upBeforeShortIsBufferedAndLongTranslationReplaysWithoutDispatch() {
        SteeringMediaSessionPress press = new SteeringMediaSessionPress();
        SteeringMediaSessionPress.Dispatch fail =
                ignored -> {
                    fail("long cannot dispatch");
                    return false;
                };
        assertNull(press.handle(3, 4096, Collections.singletonList("down"), true, fail));
        assertEquals(
                Arrays.asList("down", "seek-long"),
                press.handle(3, 32768, Collections.singletonList("seek-long"), false, fail));
        assertEquals(
                Collections.singletonList("up"),
                press.handle(3, 65536, Collections.singletonList("up"), true, fail));
        assertNull(press.handle(3, 4096, Collections.singletonList("down"), true, fail));
        assertNull(press.handle(3, 65536, Collections.singletonList("up"), true, fail));
        assertEquals(
                Arrays.asList("down", "up", "short"),
                press.handle(3, 8192, Collections.singletonList("short"), true, ignored -> false));
        assertNull(press.handle(3, 4096, Collections.singletonList("down"), true, fail));
        assertNull(press.handle(3, 65536, Collections.singletonList("up"), true, fail));
        assertNull(
                press.handle(3, 8192, Collections.singletonList("short"), true, ignored -> true));
        assertEquals(
                Collections.singletonList("standalone"),
                press.handle(3, 8192, Collections.singletonList("standalone"), true, fail));
        assertNull(press.handle(3, 4096, Collections.singletonList("down"), true, fail));
        assertNull(press.handle(3, 65536, Collections.singletonList("up"), true, fail));
        assertEquals(
                Arrays.asList("down", "up", "repeated-up"),
                press.handle(3, 65536, Collections.singletonList("repeated-up"), true, fail));
        assertEquals(
                Collections.singletonList("standalone"),
                press.handle(3, 8192, Collections.singletonList("standalone"), true, fail));
        assertNull(press.handle(3, 4096, Collections.singletonList("down"), true, fail));
        assertNull(
                press.handle(3, 8192, Collections.singletonList("short"), true, ignored -> true));
        assertEquals(
                Collections.singletonList("changed-up"),
                press.handle(3, 65536, Collections.singletonList("changed-up"), false, fail));
        assertEquals(
                Collections.singletonList("standalone"),
                press.handle(3, 8192, Collections.singletonList("standalone"), true, fail));
        assertNull(press.handle(3, 4096, Collections.singletonList("down"), true, fail));
        press.clear();
        assertEquals(
                Collections.singletonList("short"),
                press.handle(3, 8192, Collections.singletonList("short"), true, fail));
    }
}
