package ru.voboost.agents.phone;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Comparison-only compatibility with the stock lossy phone-number keys. */
final class PhoneLookup {
    final Method method;
    private final Field values;
    private final Field number;
    private final boolean contacts;

    private PhoneLookup(Method method, Field values, Field number, boolean contacts) {
        this.method = method;
        this.values = values;
        this.number = number;
        this.contacts = contacts;
    }

    static PhoneLookup resolve(ClassLoader loader, String owner, boolean contacts)
            throws Exception {
        Class<?> type = Class.forName(owner, false, loader);
        Method method = type.getDeclaredMethod("isHasNumber", String.class);
        if (!Modifier.isPublic(method.getModifiers())
                || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != Boolean.TYPE)
            throw new IllegalStateException("phone-lookup-descriptor");
        Field values = type.getField(contacts ? "numbers" : "number");
        if (Modifier.isStatic(values.getModifiers())
                || values.getType() != (contacts ? List.class : String.class))
            throw new IllegalStateException("phone-lookup-field");
        Field number =
                contacts
                        ? Class.forName(
                                        "com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber",
                                        false,
                                        loader)
                                .getField("number")
                        : null;
        if (number != null
                && (number.getType() != String.class || Modifier.isStatic(number.getModifiers())))
            throw new IllegalStateException("phone-lookup-number-field");
        return new PhoneLookup(method, values, number, contacts);
    }

    boolean matches(Object receiver, String incoming) throws IllegalAccessException {
        String key = key(incoming);
        if (key.isEmpty()) return false;
        Object value = values.get(receiver);
        if (!contacts) return key.equals(key((String) value));
        if (value == null) return false;
        for (Object item : (List<?>) value) {
            if (item != null && key.equals(key((String) number.get(item)))) return true;
        }
        return false;
    }

    static String key(String number) {
        if (number == null) return "";
        StringBuilder normalized = new StringBuilder(number.length());
        for (int index = 0; index < number.length(); index++) {
            char symbol = number.charAt(index);
            if (symbol == '-'
                    || symbol == '('
                    || symbol == ')'
                    || Character.isWhitespace(symbol)
                    || Character.isSpaceChar(symbol)) continue;
            normalized.append(symbol);
        }
        String key = normalized.toString();
        if (key.startsWith("+86") && key.length() > 3) key = key.substring(3);
        else if (key.startsWith("+")) key = key.substring(1);
        return key;
    }
}
