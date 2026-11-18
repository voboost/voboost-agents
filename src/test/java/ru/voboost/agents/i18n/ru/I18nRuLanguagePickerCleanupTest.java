package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;

/**
 * Cleanup idempotence: a refusing or raced picker must never wedge the agent; a repeat cleanup
 * always runs to hook release (review A05 M1 regression).
 */
class I18nRuLanguagePickerCleanupTest {
    private static final class Queue extends AgentScheduler {
        @Override
        public Task submit(Runnable action) {
            return new Task() {
                @Override
                public void cancel() {}
            };
        }

        @Override
        public void runOnMainThreadAndWait(Runnable action) {
            action.run();
        }
    }

    private static Object allocate(Class<?> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
    }

    private static I18nRuLanguagePicker unconfiguredPicker() throws Exception {
        return (I18nRuLanguagePicker) allocate(I18nRuLanguagePicker.class);
    }

    private static void put(I18nRuAgent agent, Object fragment, I18nRuLanguagePicker picker)
            throws Exception {
        Field pickers = I18nRuAgent.class.getDeclaredField("pickers");
        pickers.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<Object, I18nRuLanguagePicker> map =
                (java.util.Map<Object, I18nRuLanguagePicker>) pickers.get(agent);
        map.put(fragment, picker);
    }

    private static void cleanup(I18nRuAgent agent) throws Exception {
        java.lang.reflect.Method method = I18nRuAgent.class.getDeclaredMethod("cleanup");
        method.setAccessible(true);
        try {
            method.invoke(agent);
        } catch (java.lang.reflect.InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw failure;
        }
    }

    @Test
    void repeatCleanupCompletesAfterARefusingPickerInsteadOfWedging() throws Exception {
        Locale previous = Locale.getDefault();
        try {
            // Async EN delivery race: the platform restore lagged, JVM default stays non-EN.
            Locale.setDefault(new Locale("ru", "RU"));
            Queue scheduler = new Queue();
            I18nRuAgent agent = new I18nRuAgent();
            AgentContext context =
                    AgentFixtureContexts.createDeterministic(
                            "i18n-ru",
                            new JSONObject(),
                            AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                            (android.content.Context)
                                    allocate(Class.forName("ru.voboost.agents.AgentProbeContext")),
                            I18nRuLanguagePickerCleanupTest.class.getClassLoader(),
                            "com.qinggan.app.setting",
                            scheduler);
            Field contextField = I18nRuAgent.class.getDeclaredField("context");
            contextField.setAccessible(true);
            contextField.set(agent, context);
            // Two unconfigured pickers: selectObservedEnglish must skip (not abort), close()
            // fails on the inert instance hooks and is collected per picker.
            put(agent, new Object(), unconfiguredPicker());
            put(agent, new Object(), unconfiguredPicker());
            final AtomicReference<RuntimeException> first = new AtomicReference<>();
            try {
                cleanup(agent);
            } catch (RuntimeException failure) {
                first.set(failure);
            }
            // The collected per-picker failures surface as restart-required, map consumed...
            assertNotNull(first.get(), "an unconfigured picker must surface restart-required");
            // The outer cleanup reason carries the collected per-picker failure as its cause.
            assertEquals("i18n-cleanup-restart-required", first.get().getMessage());
            assertEquals(
                    "i18n-picker-cleanup-restart-required", first.get().getCause().getMessage());
            // ...and the repeat cleanup unwedges: no further throw from the picker lane.
            assertDoesNotThrow(
                    new org.junit.jupiter.api.function.Executable() {
                        @Override
                        public void execute() throws Exception {
                            cleanup(agent);
                        }
                    });
        } finally {
            Locale.setDefault(previous);
        }
    }
}
