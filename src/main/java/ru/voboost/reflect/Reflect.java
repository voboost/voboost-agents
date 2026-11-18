package ru.voboost.reflect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import ru.voboost.agents.AgentLog;

/**
 * Reflection facade replacing Frida's Java.use / getFieldValue / setFieldValue.
 * Tolerant methods catch and return null/propagate nothing rather than throw,
 * so a missing optional member in a stub (or a different ROM) does not crash
 * the agent. Required mutation paths use the fail-observable variants below.
 *
 * use(className) resolves in the target app's classloader (same walk as Hooker).
 */
public final class Reflect {
    private static final String TAG = "voboost-reflect";

    /** Class.forName in the target app's classloader. */
    public Class<?> use(String className) {
        ClassLoader cl = targetClassLoader();
        if (cl == null) {
            AgentLog.error(TAG, "use(" + className + ") unavailable: host loader pending");
            return null;
        }
        try {
            return Class.forName(className, false, cl);
        } catch (Throwable t) {
            AgentLog.error(TAG, "use(" + className + ") failed: " + t);
            return null;
        }
    }

    /** Get a field value (setAccessible + get). */
    @SuppressWarnings("unchecked")
    public <T> T getField(Object obj, String name) {
        try {
            Field f = findField(obj.getClass(), name);
            f.setAccessible(true);
            return (T) f.get(obj);
        } catch (Throwable t) {
            AgentLog.error(TAG, "getField(" + name + ") failed: " + t);
            return null;
        }
    }

    /** Set a field value. */
    public void setField(Object obj, String name, Object value) {
        try {
            Field f = findField(obj.getClass(), name);
            f.setAccessible(true);
            f.set(obj, value);
        } catch (Throwable t) {
            AgentLog.error(TAG, "setField(" + name + ") failed: " + t);
        }
    }

    /** Set a required field or fail observably; never converts mutation failure into success. */
    public void setFieldRequired(Object obj, String name, Object value) {
        try {
            Field f = findField(obj.getClass(), name);
            f.setAccessible(true);
            f.set(obj, value);
        } catch (Throwable t) {
            throw requiredFailure("setField", name, t);
        }
    }

    /** Get a static field value. */
    @SuppressWarnings("unchecked")
    public <T> T getStaticField(Class<?> cls, String name) {
        try {
            Field f = findField(cls, name);
            f.setAccessible(true);
            return (T) f.get(null);
        } catch (Throwable t) {
            AgentLog.error(TAG, "getStaticField(" + name + ") failed: " + t);
            return null;
        }
    }

    /** Reflective instance-method call. */
    public Object call(Object obj, String name, Object... args) {
        try {
            Method m = findMethod(obj.getClass(), name, args);
            m.setAccessible(true);
            return m.invoke(obj, args);
        } catch (Throwable t) {
            AgentLog.error(TAG, "call(" + name + ") failed: " + failureSummary(t));
            return null;
        }
    }

    /** Invoke a required mutator or fail observably; never returns a swallowed failure. */
    public Object callRequired(Object obj, String name, Object... args) {
        try {
            Method m = findMethod(obj.getClass(), name, args);
            m.setAccessible(true);
            return m.invoke(obj, args);
        } catch (Throwable t) {
            throw requiredFailure("call", name, t);
        }
    }

    /** New instance via the matching constructor. */
    public Object newInstance(String className, Object... args) {
        try {
            Class<?> cls = use(className);
            for (Constructor<?> c : cls.getDeclaredConstructors()) {
                if (matchTypes(c.getParameterTypes(), args)) {
                    c.setAccessible(true);
                    return c.newInstance(args);
                }
            }
        } catch (Throwable t) {
            AgentLog.error(TAG, "newInstance(" + className + ") failed: " + t);
        }
        return null;
    }

    private static Field findField(Class<?> cls, String name) throws NoSuchFieldException {
        while (cls != null) {
            try {
                return cls.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Method findMethod(Class<?> cls, String name, Object[] args)
            throws NoSuchMethodException {
        while (cls != null) {
            for (Method m : cls.getDeclaredMethods()) {
                if (m.getName().equals(name) && matchTypes(m.getParameterTypes(), args)) return m;
            }
            cls = cls.getSuperclass();
        }
        throw new NoSuchMethodException(name);
    }

    private static IllegalStateException requiredFailure(
            String operation, String name, Throwable failure) {
        Throwable cause = failure;
        if (failure instanceof InvocationTargetException
                && ((InvocationTargetException) failure).getCause() != null) {
            cause = ((InvocationTargetException) failure).getCause();
        }
        AgentLog.error(TAG, operation + "Required(" + name + ") failed: " + failureSummary(cause));
        return new IllegalStateException(operation + "Required(" + name + ") failed", cause);
    }

    private static boolean matchTypes(Class<?>[] pts, Object[] args) {
        if (pts.length != (args == null ? 0 : args.length)) return false;
        for (int i = 0; i < pts.length; i++) {
            Object a = args[i];
            if (a == null) continue;
            Class<?> unwrapped = primitiveWrap(pts[i]);
            if (!unwrapped.isInstance(a)) return false;
        }
        return true;
    }

    private static Class<?> primitiveWrap(Class<?> p) {
        if (p == int.class) return Integer.class;
        if (p == long.class) return Long.class;
        if (p == boolean.class) return Boolean.class;
        if (p == double.class) return Double.class;
        if (p == float.class) return Float.class;
        if (p == short.class) return Short.class;
        if (p == byte.class) return Byte.class;
        if (p == char.class) return Character.class;
        return p;
    }

    private static String failureSummary(Throwable failure) {
        Throwable current = failure;
        while (current instanceof InvocationTargetException
                && ((InvocationTargetException) current).getTargetException() != null) {
            current = ((InvocationTargetException) current).getTargetException();
        }
        return current.toString();
    }

    // ------------------------------------------------------------------
    // Target ClassLoader resolution (L2: single shared authority)
    // ------------------------------------------------------------------

    /**
     * The single host-loader authority for the whole agent runtime. The
     * native implant selects the provenance-verified host loader (bound
     * application / verified LoadedApk) and constructs our
     * InMemoryDexClassLoader with exactly that reference as the parent:
     * the parent of our own loader IS the native-selected host reference —
     * an identity link, not a name-based re-derivation, and never a reason
     * to search for the host again in each helper.
     */
    private static ClassLoader hostAuthority;

    /**
     * Returns the host app's ClassLoader selected at the injection boundary,
     * or {@code null} when no proven host loader exists yet.
     *
     * <p>There is deliberately NO fallback to the system ClassLoader and NO
     * app-class sentinel (the former androidx.fragment.app.Fragment probe):
     * a null return is a pending state the caller must surface as
     * pending/deferred, while a proven host that merely lacks a specific
     * class remains an honest per-contract unsupported. These states are
     * never mixed.
     */
    public static ClassLoader targetClassLoader() {
        if (hostAuthority != null) {
            return hostAuthority;
        }

        ClassLoader ours = Reflect.class.getClassLoader();
        String oursName = ours == null ? "null" : ours.getClass().getName();
        ClassLoader parent = ours != null ? ours.getParent() : null;
        AgentLog.info(
                TAG,
                "targetClassLoader: our loader="
                        + oursName
                        + " parent="
                        + (parent == null ? "null" : parent.getClass().getName()));

        if ("dalvik.system.InMemoryDexClassLoader".equals(oursName)
                && parent != null
                && parent != ours
                && !isBootLoader(parent)) {
            // Production topology: the implant loaded us through an
            // InMemoryDexClassLoader whose parent IS the native-selected host
            // reference.
            AgentLog.info(
                    TAG,
                    "targetClassLoader: authority = our loader's parent "
                            + "(native-selected host reference)");
            hostAuthority = parent;
            return hostAuthority;
        }

        // Provenance fallback: the bound application's own loader. Never the
        // system loader and never a name-based app-class sentinel.
        try {
            Class<?> activityThreadClass = Class.forName("android.app.ActivityThread");
            java.lang.reflect.Method currentAppMethod =
                    activityThreadClass.getDeclaredMethod("currentApplication");
            Object app = currentAppMethod.invoke(null);
            if (app != null) {
                Object resolved = app.getClass().getMethod("getClassLoader").invoke(app);
                ClassLoader loader =
                        resolved instanceof ClassLoader ? (ClassLoader) resolved : null;
                AgentLog.info(
                        TAG,
                        "targetClassLoader: application loader="
                                + (loader == null ? "null" : loader.getClass().getName()));
                if (loader != null && !isOurLoader(loader) && !isBootLoader(loader)) {
                    hostAuthority = loader;
                    return hostAuthority;
                }
            }
        } catch (Throwable t) {
            AgentLog.info(TAG, "targetClassLoader: application fallback failed: " + t);
        }

        // Non-production topologies (host-side test runners): mirror the
        // production parent relationship, then accept our own loader.
        if (parent != null && parent != ours && !isBootLoader(parent)) {
            AgentLog.info(
                    TAG,
                    "targetClassLoader: authority = our loader's parent "
                            + "(non-InMemory topology)");
            hostAuthority = parent;
            return hostAuthority;
        }
        if (ours != null && !isBootLoader(ours)) {
            AgentLog.info(
                    TAG,
                    "targetClassLoader: authority = our own loader "
                            + "(flat non-InMemory topology)");
            hostAuthority = ours;
            return hostAuthority;
        }

        AgentLog.info(
                TAG,
                "targetClassLoader: no proven host loader — pending (never the "
                        + "system loader)");
        return null;
    }

    /**
     * Identity check against our own dex loader. InMemoryDexClassLoader
     * extends BaseDexClassLoader directly (NOT DexClassLoader), so the only
     * reliable check is object identity with the loader that loaded
     * {@link Reflect}. It is a useful diagnostic, but it validates nothing
     * about any other candidate.
     */
    private static boolean isOurLoader(ClassLoader loader) {
        if (loader == null) return false;
        return loader == Reflect.class.getClassLoader();
    }

    /**
     * Check if a ClassLoader is the boot ClassLoader.
     */
    private static boolean isBootLoader(ClassLoader loader) {
        if (loader == null) return false;
        return loader.getClass().getName().contains("BootClassLoader");
    }
}
