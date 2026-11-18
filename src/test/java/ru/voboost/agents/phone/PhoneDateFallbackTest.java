package ru.voboost.agents.phone;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

import android.content.Context;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentIdentifierProbeContext;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookHandle;

class PhoneDateFallbackTest {
    public static class LegacyAdapter {
        private String locale, currentDate, beforeDate;
        private Context mContext;

        public void setList(List<?> values) {}
    }

    public static class NativeAdapter {
        private String locale, currentDate, beforeDate;
        private Context mContext;

        public void setList(List<?> values) {}

        public void setLocale() {}
    }

    public static class InvalidAdapter {
        private String locale, currentDate, beforeDate;
        private Context mContext;

        public void setList(List<?> values) {}

        public static void setLocale() {}
    }

    public static class Language {
        public static final String DATE_FORMAT = "yyyy-MM-dd";
        static String value;

        public static String getLanguage(Context context) {
            return value;
        }
    }

    /** Reduced retained OEM formatting paths; this fixture does not prove Android resources. */
    public static class Time {
        static int englishCalls;
        static boolean unsupported, fail;
        static Runnable during;
        static Context lastContext;
        static String[] lastArguments;

        public static String convertEnDay(String token) throws Exception {
            return new SimpleDateFormat("yyyy-MM-dd")
                    .format(new SimpleDateFormat("yyyyMMdd").parse(token.substring(0, 8)));
        }

        public static String showTime(String token, String current, String before, Context context)
                throws Exception {
            if (unsupported) return "unverified";
            String day =
                    new SimpleDateFormat("yyyy年MM月dd日")
                            .format(new SimpleDateFormat("yyyyMMdd").parse(token.substring(0, 8)));
            if (day.equals(current)) return token.substring(9, 11) + ":" + token.substring(11, 13);
            if (day.equals(before)) return "OEM yesterday";
            return day.substring(0, 4).equals(current.substring(0, 4)) ? day.substring(5, 11) : day;
        }

        public static String showEnTime(
                String token, String current, String before, Context context) throws Exception {
            englishCalls++;
            lastContext = context;
            lastArguments = new String[] {token, current, before};
            if (during != null) during.run();
            if (fail) throw new IllegalStateException("fixture formatter unavailable");
            String day = convertEnDay(token);
            if (day.equals(current)) return token.substring(9, 11) + ":" + token.substring(11, 13);
            if (day.equals(before)) return "OEM yesterday";
            return day.substring(0, 4).equals(current.substring(0, 4)) ? day.substring(5, 10) : day;
        }
    }

    static final class Classes implements PhoneDateFallback.Classes {
        Class<?> first = LegacyAdapter.class, second = LegacyAdapter.class;

        public Class<?> type(String name) throws ClassNotFoundException {
            if (name.endsWith(".CallInfoNewAdapter")) return first;
            if (name.endsWith(".CallMatchContactOrRecordAdapter")) return second;
            if (name.endsWith(".TimeUtils")) return Time.class;
            if (name.endsWith(".Util")) return Language.class;
            throw new ClassNotFoundException(name);
        }
    }

    @BeforeEach
    void reset() {
        Language.value = "ru";
        Time.englishCalls = 0;
        Time.unsupported = Time.fail = false;
        Time.during = null;
        Time.lastArguments = null;
        Time.lastContext = null;
    }

    static Context context() throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        AgentIdentifierProbeContext context =
                (AgentIdentifierProbeContext)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(field.get(null), AgentIdentifierProbeContext.class);
        context.setPackageName(PhoneAgent.PHONE);
        return context;
    }

    @Test
    void unknownLanguageDelegatesSameTimestampContextAndCachedReferenceDates() throws Exception {
        Locale before = Locale.getDefault();
        PhoneDateFallback fallback = PhoneDateFallback.resolve(new Classes());
        Context context = context();
        int baseline = Time.englishCalls;
        PhoneDateFallback.Result result =
                fallback.evaluate("20240101T131415", "2024年01月02日", "2024年01月01日", context);
        assertTrue(result.replace);
        assertEquals("OEM yesterday", result.value);
        assertArrayEquals(
                new String[] {"20240101T131415", "2024-01-02", "2024-01-01"}, Time.lastArguments);
        assertSame(context, Time.lastContext);
        assertEquals(baseline + 1, Time.englishCalls);
        assertEquals(before, Locale.getDefault());
        assertEquals("ru", Language.value);
    }

    @Test
    void todayOldYearAndLeapDayPreserveOemEnglishFormattingWithoutNow() throws Exception {
        PhoneDateFallback fallback = PhoneDateFallback.resolve(new Classes());
        Context c = context();
        assertEquals(
                "13:14",
                fallback.evaluate("20240229T131415", "2024年02月29日", "2024年02月28日", c).value);
        assertEquals(
                "2023-12-31",
                fallback.evaluate("20231231T235959", "2024年01月02日", "2024年01月01日", c).value);
        assertEquals(
                "02-28",
                fallback.evaluate("20240228T000000", "2024年03月02日", "2024年03月01日", c).value);
    }

    @Test
    void chineseEnglishAndNullContextRetainOriginalWithoutEnglishDelegation() throws Exception {
        PhoneDateFallback fallback = PhoneDateFallback.resolve(new Classes());
        int baseline = Time.englishCalls;
        for (String language : new String[] {"en", "zh", null}) {
            Language.value = language;
            assertFalse(
                    fallback.evaluate("20240203T101112", "2024年02月05日", "2024年02月04日", context())
                            .replace);
        }
        Language.value = "ru";
        assertFalse(
                fallback.evaluate("20240203T101112", "2024年02月05日", "2024年02月04日", null).replace);
        assertEquals(baseline, Time.englishCalls);
    }

    @Test
    void malformedTimestampAndReferenceDatesNeverReachEnglishFormatter() throws Exception {
        PhoneDateFallback fallback = PhoneDateFallback.resolve(new Classes());
        int baseline = Time.englishCalls;
        Context c = context();
        for (String token :
                new String[] {
                    null,
                    "",
                    "20240203",
                    "20240203X101112",
                    "20230229T000000",
                    "19000229T000000",
                    "20241301T000000",
                    "20240100T000000",
                    "00000101T000000",
                    "20240101T240000",
                    "20240101T006000",
                    "20240101T000060"
                })
            assertFalse(fallback.evaluate(token, "2024年02月05日", "2024年02月04日", c).replace, token);
        for (String date :
                new String[] {
                    null,
                    "",
                    "2024-02-29",
                    "2023年02月29日",
                    "1900年02月29日",
                    "2024年13月01日",
                    "2024年02月00日"
                }) {
            assertFalse(fallback.evaluate("20240203T101112", date, "2024年02月04日", c).replace);
            assertFalse(fallback.evaluate("20240203T101112", "2024年02月05日", date, c).replace);
        }
        assertEquals(baseline, Time.englishCalls);
        assertTrue(fallback.evaluate("20000229T000000", "2000年03月02日", "2000年03月01日", c).replace);
    }

    @Test
    void nativeSetLocalePairInstallsNoDateCorrectionAndMixedShapesReject() throws Exception {
        Classes nativeShape = new Classes();
        nativeShape.first = nativeShape.second = NativeAdapter.class;
        assertNull(PhoneDateFallback.resolve(nativeShape));
        final Classes mixed = new Classes();
        mixed.first = NativeAdapter.class;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        PhoneDateFallback.resolve(mixed);
                    }
                });
        final Classes invalid = new Classes();
        invalid.first = invalid.second = InvalidAdapter.class;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        PhoneDateFallback.resolve(invalid);
                    }
                });
    }

    @Test
    void unsupportedOemFormatterBehaviorCannotAuthorizeDateHook() {
        Time.unsupported = true;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        PhoneDateFallback.resolve(new Classes());
                    }
                });
    }

    private static HookCallback callback(
            PhoneAgent agent, PhoneAgentTest.Fixture fixture, PhoneDateFallback dates) {
        HookHandle handle =
                fixture.context
                        .hooker()
                        .hook(dates.method, agent.dateHook(dates, fixture.context, 1));
        assertTrue(handle.installed());
        return fixture.callbacks.get(fixture.callbacks.size() - 1);
    }

    @Test
    void productionDateHookUsesNormalizedStaticArgumentsAndStopsWithCoreAgent() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.PHONE);
        PhoneAgent agent = new PhoneAgent();
        agent.start(
                fixture.context); // Missing optional OEM date classes do not disable core phone.
        PhoneDateFallback dates = PhoneDateFallback.resolve(new Classes());
        HookCallback callback = callback(agent, fixture, dates);
        Object[] args = {null, "20240203T101112", "2024年02月05日", "2024年02月04日", context()};
        assertEquals("02-03", callback.invoke(args));
        agent.stop();
        assertEquals("02月03日", callback.invoke(args));
        agent.start(fixture.context);
        assertEquals("02月03日", callback.invoke(args));
        agent.stop();
    }

    @Test
    void formatterFailureAndStopDuringDelegationRetainOriginal() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.PHONE);
        final PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        PhoneDateFallback dates = PhoneDateFallback.resolve(new Classes());
        HookCallback callback = callback(agent, fixture, dates);
        Object[] args = {null, "20240203T101112", "2024年02月05日", "2024年02月04日", context()};
        Time.fail = true;
        assertEquals("02月03日", callback.invoke(args));
        Time.fail = false;
        Time.during =
                new Runnable() {
                    public void run() {
                        agent.stop();
                    }
                };
        assertEquals("02月03日", callback.invoke(args));
        Time.during = null;
        agent.stop();
    }

    @Test
    void actualNativeBridgeThrowReturnsNoopAndLeavesCoreHooksActive() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.PHONE);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        try {
            PhoneDateFallback dates = PhoneDateFallback.resolve(new Classes());
            fixture.throwHook = fixture.callbacks.size() + 1;
            HookHandle handle =
                    fixture.context
                            .hooker()
                            .hook(dates.method, agent.dateHook(dates, fixture.context, 1));
            assertFalse(handle.installed());
            assertEquals(5, fixture.callbacks.size());
            assertEquals(0, fixture.removed);
            assertEquals(
                    "+7 001-23",
                    fixture.callbacks.get(0).invoke(new Object[] {null, " +7 001-23 "}));
        } finally {
            agent.stop();
        }
    }

    @Test
    void rejectedCoreUnhookStillFencesAnExistingDateCallback() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.PHONE);
        final PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        HookCallback date = callback(agent, fixture, PhoneDateFallback.resolve(new Classes()));
        Object[] args = {null, "20240203T101112", "2024年02月05日", "2024年02月04日", context()};
        assertEquals("02-03", date.invoke(args));
        // The manually installed date callback is not owned by agent.handles; reject core cleanup.
        fixture.rejectCleanup = true;
        try {
            assertThrows(
                    IllegalStateException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() {
                            agent.stop();
                        }
                    });
            assertEquals("02月03日", date.invoke(args));
        } finally {
            fixture.rejectCleanup = false;
            agent.stop();
        }
    }
}
