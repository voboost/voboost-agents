package ru.voboost.agents;

import android.content.Context;

import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.json.JSONObject;

/** Creates an explicit host fixture boundary without changing production injection discovery. */
public final class AgentFixtureContexts {
    public interface Hooks {
        Method hook(Member target, Object callback, Method callbackMethod);

        boolean unhook(Member target);
    }

    private AgentFixtureContexts() {}

    public static AgentContext create(
            String agentId,
            JSONObject config,
            AgentRuntimeFacts facts,
            Context androidContext,
            ClassLoader targetClassLoader,
            String processName) {
        return AgentContext.createFixture(
                agentId, config, facts, androidContext, targetClassLoader, processName);
    }

    /**
     * Explicit host fixture boundary with a TEST-OWNED deterministic
     * scheduler: injected through the same production createFixture hook
     * injection seam as createWithHooks injects the HookEngine (no
     * production test switches, production default unchanged).
     */
    public static AgentContext createDeterministic(
            String agentId,
            JSONObject config,
            AgentRuntimeFacts facts,
            Context androidContext,
            ClassLoader targetClassLoader,
            String processName,
            AgentScheduler scheduler) {
        if (scheduler == null) throw new IllegalArgumentException("fixture-scheduler-required");
        return AgentContext.createFixture(
                agentId,
                config,
                facts,
                androidContext,
                targetClassLoader,
                processName,
                new HookEngine(agentId),
                scheduler);
    }

    /** Test-owned hook engine and scheduler, through the same fixture boundary. */
    public static AgentContext createWithHookEngine(
            String agentId, JSONObject config, AgentRuntimeFacts facts, Context androidContext,
            ClassLoader targetClassLoader, String processName, HookEngine hookEngine,
            AgentScheduler scheduler) {
        return AgentContext.createFixture(agentId, config, facts, androidContext,
                targetClassLoader, processName, hookEngine, scheduler);
    }

    public static AgentContext createWithHooks(
            String agentId,
            JSONObject config,
            AgentRuntimeFacts facts,
            Context androidContext,
            ClassLoader targetClassLoader,
            String processName,
            final Hooks hooks) {
        if (hooks == null) throw new IllegalArgumentException("fixture-hooks-required");
        HookEngine hookEngine =
                new HookEngine(
                        agentId,
                        new HookEngine.NativeBridge() {
                            @Override
                            public Method hook(
                                    Member target, Object callback, Method callbackMethod) {
                                return hooks.hook(target, callback, callbackMethod);
                            }

                            @Override
                            public boolean unhook(Member target) {
                                return hooks.unhook(target);
                            }
                        });
        return AgentContext.createFixture(
                agentId,
                config,
                facts,
                androidContext,
                targetClassLoader,
                processName,
                hookEngine,
                new AgentScheduler(agentId));
    }

    /**
     * review-1530 G3: production-controller context factory bound to this
     * host fixture seam. Pass into the package-private
     * AgentRuntimeController constructor so the real agents run their FULL
     * successful lifecycle through the production controller path on the
     * host JVM (fault reporter and generation bookkeeping stay
     * production-owned inside the controller).
     */
    public static AgentRuntimeController.ContextFactory controllerFactoryWithHooks(
            final Context androidContext,
            final ClassLoader targetClassLoader,
            final String processName,
            final Hooks hooks) {
        if (hooks == null) throw new IllegalArgumentException("fixture-hooks-required");
        return new AgentRuntimeController.ContextFactory() {
            @Override
            public AgentContext create(
                    String agentId, JSONObject config, AgentRuntimeFacts runtimeFacts) {
                return createWithHooks(
                        agentId,
                        config,
                        runtimeFacts,
                        androidContext,
                        targetClassLoader,
                        processName,
                        hooks);
            }
        };
    }

    /**
     * review-1530 G3: package-private bridge into the AgentRuntimeController
     * test constructor (same package, source-shared through the root main
     * sourceSet) for test classes living in other packages.
     */
    public static AgentRuntimeController controllerWithHooks(
            String process,
            AgentRuntimeController.AgentResolver resolver,
            AgentRuntimeController.StatusPublisher statusPublisher,
            String generationId,
            String catalogSha256,
            Context androidContext,
            ClassLoader targetClassLoader,
            String processName,
            Hooks hooks) {
        return new AgentRuntimeController(
                process,
                resolver,
                statusPublisher,
                generationId,
                catalogSha256,
                controllerFactoryWithHooks(
                        androidContext, targetClassLoader, processName, hooks));
    }
}
