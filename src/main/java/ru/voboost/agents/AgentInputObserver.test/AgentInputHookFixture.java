package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;

/** Real HookCallback execution with only the JNI hook installation replaced. */
public final class AgentInputHookFixture {
    public final Map<Method, HookCallback> hooks = new LinkedHashMap<>();
    public final java.util.Set<Method> failUnhookOnce = new java.util.HashSet<>();

    public static android.content.Context androidContext() {
        try {
            Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
            java.lang.reflect.Constructor<?> silent =
                    (java.lang.reflect.Constructor<?>)
                            factoryClass
                                    .getMethod(
                                            "newConstructorForSerialization",
                                            Class.class,
                                            java.lang.reflect.Constructor.class)
                                    .invoke(
                                            factory,
                                            AgentProbeContext.class,
                                            Object.class.getDeclaredConstructor());
            silent.setAccessible(true);
            return (android.content.Context) silent.newInstance();
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("observer-fixture-context", error);
        }
    }

    public AgentContext context(String source) {

        return AgentFixtureContexts.createWithHooks(
                source,
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                androidContext(),
                getClass().getClassLoader(),
                "fixture",
                new AgentFixtureContexts.Hooks() {
                    @Override
                    public Method hook(Member target, Object callback, Method callbackMethod) {
                        hooks.put((Method) target, (HookCallback) callback);
                        return (Method) target;
                    }

                    @Override
                    public boolean unhook(Member target) {
                        if (failUnhookOnce.remove(target))
                            throw new IllegalStateException("fixture-unhook");
                        hooks.remove(target);
                        return true;
                    }
                });
    }

    public Object invoke(Method method, Object... arguments) throws Throwable {
        return hooks.get(method).invoke(arguments);
    }
}
