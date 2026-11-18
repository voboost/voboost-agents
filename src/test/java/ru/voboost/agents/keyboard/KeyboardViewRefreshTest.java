package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;

class KeyboardViewRefreshTest {
    @Test
    void visibleRussianStopHidesThenResetsBeforeEnglishRecreation() {
        FixtureMainThread main = new FixtureMainThread();
        FixtureOem oem = new FixtureOem("ru");

        KeyboardViewRefresh.publishRequired(main, oem);

        assertEquals(1, main.dispatches);
        assertEquals(java.util.Arrays.asList("hide:ru", "reset"), oem.events);
        assertNull(oem.visibleLayout);

        oem.recreate("en");
        assertEquals("en", oem.visibleLayout);
        assertEquals(java.util.Arrays.asList("hide:ru", "reset", "recreate:en"), oem.events);
    }

    @Test
    void absentInputViewStillResetsCacheWithoutInventingHideFallback() {
        FixtureOem oem = new FixtureOem(null);

        KeyboardViewRefresh.publishRequired(new FixtureMainThread(), oem);

        assertEquals(java.util.Arrays.asList("reset"), oem.events);
    }

    @Test
    void failedMainThreadPublicationLeavesCallerCleanupPending() {
        final boolean[] cleanupPending = {true};
        FixtureMainThread main = new FixtureMainThread();
        final FixtureOem oem = new FixtureOem("en");
        oem.failHide = true;

        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        KeyboardViewRefresh.publishRequired(main, oem);
                        cleanupPending[0] = false;
                    }
                });

        assertTrue(cleanupPending[0]);
        assertEquals(java.util.Arrays.asList("hide:en"), oem.events);
    }

    @Test
    void resolvedProductionContractHidesExactImeThenResetsExactPool() {
        ResolvedIme ime = new ResolvedIme();
        ResolvedSwitcher switcher = new ResolvedSwitcher(ime);
        ResolvedPool.INSTANCE.resetCalls = 0;
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("qinggan-ime-class", ResolvedIme.class);
        handles.put(
                "switcher-ime-service",
                AgentKeyboardResolvedProfileHarness.field(ResolvedSwitcher.class, "ime"));
        handles.put(
                "ime-request-hide",
                AgentKeyboardResolvedProfileHarness.method(
                        ResolvedIme.class, "requestHideSelf", int.class));
        handles.put(
                "pool-get-instance",
                AgentKeyboardResolvedProfileHarness.method(ResolvedPool.class, "getInstance"));
        handles.put(
                "pool-reset-cache",
                AgentKeyboardResolvedProfileHarness.method(ResolvedPool.class, "resetCachedSkb"));
        KeyboardOemContract.RussianProfile profile =
                AgentKeyboardResolvedProfileHarness.russian(handles);

        KeyboardViewRefresh.OemContract contract =
                KeyboardViewRefresh.resolveRequired(profile, switcher, "keyboard-test");
        KeyboardViewRefresh.publishRequired(new FixtureMainThread(), contract);

        assertEquals(1, ime.hideCalls);
        assertEquals(0, ime.lastFlags);
        assertEquals(1, ResolvedPool.INSTANCE.resetCalls);
    }

    static final class FixtureMainThread implements KeyboardViewRefresh.MainThreadRunner {
        int dispatches;

        @Override
        public void runAndWait(Runnable action) {
            dispatches++;
            action.run();
        }
    }

    static final class FixtureOem implements KeyboardViewRefresh.OemContract {
        final Object imeService = new Object();
        final List<String> events = new ArrayList<>();
        String visibleLayout;
        boolean failHide;

        FixtureOem(String visibleLayout) {
            this.visibleLayout = visibleLayout;
        }

        @Override
        public Object currentImeService() {
            return visibleLayout == null ? null : imeService;
        }

        @Override
        public void requestHideSelf(Object service) {
            assertEquals(imeService, service);
            events.add("hide:" + visibleLayout);
            if (failHide) throw new IllegalStateException("hide-publication-failed");
            visibleLayout = null;
        }

        @Override
        public void resetCachedKeyboard() {
            events.add("reset");
        }

        void recreate(String layout) {
            visibleLayout = layout;
            events.add("recreate:" + layout);
        }
    }

    static final class ResolvedSwitcher {
        private final ResolvedIme ime;

        ResolvedSwitcher(ResolvedIme ime) {
            this.ime = ime;
        }
    }

    static final class ResolvedIme {
        int hideCalls;
        int lastFlags = -1;

        void requestHideSelf(int flags) {
            hideCalls++;
            lastFlags = flags;
        }
    }

    static final class ResolvedPool {
        static final ResolvedPool INSTANCE = new ResolvedPool();
        int resetCalls;

        static ResolvedPool getInstance() {
            return INSTANCE;
        }

        void resetCachedSkb() {
            resetCalls++;
        }
    }
}
