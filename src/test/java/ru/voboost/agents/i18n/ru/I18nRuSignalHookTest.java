package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookMethod;

class I18nRuSignalHookTest {
    public static final class SettingApp {
        String observed;

        public void sendLanguageSignal(String value) {
            observed = value;
        }
    }

    static class NativeMultiSignalApp {
        private final java.util.Map<Integer, java.util.Map<String, Integer>> languageSignalMap =
                new java.util.HashMap<>();

        private boolean supportAPALanguageSignal() {
            return true;
        }
    }

    static class IncompleteNativeSignals {
        private java.util.Map<?, ?> languageSignalMap;
    }

    static class WrongNativeSignals {
        private String languageSignalMap;

        private boolean supportAPALanguageSignal() {
            return true;
        }
    }

    @Test
    void actualA11MultiDestinationShapePreservesOemLanguageArgument() throws Throwable {
        assertTrue(I18nRuAgent.hasNativeMultiSignalContract(NativeMultiSignalApp.class));
        assertFalse(I18nRuAgent.hasNativeMultiSignalContract(SettingApp.class));
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.hasNativeMultiSignalContract(IncompleteNativeSignals.class);
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.hasNativeMultiSignalContract(WrongNativeSignals.class);
                    }
                });
        I18nRuAgent agent = new I18nRuAgent();
        Field active = I18nRuAgent.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(agent, true);
        Field nativeSignals = I18nRuAgent.class.getDeclaredField("preservesNativeLanguageSignals");
        nativeSignals.setAccessible(true);
        nativeSignals.setBoolean(agent, true);
        Method factory = I18nRuAgent.class.getDeclaredMethod("languageSignalHook");
        factory.setAccessible(true);
        Constructor<HookCallback> ctor =
                HookCallback.class.getDeclaredConstructor(HookMethod.class, Member.class);
        ctor.setAccessible(true);
        Method method = SettingApp.class.getMethod("sendLanguageSignal", String.class);
        HookCallback callback = ctor.newInstance(factory.invoke(agent), method);
        callback.setBackup(method);
        SettingApp receiver = new SettingApp();
        for (String language : new String[] {"ru", "en", "zh", "ar"}) {
            Object[] args = {receiver, language};
            callback.invoke(args);
            assertSame(receiver, args[0]);
            assertEquals(language, receiver.observed);
        }
    }

    @Test
    void actualCallbackPreservesReceiverAndProjectsOnlyRussianArgument() throws Throwable {
        I18nRuAgent agent = new I18nRuAgent();
        Field active = I18nRuAgent.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(agent, true);
        Method factory = I18nRuAgent.class.getDeclaredMethod("languageSignalHook");
        factory.setAccessible(true);
        HookMethod hook = (HookMethod) factory.invoke(agent);
        Method method = SettingApp.class.getMethod("sendLanguageSignal", String.class);
        Constructor<HookCallback> constructor =
                HookCallback.class.getDeclaredConstructor(HookMethod.class, Member.class);
        constructor.setAccessible(true);
        HookCallback callback = constructor.newInstance(hook, method);
        callback.setBackup(method);
        SettingApp receiver = new SettingApp();
        Object[] raw = new Object[] {receiver, "ru"};
        callback.invoke(raw);
        assertSame(receiver, raw[0]);
        assertEquals("en", receiver.observed);
        for (String nativeLanguage : new String[] {"en", "zh"}) {
            callback.invoke(new Object[] {receiver, nativeLanguage});
            assertEquals(nativeLanguage, receiver.observed);
        }
        Field stopped = I18nRuAgent.class.getDeclaredField("stopped");
        stopped.setAccessible(true);
        stopped.setBoolean(agent, true);
        callback.invoke(new Object[] {receiver, "ru"});
        assertEquals("ru", receiver.observed);
    }
}
