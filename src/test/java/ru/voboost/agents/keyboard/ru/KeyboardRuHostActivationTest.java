package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardOemContract;

class KeyboardRuHostActivationTest {
    @Test
    void preparedInitializationFailurePublishesFailedAndLeavesNoHookAuthority() throws Exception {
        KeyboardRuAgent agent =
                new KeyboardRuAgent(
                        new KeyboardRuAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {
                                throw new IllegalStateException("prepared-init-failure");
                            }

                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        RecordingHooks hooks = new RecordingHooks();
        RecordingReadiness readiness = new RecordingReadiness();
        AgentStartHandle handle =
                agent.startAsync(
                        AgentHookTestFixtures.context(
                                "keyboard-ru", AgentHookTestFixtures.hookEngine(hooks)),
                        8L,
                        readiness);
        assertTrue(readiness.terminal.await(2, TimeUnit.SECONDS));
        assertEquals(1, readiness.failed);
        assertEquals("keyboard-ru-start-failed", readiness.reason);
        assertEquals(0, hooks.installed);
        handle.cancel();
    }

    @Test
    void preparedBoundaryDriftFailsBeforeHooksAndPublishesOneTerminalFailure() throws Exception {
        KeyboardRuAgent agent =
                new KeyboardRuAgent(
                        new KeyboardRuAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {}

                            @Override
                            public boolean current() {
                                return false;
                            }
                        });
        RecordingHooks hooks = new RecordingHooks();
        RecordingReadiness readiness = new RecordingReadiness();
        AgentStartHandle handle =
                agent.startAsync(
                        AgentHookTestFixtures.context(
                                "keyboard-ru", AgentHookTestFixtures.hookEngine(hooks)),
                        6L,
                        readiness);

        assertTrue(readiness.terminal.await(2, TimeUnit.SECONDS));
        assertEquals(0, readiness.ready);
        assertEquals(1, readiness.failed);
        assertEquals("keyboard-ru-start-failed", readiness.reason);
        assertEquals(0, hooks.installed);
        handle.cancel();
        handle.cancel();
    }

    @Test
    void preparedOemBoundaryRunsRealAsyncActivationReadinessAndReverseCleanup() throws Exception {
        AtomicInteger initialized = new AtomicInteger();
        KeyboardRuAgent agent =
                new KeyboardRuAgent(
                        new KeyboardRuAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {
                                initialized.incrementAndGet();
                            }

                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        RecordingHooks hooks = new RecordingHooks();
        HookEngine hookEngine = AgentHookTestFixtures.hookEngine(hooks);
        AgentContext context = AgentHookTestFixtures.context("keyboard-ru", hookEngine);
        set(agent, "oemProfile", profile());
        set(agent, "inputModeSwitcherInstance", new Switcher());
        set(agent, "englishModes", new Object[] {200, 201, 202, 203, 204, 205});
        set(agent, "languageNeutralModes", new Object[] {300, 301, 302, 303});
        set(agent, "chineseLanguageModes", new Object[] {100, 101, 102, 103, 104, 105, 106});
        set(agent, "enModeFirst", Integer.valueOf(200));
        RecordingReadiness readiness = new RecordingReadiness();

        AgentStartHandle handle = agent.startAsync(context, 4L, readiness);

        assertTrue(readiness.terminal.await(2, TimeUnit.SECONDS));
        assertEquals(1, readiness.ready);
        assertEquals(0, readiness.failed);
        assertEquals(1, initialized.get());
        assertEquals(10, hooks.installed);
        assertEquals(1, Pool.INSTANCE.resets);
        set(agent, "cacheResetPending", Boolean.FALSE);
        handle.cancel();
        handle.cancel();
        assertEquals(10, hooks.uninstalled);
    }

    private static KeyboardOemContract.RussianProfile profile() {
        Pool.INSTANCE.resets = 0;
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "pool-get-instance",
                AgentKeyboardResolvedProfileHarness.method(Pool.class, "getInstance"));
        handles.put(
                "pool-reset-cache",
                AgentKeyboardResolvedProfileHarness.method(Pool.class, "resetCachedSkb"));
        handles.put(
                "switcher-get-input-mode",
                AgentKeyboardResolvedProfileHarness.method(Switcher.class, "getInputMode"));
        return AgentKeyboardResolvedProfileHarness.russian(handles);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    static final class Switcher {
        int getInputMode() {
            return 200;
        }
    }

    static final class Pool {
        static final Pool INSTANCE = new Pool();
        int resets;

        static Pool getInstance() {
            return INSTANCE;
        }

        void resetCachedSkb() {
            resets++;
        }
    }

    private static final class RecordingHooks implements AgentHookTestFixtures.Recorder {
        int installed;
        int uninstalled;

        @Override
        public void installed(Method target, HookCallback callback) {
            installed++;
        }

        @Override
        public void uninstalled(Member target) {
            uninstalled++;
        }
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        int ready;
        int failed;
        String reason;

        @Override
        public void ready(JSONObject details) {
            ready++;
            terminal.countDown();
        }

        @Override
        public void failed(String reason, JSONObject details) {
            failed++;
            this.reason = reason;
            terminal.countDown();
        }
    }
}
