package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.widget.TextClock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

class I18nRuSystemUiLocaleTest {
    static final Locale RU = new Locale("ru", "RU");

    static class Legacy extends TextClock {
        Legacy() {
            super(null);
        }

        private void init(Context context) {}
    }

    static class Modern extends TextClock {
        Modern() {
            super(null);
        }

        private void init(Context context) {}

        private void updateLocal(Locale locale) {}

        @Override
        protected void onConfigurationChanged(Configuration value) {}
    }

    static class Partial extends TextClock {
        Partial() {
            super(null);
        }

        private void init(Context context) {}

        @Override
        protected void onConfigurationChanged(Configuration value) {}
    }

    static class StaticOverride extends TextClock {
        StaticOverride() {
            super(null);
        }

        private void init(Context context) {}

        private static void updateLocal(Locale locale) {}

        @Override
        protected void onConfigurationChanged(Configuration value) {}
    }

    static class WrongReturn extends TextClock {
        WrongReturn() {
            super(null);
        }

        private void init(Context context) {}

        private int updateLocal(Locale locale) {
            return 0;
        }

        @Override
        protected void onConfigurationChanged(Configuration value) {}
    }

    static final class Fake implements I18nRuSystemUiLocale.Host {
        String process = "com.qinggan.systemui", owner = process;
        volatile Locale configuration = RU, current = Locale.ENGLISH;
        volatile boolean blockRead, watchMain;
        final CountDownLatch stopEntered = new CountDownLatch(1);
        final CountDownLatch read = new CountDownLatch(1), release = new CountDownLatch(1);
        boolean installed, refuseUnhook, refuseSet, refuseRegister;
        int originals, writes, registrations, removals, mainCalls;
        HookMethod callback;
        ComponentCallbacks observer;

        @Override
        public String packageName() {
            return owner;
        }

        @Override
        public String processName() {
            return process;
        }

        @Override
        public Locale configured() {
            if (blockRead) {
                read.countDown();
                try {
                    if (!release.await(3, TimeUnit.SECONDS))
                        throw new AssertionError("latch timeout");
                } catch (InterruptedException failure) {
                    throw new AssertionError(failure);
                }
            }
            return configuration;
        }

        @Override
        public Locale current() {
            return current;
        }

        @Override
        public void set(Locale value) {
            current = value;
            writes++;
            if (refuseSet) throw new IllegalStateException("set failure after mutation");
        }

        @Override
        public HookHandle hook(Method method, HookMethod callback) {
            assertEquals("updateLocal", method.getName());
            this.callback = callback;
            installed = true;
            return new HookHandle() {
                @Override
                public boolean installed() {
                    return installed;
                }

                @Override
                public void unhook() {
                    if (!refuseUnhook) installed = false;
                }
            };
        }

        @Override
        public void register(ComponentCallbacks value) {
            observer = value;
            registrations++;
            if (refuseRegister) throw new IllegalStateException("registration failed");
        }

        @Override
        public void unregister(ComponentCallbacks value) {
            assertSame(observer, value);
            observer = null;
            removals++;
        }

        @Override
        public void main(Runnable action) {
            mainCalls++;
            if (watchMain) stopEntered.countDown();
            action.run();
        }

        Param call(Locale requested) throws Throwable {
            Param param = new Param(requested);
            if (installed) callback.dispatchBefore(param);
            if (!param.skipped) {
                originals++;
                if (requested != null && !"zh".equals(requested.getLanguage()))
                    current = Locale.ENGLISH;
            }
            return param;
        }

        void configuration(Locale value) {
            configuration = value;
            observer.onConfigurationChanged(null);
        }
    }

    static final class Param implements HookParam {
        final Object receiver = new Object();
        final Object[] args;
        boolean skipped;

        Param(Locale locale) {
            args = new Object[] {receiver, locale};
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
            assertNull(value);
            skipped = true;
        }

        @Override
        public Throwable throwable() {
            return null;
        }

        @Override
        public void setThrowable(Throwable value) {
            fail("unexpected throwable");
        }

        @Override
        public Object invokeOriginal(Object... value) {
            throw new AssertionError("must not call OEM manually");
        }
    }

    private static Executable action(final I18nRuSystemUiLocale guard, final boolean start) {
        return new Executable() {
            @Override
            public void execute() {
                if (start) guard.start();
                else guard.close();
            }
        };
    }

    @Test
    void exactShapesDistinguishPresentAbsentAndUnsupported() throws Exception {
        assertEquals("updateLocal", I18nRuSystemUiLocale.probe(Modern.class).getName());
        assertNull(I18nRuSystemUiLocale.probe(Legacy.class));
        for (Class<?> type :
                new Class<?>[] {
                    Partial.class, StaticOverride.class, WrongReturn.class, Object.class
                })
            assertThrows(
                    Exception.class,
                    new Executable() {
                        @Override
                        public void execute() throws Exception {
                            I18nRuSystemUiLocale.probe(type);
                        }
                    });
    }

    @Test
    void foreignProcessOrPackageCannotPrepare() {
        Fake host = new Fake();
        host.process = "com.qinggan.systemui:other";
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        new I18nRuSystemUiLocale(host, Modern.class);
                    }
                });
        host.process = "com.qinggan.systemui";
        host.owner = "com.qinggan.app.setting";
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        new I18nRuSystemUiLocale(host, Modern.class);
                    }
                });
    }

    @Test
    void legacyAbsenceInstallsNothingAndNeverMutatesDefault() throws Exception {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Legacy.class);
        guard.start();
        guard.close();
        guard.close();
        assertNull(host.callback);
        assertNull(host.observer);
        assertEquals(0, host.writes);
        assertEquals(Locale.ENGLISH, host.current);
    }

    @Test
    void lateInjectionRepairsEnglishAndActualBeforeHookSkipsOnlyRussian() throws Throwable {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        assertEquals(RU, host.current);
        assertEquals(1, host.registrations);
        host.current = Locale.ENGLISH;
        Param call = host.call(RU);
        assertTrue(call.skipped);
        assertEquals(RU, host.current);
        assertEquals(0, host.originals);
        assertSame(call.receiver, call.args[0]);
        assertSame(RU, call.args[1]);
        guard.close();
        assertEquals(Locale.ENGLISH, host.current);
    }

    @Test
    void chineseEnglishUnknownAndNullCallsRetainOemExecution() throws Throwable {
        Fake host = new Fake();
        host.configuration = Locale.CHINA;
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        assertEquals(Locale.CHINA, host.current);
        assertFalse(host.call(Locale.CHINA).skipped);
        assertEquals(Locale.CHINA, host.current);
        host.configuration(Locale.ENGLISH);
        assertFalse(host.call(Locale.ENGLISH).skipped);
        host.configuration(new Locale("zz", "ZZ"));
        assertEquals(Locale.ENGLISH, host.current);
        assertFalse(host.call(new Locale("zz")).skipped);
        assertFalse(host.call(null).skipped);
        host.configuration(Locale.ROOT);
        assertEquals(Locale.ENGLISH, host.current);
        assertFalse(host.call(Locale.ROOT).skipped);
        assertEquals(5, host.originals);
        guard.close();
    }

    @Test
    void russianArgumentCannotOverrideEnglishConfiguration() throws Throwable {
        Fake host = new Fake();
        host.configuration = Locale.ENGLISH;
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        assertFalse(host.call(RU).skipped);
        assertEquals(Locale.ENGLISH, host.current);
        host.configuration(RU);
        assertEquals(RU, host.current);
        assertTrue(host.call(RU).skipped);
        guard.close();
        assertFalse(host.call(RU).skipped);
        assertEquals(Locale.ENGLISH, host.current);
    }

    @Test
    void cleanupRestoresCapturedBeforeDefaultEvenAfterForeignDrift() throws Exception {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        host.configuration = Locale.CHINA;
        guard.close();
        guard.close();
        assertEquals(Locale.ENGLISH, host.current);
        assertFalse(host.installed);
        assertEquals(1, host.removals);
    }

    @Test
    void closeRestoresCapturedBeforeOwnershipDefaultNotFreshProjection() throws Exception {
        Fake host = new Fake();
        host.configuration = new Locale("fr", "FR");
        host.current = new Locale("de", "DE");
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        // Projection of the unknown configuration, not the observed before state.
        assertEquals(Locale.ENGLISH, host.current);
        // Foreign drift after our ownership must not redefine the restored value.
        host.current = Locale.CHINA;
        guard.close();
        assertEquals(new Locale("de", "DE"), host.current);
        assertFalse(host.installed);
    }

    @Test
    void failedSetterDoesNotClaimOwnershipOfTheProcessDefault() throws Exception {
        Fake host = new Fake();
        host.refuseSet = true;
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        assertThrows(IllegalStateException.class, action(guard, true));
        assertNull(host.observer);
        // The setter mutated the default before failing, but ownership was not claimed:
        // close performs no restore and never overwrites the observed before state.
        assertEquals(RU, host.current);
        guard.close();
        assertEquals(RU, host.current);
        assertEquals(1, host.writes);
    }

    @Test
    void delayedConfigurationCallbackCannotWriteAfterCleanup() throws Exception {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        ComponentCallbacks retained = host.observer;
        guard.close();
        int writes = host.writes;
        retained.onConfigurationChanged(null);
        assertEquals(writes, host.writes);
        assertEquals(Locale.ENGLISH, host.current);
        assertThrows(IllegalStateException.class, action(guard, true));
    }

    @Test
    void activeHookRacingCleanupCannotWriteRussianAfterEnglishRestore() throws Exception {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        host.blockRead = true;
        AtomicReference<Throwable> problem = new AtomicReference<>();
        Thread hook =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    host.call(RU);
                                } catch (Throwable failure) {
                                    problem.set(failure);
                                }
                            }
                        });
        Thread stop =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    guard.close();
                                } catch (Throwable failure) {
                                    problem.set(failure);
                                }
                            }
                        });
        hook.start();
        assertTrue(host.read.await(2, TimeUnit.SECONDS));
        host.watchMain = true;
        stop.start();
        assertTrue(host.stopEntered.await(2, TimeUnit.SECONDS));
        host.release.countDown();
        hook.join(3000);
        stop.join(3000);
        assertFalse(hook.isAlive());
        assertFalse(stop.isAlive());
        assertNull(problem.get());
        assertEquals(Locale.ENGLISH, host.current);
        assertFalse(host.installed);
    }

    @Test
    void unhookFailureRequiresRestartButStillRestoresAndUnregisters() throws Exception {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        host.refuseUnhook = true;
        assertEquals(
                "i18n-systemui-cleanup-restart-required",
                assertThrows(IllegalStateException.class, action(guard, false)).getMessage());
        assertNull(host.observer);
        assertEquals(Locale.ENGLISH, host.current);
        assertTrue(host.installed);
        host.refuseUnhook = false;
        guard.close();
        assertFalse(host.installed);
    }

    @Test
    void setterFailureDoesNotSkipCallbackOrHookCleanup() throws Exception {
        Fake host = new Fake();
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        guard.start();
        host.refuseSet = true;
        assertThrows(IllegalStateException.class, action(guard, false));
        assertNull(host.observer);
        assertFalse(host.installed);
        assertEquals(Locale.ENGLISH, host.current);
        host.refuseSet = false;
        guard.close();
    }

    @Test
    void unavailableConfigurationFailsClosedAndRemovesPartialInstall() throws Exception {
        Fake host = new Fake();
        host.configuration = null;
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        assertThrows(IllegalStateException.class, action(guard, true));
        assertFalse(host.installed);
        assertNull(host.observer);
        assertEquals(0, host.writes);
    }

    @Test
    void failedStartupUnregistersPossiblePartialRegistrationAndReleasesHook() throws Exception {
        Fake host = new Fake();
        host.refuseRegister = true;
        I18nRuSystemUiLocale guard = new I18nRuSystemUiLocale(host, Modern.class);
        assertThrows(IllegalStateException.class, action(guard, true));
        assertFalse(host.installed);
        assertNull(host.observer);
        assertEquals(1, host.removals);
        assertEquals(0, host.writes);
    }
}
