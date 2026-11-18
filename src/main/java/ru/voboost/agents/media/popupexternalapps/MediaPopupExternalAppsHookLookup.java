package ru.voboost.agents.media.popupexternalapps;

import java.lang.reflect.Method;

/**
 * Android-free reflection lookup for the Island render contract. Kept separate
 * from {@link MediaPopupExternalAppsAgent} so plain-JVM unit tests can exercise
 * it without loading android.media classes.
 */
public final class MediaPopupExternalAppsHookLookup {
    private MediaPopupExternalAppsHookLookup() {}

    public static Method uniquePublicHierarchyMethod(
            Class<?> owner, String name, Class<?> parameterType) throws NoSuchMethodException {
        Method resolved = null;
        for (Method method : owner.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (!name.equals(method.getName())
                    || parameters.length != 1
                    || parameters[0] != parameterType) {
                continue;
            }
            if (resolved != null) throw new NoSuchMethodException("ambiguous-" + name);
            resolved = method;
        }
        return resolved;
    }
}
