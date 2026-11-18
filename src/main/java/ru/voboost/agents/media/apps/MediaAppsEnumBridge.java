package ru.voboost.agents.media.apps;

import java.lang.reflect.Field;

import ru.voboost.agents.*;

/** Process-local WECAR_FLOW bridge with exact OEM-default restoration. */
final class MediaAppsEnumBridge {
    private static final String BRIDGE_NAME = "WECAR_FLOW";
    private static final String CLIENT_ID = "android.media.AudioManager";
    private static final String[] MUTABLE_FIELDS = {
        "pageName", "servicePageName", "serviceName", "clientId"
    };

    private final Object bridge;
    private final Object[] defaults = new Object[MUTABLE_FIELDS.length];
    private MediaAppsAppCatalog.Entry selected;

    MediaAppsEnumBridge(Class<?> mediaEnumClass) {
        if (mediaEnumClass == null || !mediaEnumClass.isEnum()) {
            throw new IllegalArgumentException("media-enum-class-required");
        }
        bridge = enumConstant(mediaEnumClass, BRIDGE_NAME);
        for (int i = 0; i < MUTABLE_FIELDS.length; i++) {
            defaults[i] = read(bridge, MUTABLE_FIELDS[i]);
        }
    }

    synchronized Object enumValue() {
        return bridge;
    }

    synchronized MediaAppsAppCatalog.Entry selected() {
        return selected;
    }

    synchronized boolean matches(Object value) {
        return value != null && BRIDGE_NAME.equals(String.valueOf(value));
    }

    synchronized void select(MediaAppsAppCatalog.Entry entry) {
        if (entry == null) throw new IllegalArgumentException("media-app-required");
        String[] service = parseComponent(entry.serviceComponent());
        write(bridge, "pageName", entry.packageName());
        write(bridge, "servicePageName", service[0]);
        write(bridge, "serviceName", service[1]);
        write(bridge, "clientId", CLIENT_ID);
        selected = entry;
    }

    synchronized void restore() {
        for (int i = 0; i < MUTABLE_FIELDS.length; i++) {
            write(bridge, MUTABLE_FIELDS[i], defaults[i]);
        }
        selected = null;
    }

    private static Object enumConstant(Class<?> type, String name) {
        Object[] constants = type.getEnumConstants();
        if (constants != null) {
            for (Object constant : constants) {
                if (name.equals(String.valueOf(constant))) return constant;
            }
        }
        throw new IllegalStateException("missing-media-enum-" + name);
    }

    private static String[] parseComponent(String flattened) {
        int separator = flattened == null ? -1 : flattened.indexOf('/');
        if (separator <= 0 || separator == flattened.length() - 1) {
            throw new IllegalArgumentException("invalid-media-service-component");
        }
        String packageName = flattened.substring(0, separator);
        String className = flattened.substring(separator + 1);
        if (className.startsWith(".")) className = packageName + className;
        return new String[] {packageName, className};
    }

    private static Object read(Object target, String name) {
        try {
            Field field = field(target.getClass(), name);
            field.setAccessible(true);
            return field.get(target);
        } catch (Throwable failure) {
            throw new IllegalStateException("media-enum-read-" + name, failure);
        }
    }

    private static void write(Object target, String name, Object value) {
        try {
            Field field = field(target.getClass(), name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (Throwable failure) {
            throw new IllegalStateException("media-enum-write-" + name, failure);
        }
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
