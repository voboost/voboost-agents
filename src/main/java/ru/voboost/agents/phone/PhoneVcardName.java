package ru.voboost.agents.phone;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Free A11 Barrot producer: use structured N fields, never split flattened display names. */
final class PhoneVcardName {
    final Method method;
    private final Method nameData;
    private final Method[] fields;

    private PhoneVcardName(Method method, Method nameData, Method[] fields) {
        this.method = method;
        this.nameData = nameData;
        this.fields = fields;
    }

    static PhoneVcardName resolve(ClassLoader loader) throws Exception {
        Class<?> entry = Class.forName("com.android.vcard.VCardEntry", false, loader);
        Class<?> owner =
                Class.forName(
                        "com.barrot.bluetooth.pbapclient.BrtPullContactRequest", false, loader);
        Method producer = owner.getDeclaredMethod("buildDisplayName", entry);
        if (!Modifier.isStatic(producer.getModifiers()) || producer.getReturnType() != String.class)
            throw new IllegalStateException("phone-vcard-producer-descriptor");
        Method data = entry.getMethod("getNameData");
        if (!data.getReturnType().getName().equals("com.android.vcard.VCardEntry$NameData"))
            throw new IllegalStateException("phone-vcard-name-descriptor");
        String[] names = {
            "getFormatted", "getPrefix", "getGiven", "getMiddle", "getFamily", "getSuffix"
        };
        Method[] getters = new Method[names.length];
        for (int i = 0; i < names.length; i++) {
            getters[i] = data.getReturnType().getMethod(names[i]);
            if (Modifier.isStatic(getters[i].getModifiers())
                    || getters[i].getReturnType() != String.class)
                throw new IllegalStateException("phone-vcard-component-descriptor");
        }
        return new PhoneVcardName(producer, data, getters);
    }

    String format(Object entry) throws Exception {
        if (entry == null) return null;
        Object data = nameData.invoke(entry);
        if (data == null) return null;
        String[] parts = new String[fields.length];
        for (int i = 0; i < fields.length; i++) parts[i] = (String) fields[i].invoke(data);
        return components(parts);
    }

    static String components(String[] parts) {
        // An explicit FN and CJK ordering belong to OEM. Only repair separated N fields.
        if (parts[0] != null && !parts[0].trim().isEmpty()) return null;
        StringBuilder result = new StringBuilder();
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i] == null ? "" : parts[i].trim();
            if (java.util.regex.Pattern.compile(".*[\u4e00-\u9fff].*").matcher(part).matches())
                return null;
            if (part.isEmpty()) continue;
            if (result.length() > 0) result.append(' ');
            result.append(part);
        }
        return result.length() == 0 ? null : result.toString();
    }
}
