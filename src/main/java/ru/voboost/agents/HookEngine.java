package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LSPlant facade. Resolves methods on the target app's classes and hooks
 * them with before/after semantics (Xposed-style). Backed by {@link HookNative}
 * (native -> lsplant::Hook/UnHook in libimplant.so).
 *
 * Member is java.lang.reflect.Member (Method or Constructor); LSPlant hooks
 * both, so we don't narrow to Method.
 */
public final class HookEngine {
    private static final String TAG = "voboost-hooker";
    private final String source;
    private final NativeBridge nativeBridge;

    interface NativeBridge {
        Method hook(Member target, Object callback, Method callbackMethod);

        boolean unhook(Member target);
    }

    private static final NativeBridge JNI =
            new NativeBridge() {
                @Override
                public Method hook(Member target, Object callback, Method callbackMethod) {
                    return HookNative.nativeHook(target, callback, callbackMethod);
                }

                @Override
                public boolean unhook(Member target) {
                    return HookNative.nativeUnhook(target);
                }
            };

    public HookEngine() {
        this(TAG);
    }

    public HookEngine(String source) {
        this(source, JNI);
    }

    HookEngine(String source, NativeBridge nativeBridge) {
        this.source = source == null || source.isEmpty() ? TAG : source;
        this.nativeBridge = nativeBridge == null ? JNI : nativeBridge;
    }

    /** No-op HookHandle returned when a hook target is missing or fails. */
    private static final HookHandle NOOP =
            new HookHandle() {
                public boolean installed() {
                    return false;
                }

                public void unhook() {}
            };

    /**
     * Resolve a method on a class in the target app's classloader.
     * @param className fully-qualified, e.g. "com.qinggan.app.vehiclesetting.CarSettingActivity"
     * @param name       method name, e.g. "onCreate"
     * @param paramTypes parameter type names (e.g. "android.os.Bundle"); empty for no-args
     */

    /** Map a parameter type name to its Class, resolving JVM primitives. */
    private static Class<?> resolveParameterType(String name, ClassLoader cl)
            throws ClassNotFoundException {
        if ("boolean".equals(name)) return Boolean.TYPE;
        if ("byte".equals(name)) return Byte.TYPE;
        if ("char".equals(name)) return Character.TYPE;
        if ("short".equals(name)) return Short.TYPE;
        if ("int".equals(name)) return Integer.TYPE;
        if ("long".equals(name)) return Long.TYPE;
        if ("float".equals(name)) return Float.TYPE;
        if ("double".equals(name)) return Double.TYPE;
        if ("void".equals(name)) return Void.TYPE;
        if (name.endsWith("[]")) {
            Class<?> component = resolveParameterType(name.substring(0, name.length() - 2), cl);
            return java.lang.reflect.Array.newInstance(component, 0).getClass();
        }
        return Class.forName(name, false, cl);
    }

    private static String descriptorFor(Class<?> type) {
        if (type == Boolean.TYPE) return "Z";
        if (type == Byte.TYPE) return "B";
        if (type == Character.TYPE) return "C";
        if (type == Short.TYPE) return "S";
        if (type == Integer.TYPE) return "I";
        if (type == Long.TYPE) return "J";
        if (type == Float.TYPE) return "F";
        if (type == Double.TYPE) return "D";
        return "L" + type.getName().replace('.', '/') + ";";
    }

    public Member method(String className, String name, Object... paramTypes) {
        AgentDiagnostics.debug(
                source,
                "hook.resolve",
                "requested",
                "class",
                className,
                "method",
                name,
                "parameters",
                paramTypes == null ? 0 : paramTypes.length);
        try {
            ClassLoader cl = targetClassLoader();
            Class<?> cls = Class.forName(className, false, cl);
            int n = paramTypes == null ? 0 : paramTypes.length;
            Class<?>[] pts = new Class<?>[n];
            for (int i = 0; i < n; i++) {
                Object t = paramTypes[i];
                if (t instanceof Class) pts[i] = (Class<?>) t;
                else pts[i] = resolveParameterType(String.valueOf(t), cl);
            }
            try {
                Member resolved = cls.getDeclaredMethod(name, pts);
                AgentDiagnostics.debug(
                        source, "hook.resolve", "resolved", "target", resolved.toString());
                return resolved;
            } catch (NoSuchMethodException e) {
                Member resolved = cls.getMethod(name, pts);
                AgentDiagnostics.debug(
                        source, "hook.resolve", "resolved", "target", resolved.toString());
                return resolved;
            }
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    source,
                    "hook.resolve",
                    "failed",
                    "class",
                    className,
                    "method",
                    name,
                    "exception",
                    AgentDiagnostics.failureClass(t),
                    "message",
                    AgentDiagnostics.failureMessage(t));
            return null;
        }
    }

    /**
     * Hook target with before/after. The original runs unless before() short-circuits.
     */
    public HookHandle hook(Member target, HookMethod cb) {
        if (target == null) {
            AgentDiagnostics.error(source, "hook.install", "missing-target");
            return NOOP;
        }
        String targetIdentity = target.toString();
        AgentDiagnostics.debug(source, "hook.install", "requested", "target", targetIdentity);
        try {
            AgentDiagnostics.debug(
                    source,
                    "hook.install.frontier",
                    "callback-construction-enter",
                    "target",
                    targetIdentity);
            HookCallback hookObj = new HookCallback(cb, target);
            AgentDiagnostics.debug(
                    source,
                    "hook.install.frontier",
                    "callback-construction-complete",
                    "target",
                    targetIdentity);
            AgentDiagnostics.debug(
                    source,
                    "hook.install.frontier",
                    "callback-method-lookup-enter",
                    "target",
                    targetIdentity);
            Method callbackMethod = HookCallback.class.getMethod("invoke", Object[].class);
            AgentDiagnostics.debug(
                    source,
                    "hook.install.frontier",
                    "callback-method-lookup-complete",
                    "target",
                    targetIdentity);
            AgentDiagnostics.debug(
                    source,
                    "hook.install.frontier",
                    "native-bridge-enter",
                    "target",
                    targetIdentity);
            Method backup = nativeBridge.hook(target, hookObj, callbackMethod);
            AgentDiagnostics.debug(
                    source,
                    "hook.install.frontier",
                    "native-bridge-returned",
                    "target",
                    targetIdentity,
                    "has_backup",
                    backup != null);
            if (backup == null) {
                AgentDiagnostics.error(
                        source,
                        "hook.install",
                        "failed",
                        "target",
                        target.toString(),
                        "reason",
                        "missing-backup");
                return NOOP;
            }
            hookObj.setBackup(backup);
            AgentDiagnostics.info(source, "hook.install", "installed", "target", target.toString());
            AtomicBoolean installed = new AtomicBoolean(true);
            return new HookHandle() {
                public boolean installed() {
                    return installed.get();
                }

                public synchronized void unhook() {
                    if (!installed.get()) return;
                    AgentDiagnostics.debug(
                            source, "hook.uninstall", "requested", "target", target.toString());
                    try {
                        if (!nativeBridge.unhook(target)) {
                            AgentDiagnostics.error(
                                    source,
                                    "hook.uninstall",
                                    "cleanup-pending",
                                    "target",
                                    target.toString(),
                                    "reason",
                                    "native-unhook-rejected");
                            throw new IllegalStateException("agent-hook-cleanup-pending");
                        }
                        installed.set(false);
                        AgentDiagnostics.info(
                                source, "hook.uninstall", "complete", "target", target.toString());
                    } catch (Throwable t) {
                        AgentDiagnostics.error(
                                source,
                                "hook.uninstall",
                                "failed",
                                "target",
                                target.toString(),
                                "exception",
                                AgentDiagnostics.failureClass(t),
                                "message",
                                AgentDiagnostics.failureMessage(t));
                        if (t instanceof RuntimeException) throw (RuntimeException) t;
                        if (t instanceof Error) throw (Error) t;
                        throw new IllegalStateException("native hook cleanup failed", t);
                    }
                }
            };
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    source,
                    "hook.install",
                    "failed",
                    "target",
                    target.toString(),
                    "exception",
                    AgentDiagnostics.failureClass(t),
                    "message",
                    AgentDiagnostics.failureMessage(t));
            return NOOP;
        }
    }

    /** Sugar: replace the method entirely (original NOT called). */
    public HookHandle replace(Member target, HookReplacer r) {
        if (target == null) return NOOP;
        HookMethod cb =
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) throws Throwable {
                        p.setResult(r.replace(p));
                    }
                };
        return hook(target, cb);
    }

    /** Resolve the classloader of the target app (the one we were injected
     * into), or null while no proven host loader exists. There is no system
     * loader fallback: a null return is a pending state, and hook resolution
     * must fail honestly rather than resolve through an unrelated loader. */
    private static ClassLoader targetClassLoader() {
        return ru.voboost.reflect.Reflect.targetClassLoader();
    }
}
