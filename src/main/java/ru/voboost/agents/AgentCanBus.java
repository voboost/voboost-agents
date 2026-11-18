package ru.voboost.agents;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;

/** Initializes the OEM process-local CAN dependency without changing vehicle state. */
public final class AgentCanBus {
    private static final Map<Class<?>, Boolean> INITIALIZED = new WeakHashMap<>();

    private AgentCanBus() {}

    public static void prepare(AgentContext context, AgentContractBinding binding)
            throws Throwable {
        Method factory = binding.method("manager-factory");
        try {
            call(factory);
            return;
        } catch (IllegalStateException pending) {
            // The OEM no-argument factory requires its context overload first.
        }
        if (!binding.revalidate().sameContract()) {
            throw new IllegalStateException("canbus-contract-changed-before-initialization");
        }
        prepare(context.androidContext(), factory, binding.method("manager-initialize"));
    }

    static void prepare(Object context, Method factory, Method initialize) throws Throwable {
        try {
            call(factory);
            return;
        } catch (IllegalStateException pending) {
            // Keep readiness pending until the OEM connection is established.
        }
        if (context == null) throw new IllegalStateException("canbus-application-unavailable");
        synchronized (INITIALIZED) {
            if (!INITIALIZED.containsKey(factory.getDeclaringClass())) {
                Class<?> listenerType = initialize.getParameterTypes()[1];
                Object listener =
                        Proxy.newProxyInstance(
                                listenerType.getClassLoader(),
                                new Class<?>[] {listenerType},
                                new java.lang.reflect.InvocationHandler() {
                                    @Override
                                    public Object invoke(
                                            Object proxy, Method method, Object[] arguments) {
                                        if (method.getDeclaringClass() == Object.class) {
                                            if ("hashCode".equals(method.getName()))
                                                return System.identityHashCode(proxy);
                                            if ("equals".equals(method.getName()))
                                                return proxy == arguments[0];
                                            if ("toString".equals(method.getName()))
                                                return "Voboost CAN initialization";
                                        }
                                        return null;
                                    }
                                });
                if (call(initialize, context, listener) == null) {
                    throw new IllegalStateException("canbus-initialization-unavailable");
                }
                // OEM owns the singleton and this stateless callback for process lifetime.
                // Do not add another listener on every disconnected readiness retry.
                INITIALIZED.put(factory.getDeclaringClass(), Boolean.TRUE);
            }
        }
        call(factory);
    }

    private static Object call(Method method, Object... arguments) throws Throwable {
        try {
            return method.invoke(null, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }
}
