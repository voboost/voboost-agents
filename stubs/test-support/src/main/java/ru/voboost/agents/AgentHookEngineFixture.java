package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;

/**
 * Host fixture seam for a bare {@link HookEngine} driven by a test-owned
 * {@link AgentFixtureContexts.Hooks} recording bridge — the same NativeBridge
 * contract {@link AgentFixtureContexts#createWithHooks} routes through an
 * AgentContext, exposed without the context/scheduler machinery for agents
 * whose production install path takes only the engine (e.g. the keyboard
 * RU processKey hook).
 */
public final class AgentHookEngineFixture {
    private AgentHookEngineFixture() {}

    /** Installed host bridge: retains the original OEM method as its backup. */
    public static HookEngine passThrough() {
        return hookEngine(new AgentFixtureContexts.Hooks() {
            @Override public Method hook(Member target, Object callback, Method callbackMethod) {
                return (Method) target;
            }
            @Override public boolean unhook(Member target) { return true; }
        });
    }

    public static HookEngine hookEngine(final AgentFixtureContexts.Hooks hooks) {
        if (hooks == null) throw new IllegalArgumentException("fixture-hooks-required");
        return new HookEngine(
                "oem-fixture",
                new HookEngine.NativeBridge() {
                    @Override
                    public Method hook(Member target, Object callback, Method callbackMethod) {
                        return hooks.hook(target, callback, callbackMethod);
                    }

                    @Override
                    public boolean unhook(Member target) {
                        return hooks.unhook(target);
                    }
                });
    }
}
