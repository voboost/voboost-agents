package ru.voboost.agents.phone;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

/** Fallback for the cluster producer's exact-number contact lookup. */
final class PhonePolicyLookup {
    static final int MAX_ROWS = 4096;
    final Method method;
    private final Field context;

    private PhonePolicyLookup(Method method, Field context) {
        this.method = method;
        this.context = context;
    }

    static PhonePolicyLookup resolve(ClassLoader loader, String owner) throws Exception {
        Class<?> type = Class.forName(owner, false, loader);
        Method method = type.getDeclaredMethod("getContactWithNumber", String.class);
        Field context = type.getDeclaredField("mContext");
        if (!Modifier.isPublic(method.getModifiers())
                || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != String.class
                || Modifier.isStatic(context.getModifiers())
                || context.getType() != Context.class)
            throw new IllegalStateException("phone-policy-descriptor");
        context.setAccessible(true);
        return new PhonePolicyLookup(method, context);
    }

    String find(Object receiver, String number) throws IllegalAccessException {
        if (PhoneLookup.key(number).isEmpty()) return null;
        Context host = (Context) context.get(receiver);
        if (host == null) return null;
        try (Cursor cursor =
                host.getContentResolver()
                        .query(
                                Uri.parse("content://com.qinggan.bluetoothphone/contactsinfo/"),
                                new String[] {"name", "number"},
                                null,
                                null,
                                null)) {
            return find(cursor, number);
        } catch (RuntimeException unavailable) {
            // Contact data and provider exception text must not enter diagnostics.
            return null;
        }
    }

    static String find(Cursor cursor, String number) {
        String key = PhoneLookup.key(number);
        if (cursor == null || key.isEmpty()) return null;
        int nameColumn = cursor.getColumnIndex("name");
        int numberColumn = cursor.getColumnIndex("number");
        if (nameColumn < 0 || numberColumn < 0) return null;
        String result = null;
        int count = 0;
        while (cursor.moveToNext()) {
            if (++count > MAX_ROWS) return null;
            if (!key.equals(PhoneLookup.key(cursor.getString(numberColumn)))) continue;
            String name = cursor.getString(nameColumn);
            if (name == null || name.isEmpty()) continue;
            if (result != null && !result.equals(name)) return null;
            result = name;
        }
        return result;
    }
}
