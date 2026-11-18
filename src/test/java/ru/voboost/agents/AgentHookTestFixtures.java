package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Map;

import org.json.JSONObject;

import ru.voboost.reflect.Reflect;

/** Test-only constructors for exact hook and resolved-binding boundaries. */
public final class AgentHookTestFixtures {
    public interface Recorder {
        void installed(Method target, HookCallback callback);

        void uninstalled(Member target);
    }

    private AgentHookTestFixtures() {}

    public static AgentContractResolvedBindings bindings(Map<String, Object> values) {
        return new AgentContractResolvedBindings(values);
    }

    public static HookEngine hookEngine(final Recorder recorder) {
        if (recorder == null) throw new IllegalArgumentException("hook-recorder-required");
        return new HookEngine(
                "hook-test",
                new HookEngine.NativeBridge() {
                    @Override
                    public Method hook(Member target, Object callback, Method callbackMethod) {
                        recorder.installed((Method) target, (HookCallback) callback);
                        return (Method) target;
                    }

                    @Override
                    public boolean unhook(Member target) {
                        recorder.uninstalled(target);
                        return true;
                    }
                });
    }

    public static AgentContext context(String agentId, HookEngine hookEngine) {
        try {
            java.lang.reflect.Constructor<AgentContext> constructor =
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
                    agentId,
                    new AgentConfig(new JSONObject(), true),
                    AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                    hookEngine,
                    new AgentScheduler(agentId),
                    new Reflect(),
                    null,
                    null,
                    null);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }
}
