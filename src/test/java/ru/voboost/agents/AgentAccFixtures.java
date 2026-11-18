package ru.voboost.agents;

import java.lang.reflect.Constructor;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.json.JSONObject;

import ru.voboost.reflect.Reflect;

/** Test-only ACC API and installed hook bridge for host lifecycle doubles. */
public final class AgentAccFixtures {
    public static final class Listener {
        public Listener() {}

        public void onAccStateChanged(int value) {}
    }

    public static Object getInstance() {
        return new Object();
    }

    public static int getAccStatus() {
        return 2;
    }

    public static void registerCanBusListener(Object listener) {}

    public static void unregisterCanBusListener(Object listener) {}

    public static Method method(String name) throws NoSuchMethodException {
        if ("getAccStatus".equals(name)) return AgentAccFixtures.class.getMethod(name);
        if ("onAccStateChanged".equals(name)) return Listener.class.getMethod(name, int.class);
        return AgentAccFixtures.class.getMethod(name, Object.class);
    }

    public static AgentContractBinding binding() throws Exception {
        java.util.Map<String, Object> handles = new java.util.LinkedHashMap<>();
        handles.put("manager-factory", AgentAccFixtures.class.getMethod("getInstance"));
        handles.put("listener-constructor", Listener.class.getConstructor());
        handles.put("listener-register", method("registerCanBusListener"));
        handles.put("listener-unregister", method("unregisterCanBusListener"));
        handles.put("acc-get", method("getAccStatus"));
        handles.put("acc-callback", method("onAccStateChanged"));
        return AgentContractBindingFixtures.binding(handles);
    }

    public static HookEngine hooker(String source) {
        return new HookEngine(
                source,
                new HookEngine.NativeBridge() {
                    @Override
                    public Method hook(Member target, Object callback, Method callbackMethod) {
                        return (Method) target;
                    }

                    @Override
                    public boolean unhook(Member target) {
                        return true;
                    }
                });
    }

    public static AgentContext context() throws Exception {
        return context(hooker("acc-test"));
    }

    public static AgentContext context(HookEngine hooker) throws Exception {
        Constructor<AgentContext> constructor =
                AgentContext.class.getDeclaredConstructor(
                        String.class,
                        AgentConfig.class,
                        AgentRuntimeFacts.class,
                        HookEngine.class,
                        AgentScheduler.class,
                        Reflect.class,
                        android.content.Context.class,
                        ClassLoader.class,
                        String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(
                "acc-test",
                new AgentConfig(new JSONObject(), true),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                hooker,
                new AgentScheduler("acc-test"),
                new Reflect(),
                null,
                AgentAccFixtures.class.getClassLoader(),
                "com.qinggan.systemservice");
    }
}
