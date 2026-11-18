package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import android.content.ComponentCallbacks;
import android.widget.RelativeLayout;
import android.widget.TextView;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

class I18nRuSystemUiPm25Test {
    static class Surface extends RelativeLayout {
        private TextView pm25Outcar;

        Surface() {
            super(null);
        }

        public void setPm25Outcar(int value) {}
    }

    static class StaticSurface extends RelativeLayout {
        private static TextView pm25Outcar;

        StaticSurface() {
            super(null);
        }

        public void setPm25Outcar(int value) {}
    }

    static class WrongField extends RelativeLayout {
        private Object pm25Outcar;

        WrongField() {
            super(null);
        }

        public void setPm25Outcar(int value) {}
    }

    static final class State {
        String text = "车外Excellent";
        int color = 5, visibility = 0;
        final Object suffixStyle = new Object();
    }

    static final class Fake implements I18nRuSystemUiPm25.Host {
        String process = "com.qinggan.systemui", owner = process;
        Locale locale = new Locale("ru", "RU");
        boolean installed, failReplay, failUnhook, unknownPrefix;
        int replacements, lastCount;
        String lastPrefix;
        final List<Integer> values = new ArrayList<>();
        HookMethod callback;
        ComponentCallbacks observer;

        @Override
        public String owner() {
            return owner;
        }

        @Override
        public String process() {
            return process;
        }

        @Override
        public HookHandle hook(Method method, HookMethod callback) {
            assertEquals("setPm25Outcar", method.getName());
            this.callback = callback;
            installed = true;
            return new HookHandle() {
                @Override
                public boolean installed() {
                    return installed;
                }

                @Override
                public void unhook() {
                    if (!failUnhook) installed = false;
                }
            };
        }

        @Override
        public void main(Runnable action) {
            action.run();
        }

        @Override
        public void register(ComponentCallbacks callback) {
            observer = callback;
        }

        @Override
        public void unregister(ComponentCallbacks callback) {
            assertSame(observer, callback);
            observer = null;
        }

        @Override
        public Locale locale(Object receiver) {
            return locale;
        }

        @Override
        public CharSequence text(Object receiver) {
            return ((State) receiver).text;
        }

        @Override
        public void replacePrefix(Object receiver, int count, String prefix) {
            State state = (State) receiver;
            lastCount = count;
            lastPrefix = prefix;
            replacements++;
            state.text = prefix + state.text.substring(count);
        }

        @Override
        public void original(Object receiver, int value) {
            if (failReplay) throw new IllegalStateException("OEM replay unavailable");
            call((State) receiver, value);
        }

        void call(State receiver, int value) {
            values.add(value);
            if (value < 0) receiver.visibility = 8;
            else {
                receiver.visibility = 0;
                receiver.color = 100 + value;
                receiver.text = (unknownPrefix ? "Other:" : "车外") + "Excellent";
            }
            dispatch(receiver, value, null);
        }

        void dispatch(State receiver, int value, Throwable failure) {
            if (callback == null) return;
            try {
                callback.dispatchAfter(new Param(receiver, value, failure));
            } catch (Throwable problem) {
                throw new AssertionError(problem);
            }
        }
    }

    static final class Param implements HookParam {
        final Object receiver;
        final Object[] args;
        final Throwable failure;

        Param(Object receiver, int value, Throwable failure) {
            this.receiver = receiver;
            args = new Object[] {receiver, value};
            this.failure = failure;
        }

        @Override
        public Object thiz() {
            return receiver;
        }

        @Override
        public Object[] args() {
            return args;
        }

        @Override
        public Object result() {
            return null;
        }

        @Override
        public void setResult(Object value) {
            fail("after hook must not suppress OEM result");
        }

        @Override
        public Throwable throwable() {
            return failure;
        }

        @Override
        public void setThrowable(Throwable value) {
            fail("must not replace OEM failure");
        }

        @Override
        public Object invokeOriginal(Object... values) {
            throw new AssertionError();
        }
    }

    @Test
    void exactMethodAndPrivateTextFieldAreRequiredBeforeHooking() throws Exception {
        assertEquals("setPm25Outcar", I18nRuSystemUiPm25.probe(Surface.class).getName());
        for (final Class<?> type :
                new Class<?>[] {StaticSurface.class, WrongField.class, Object.class})
            assertThrows(
                    Exception.class,
                    new Executable() {
                        @Override
                        public void execute() throws Exception {
                            I18nRuSystemUiPm25.probe(type);
                        }
                    });
        final Fake host = new Fake();
        host.process = "com.qinggan.systemui:remote";
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        new I18nRuSystemUiPm25(host, Surface.class);
                    }
                });
    }

    @Test
    void onlyKnownPrefixRangeChangesAndOemSuffixRenderingInputsRemainUntouched() throws Exception {
        Fake host = new Fake();
        State state = new State();
        Object suffixStyle = state.suffixStyle;
        I18nRuSystemUiPm25 guard = new I18nRuSystemUiPm25(host, Surface.class);
        guard.start();
        host.call(state, 42);
        assertEquals("Снаружи Excellent", state.text);
        assertEquals(2, host.lastCount);
        assertEquals("Снаружи ", host.lastPrefix);
        assertEquals(142, state.color);
        assertEquals(0, state.visibility);
        assertSame(suffixStyle, state.suffixStyle);
        assertEquals(java.util.Arrays.asList(42), host.values);
        guard.close();
        assertEquals("车外Excellent", state.text);
        assertEquals(java.util.Arrays.asList(42, 42), host.values);
        assertEquals(142, state.color);
        assertEquals(0, state.visibility);
        assertSame(suffixStyle, state.suffixStyle);
    }

    @Test
    void negativeInputAndUnknownPrefixDoNotGainTranslationAuthority() throws Exception {
        Fake host = new Fake();
        State state = new State();
        I18nRuSystemUiPm25 guard = new I18nRuSystemUiPm25(host, Surface.class);
        guard.start();
        host.call(state, -1);
        assertEquals(8, state.visibility);
        assertEquals(0, host.replacements);
        host.unknownPrefix = true;
        host.call(state, 44);
        assertEquals("Other:Excellent", state.text);
        assertEquals(0, host.replacements);
        guard.close();
        assertEquals(java.util.Arrays.asList(-1, 44, 44), host.values);
    }

    @Test
    void actualNonRussianLocaleIsNeverReplacedAndConfigurationReplaysOnlyLastInput()
            throws Exception {
        Fake host = new Fake();
        host.locale = Locale.ENGLISH;
        State state = new State();
        I18nRuSystemUiPm25 guard = new I18nRuSystemUiPm25(host, Surface.class);
        guard.start();
        host.call(state, 10);
        host.call(state, 99);
        assertEquals("车外Excellent", state.text);
        assertEquals(0, host.replacements);
        host.locale = new Locale("ru", "RU");
        host.observer.onConfigurationChanged(null);
        assertEquals("Снаружи Excellent", state.text);
        assertEquals(java.util.Arrays.asList(10, 99, 99), host.values);
        host.locale = Locale.CHINA;
        host.observer.onConfigurationChanged(null);
        assertEquals("车外Excellent", state.text);
        guard.close();
        assertEquals(java.util.Arrays.asList(10, 99, 99, 99, 99), host.values);
    }

    @Test
    void failedOriginalAndLateCallbacksCannotRecordOrReapplyAfterStop() throws Exception {
        Fake host = new Fake();
        State state = new State();
        I18nRuSystemUiPm25 guard = new I18nRuSystemUiPm25(host, Surface.class);
        guard.start();
        host.dispatch(state, 999, new IllegalStateException("original failed"));
        guard.close();
        assertTrue(host.values.isEmpty());
        host.dispatch(state, 888, null);
        assertTrue(host.values.isEmpty());
        assertEquals(0, host.replacements);
    }

    @Test
    void replayFailureRetainsRecoveryInputWhileUnregisteringAndUnhooking() throws Exception {
        final Fake host = new Fake();
        State state = new State();
        final I18nRuSystemUiPm25 guard = new I18nRuSystemUiPm25(host, Surface.class);
        guard.start();
        host.call(state, 33);
        host.failReplay = true;
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        guard.close();
                    }
                });
        assertFalse(host.installed);
        assertNull(host.observer);
        host.failReplay = false;
        guard.close();
        assertEquals("车外Excellent", state.text);
        assertEquals(java.util.Arrays.asList(33, 33), host.values);
        guard.close();
        assertEquals(2, host.values.size());
    }

    @Test
    void unhookFailureRequiresRestartWithoutLeavingTranslatedTextOrObserver() throws Exception {
        final Fake host = new Fake();
        State state = new State();
        final I18nRuSystemUiPm25 guard = new I18nRuSystemUiPm25(host, Surface.class);
        guard.start();
        host.call(state, 13);
        host.failUnhook = true;
        assertEquals(
                "i18n-systemui-pm25-restart-required",
                assertThrows(
                                IllegalStateException.class,
                                new Executable() {
                                    @Override
                                    public void execute() {
                                        guard.close();
                                    }
                                })
                        .getMessage());
        assertEquals("车外Excellent", state.text);
        assertNull(host.observer);
        assertTrue(host.installed);
        host.failUnhook = false;
        guard.close();
        assertFalse(host.installed);
    }
}
