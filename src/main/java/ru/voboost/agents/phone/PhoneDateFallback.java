package ru.voboost.agents.phone;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

import android.content.Context;

/** A process-local adapter for the OEM date formatter, never a system locale override. */
final class PhoneDateFallback {
    interface Classes {
        Class<?> type(String name) throws ClassNotFoundException;
    }

    static final class Result {
        static final Result ORIGINAL = new Result(false, null);
        final boolean replace;
        final String value;

        Result(boolean replace, String value) {
            this.replace = replace;
            this.value = value;
        }
    }

    final Method method;
    private final Method english;
    private final Method convert;
    private final Method language;

    private PhoneDateFallback(Method method, Method english, Method convert, Method language) {
        this.method = method;
        this.english = english;
        this.convert = convert;
        this.language = language;
    }

    static PhoneDateFallback resolve(final ClassLoader loader) throws Exception {
        return resolve(
                new Classes() {
                    @Override
                    public Class<?> type(String name) throws ClassNotFoundException {
                        return Class.forName(name, false, loader);
                    }
                });
    }

    /** Both retained native setLocale adapters already choose English for unknown languages. */
    static PhoneDateFallback resolve(Classes classes) throws Exception {
        boolean first = adapter(classes.type(PhoneAgent.PHONE + ".adapter.CallInfoNewAdapter"));
        boolean second =
                adapter(
                        classes.type(
                                PhoneAgent.PHONE + ".adapter.CallMatchContactOrRecordAdapter"));
        if (first != second) throw new IllegalStateException("phone-date-mixed-adapters");
        if (first) return null;
        Class<?> utils = classes.type(PhoneAgent.PHONE + ".util.TimeUtils");
        Class<?> locale = classes.type(PhoneAgent.PHONE + ".util.Util");
        Field format = locale.getDeclaredField("DATE_FORMAT");
        if (format.getType() != String.class
                || !Modifier.isPublic(format.getModifiers())
                || !Modifier.isStatic(format.getModifiers())
                || !Modifier.isFinal(format.getModifiers())
                || !"yyyy-MM-dd".equals(format.get(null)))
            throw new IllegalStateException("phone-date-format-unsupported");
        Class<?>[] arguments = {String.class, String.class, String.class, Context.class};
        PhoneDateFallback selected =
                new PhoneDateFallback(
                        staticString(utils, "showTime", arguments),
                        staticString(utils, "showEnTime", arguments),
                        staticString(utils, "convertEnDay", String.class),
                        staticString(locale, "getLanguage", Context.class));
        // Fixed old dates avoid both now and the yesterday resource branch; these are pure OEM
        // calls.
        if (!"2000-02-29".equals(selected.convert.invoke(null, "20000229T000000"))
                || !"02月03日"
                        .equals(
                                selected.method.invoke(
                                        null,
                                        "20010203T101112",
                                        "2001年02月05日",
                                        "2001年02月04日",
                                        null))
                || !"02-03"
                        .equals(
                                selected.english.invoke(
                                        null, "20010203T101112", "2001-02-05", "2001-02-04", null)))
            throw new IllegalStateException("phone-date-behavior-unsupported");
        return selected;
    }

    private static boolean adapter(Class<?> owner) throws Exception {
        for (String name : new String[] {"locale", "beforeDate", "currentDate"}) {
            Field field = owner.getDeclaredField(name);
            if (field.getType() != String.class || Modifier.isStatic(field.getModifiers()))
                throw new IllegalStateException("phone-date-adapter-field");
        }
        Field context = owner.getDeclaredField("mContext");
        if (context.getType() != Context.class || Modifier.isStatic(context.getModifiers()))
            throw new IllegalStateException("phone-date-adapter-context");
        instanceVoid(owner.getDeclaredMethod("setList", List.class));
        Method nativeLocale;
        try {
            nativeLocale = owner.getDeclaredMethod("setLocale");
        } catch (NoSuchMethodException legacy) {
            return false;
        }
        instanceVoid(nativeLocale);
        return true;
    }

    private static void instanceVoid(Method method) {
        if (!Modifier.isPublic(method.getModifiers())
                || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != Void.TYPE)
            throw new IllegalStateException("phone-date-adapter-method");
    }

    private static Method staticString(Class<?> owner, String name, Class<?>... arguments)
            throws Exception {
        Method method = owner.getDeclaredMethod(name, arguments);
        if (!Modifier.isPublic(method.getModifiers())
                || !Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != String.class)
            throw new IllegalStateException("phone-date-method-unsupported");
        return method;
    }

    Result evaluate(String timestamp, String current, String before, Context context)
            throws Exception {
        if (context == null || !validTimestamp(timestamp)) return Result.ORIGINAL;
        Object observed = language.invoke(null, context);
        if (!(observed instanceof String) || "en".equals(observed) || "zh".equals(observed))
            return Result.ORIGINAL;
        String currentToken = reference(current), beforeToken = reference(before);
        if (currentToken == null || beforeToken == null) return Result.ORIGINAL;
        String englishCurrent = (String) convert.invoke(null, currentToken);
        String englishBefore = (String) convert.invoke(null, beforeToken);
        if (!sameDate(currentToken, englishCurrent) || !sameDate(beforeToken, englishBefore))
            throw new IllegalStateException("phone-date-reference-conversion");
        return new Result(
                true,
                (String) english.invoke(null, timestamp, englishCurrent, englishBefore, context));
    }

    private static boolean sameDate(String token, String formatted) {
        return (token.substring(0, 4) + "-" + token.substring(4, 6) + "-" + token.substring(6, 8))
                .equals(formatted);
    }

    private static String reference(String date) {
        if (date == null || !date.matches("[0-9]{4}年[0-9]{2}月[0-9]{2}日")) return null;
        String token =
                date.substring(0, 4) + date.substring(5, 7) + date.substring(8, 10) + "T000000";
        return validTimestamp(token) ? token : null;
    }

    private static boolean validTimestamp(String value) {
        if (value == null || !value.matches("[0-9]{8}T[0-9]{6}")) return false;
        int year = Integer.parseInt(value.substring(0, 4)),
                month = Integer.parseInt(value.substring(4, 6));
        int day = Integer.parseInt(value.substring(6, 8));
        if (year == 0 || month < 1 || month > 12 || day < 1) return false;
        int[] days = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
        if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) days[1] = 29;
        return day <= days[month - 1]
                && Integer.parseInt(value.substring(9, 11)) < 24
                && Integer.parseInt(value.substring(11, 13)) < 60
                && Integer.parseInt(value.substring(13, 15)) < 60;
    }
}
