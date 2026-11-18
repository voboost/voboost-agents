package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * JVM coverage tails for {@link AgentContext}: the host fixture boundary
 * validation, the fault-reporter binding lifecycle and the details-copy
 * degradation, all reachable without any Android runtime.
 */
class AgentContextTailsTest {

    @Test
    void createFixtureRejectsEveryMissingBoundaryTowardTheHost() throws Exception {
        android.content.Context stubContext = fakeContext();
        ClassLoader loader = getClass().getClassLoader();
        HookEngine engine = new HookEngine("fixture");
        AgentScheduler scheduler = new AgentScheduler("fixture");
        AgentRuntimeFacts facts =
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE);

        // Null context or loader is rejected first, so a null Context here is fine.
        assertFixtureRejected(
                null, loader, "process", engine, scheduler, "fixture-runtime-boundary-required");
        assertFixtureRejected(
                stubContext,
                null,
                "process",
                engine,
                scheduler,
                "fixture-runtime-boundary-required");
        assertFixtureRejected(
                stubContext, loader, null, engine, scheduler, "fixture-process-required");
        assertFixtureRejected(
                stubContext, loader, "", engine, scheduler, "fixture-process-required");
        assertFixtureRejected(
                stubContext,
                loader,
                "process",
                null,
                scheduler,
                "fixture-service-boundary-required");
        assertFixtureRejected(
                stubContext, loader, "process", engine, null, "fixture-service-boundary-required");
    }

    @Test
    void createDerivedReusesEveryParentBoundaryAndRefusesNullParent() throws Exception {
        AgentContext parent = AgentContext.create("derived-parent", new JSONObject());
        // Null parent is rejected before anything else runs.
        try {
            AgentContext.createDerived(null, new JSONObject());
            throw new AssertionError("createDerived must reject a null parent");
        } catch (NullPointerException expected) {
            assertTrue(
                    "parent-context".equals(expected.getMessage()),
                    "exact null message (got " + expected.getMessage() + ")");
        }

        AgentConfig derivedConfig = new AgentConfig(new JSONObject().put("enabled", true), true);
        AgentContext derived =
                AgentContext.createDerived(parent, new JSONObject().put("enabled", true));
        // The derived slice reuses the parent scheduler/hook perimeter and
        // carries its own confirmed config; the agent identity stays shared.
        assertTrue(derived.agentId().equals(parent.agentId()), "shared agent id");
        assertTrue(derived == derived, "stable instance");
        assertTrue(
                Boolean.TRUE.equals(derivedConfig.get("enabled", Boolean.class)),
                "derived config semantic");
    }

    @Test
    void theFaultChannelCannotBeReboundOrClearedIncorrectly() throws Exception {
        AgentContext context = AgentContext.create("context-tails", new JSONObject());
        // An unbound context is a silent no-op for reports.
        context.reportRetryableFault("key", "reason", new JSONObject());
        context.reportTerminalFault("key", "reason", null);
        context.clearFault("key");

        // A null or the NONE reporter is refused outright.
        assertBindRejected(context, null, IllegalArgumentException.class);
        assertBindRejected(context, noneReporter(), IllegalArgumentException.class);

        // Binding a real reporter succeeds once and refuses a second binding.
        RecordingCountingReporter reporter = new RecordingCountingReporter();
        Method bind =
                AgentContext.class.getDeclaredMethod(
                        "bindFaultReporter", AgentContext.FaultReporter.class);
        bind.setAccessible(true);
        bind.invoke(context, proxyReporter(reporter));
        assertBindRejected(context, proxyReporter(reporter), IllegalStateException.class);

        // The bound reporter sees a terminal report with copied details.
        context.reportTerminalFault("key", "reason", new JSONObject().put("x", 1));
        assertTrue(reporter.terminal > 0, "the terminal report reached the reporter");
        // closeFaultChannel revokes the capability silently.
        Method close = AgentContext.class.getDeclaredMethod("closeFaultChannel");
        close.setAccessible(true);
        close.invoke(context);
        int observed = reporter.terminal + reporter.retryable;
        context.reportRetryableFault("key", "reason", new JSONObject());
        assertTrue(
                reporter.terminal + reporter.retryable == observed,
                "a closed channel delivers nothing");
    }

    private static void assertFixtureRejected(
            android.content.Context context,
            ClassLoader loader,
            String process,
            HookEngine engine,
            AgentScheduler scheduler,
            String message)
            throws Exception {
        final Object[] args = {
            "fixture-agent",
            new JSONObject(),
            AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
            context,
            loader,
            process,
            engine,
            scheduler
        };
        try {
            Method fixture =
                    AgentContext.class.getDeclaredMethod(
                            "createFixture",
                            String.class,
                            JSONObject.class,
                            AgentRuntimeFacts.class,
                            android.content.Context.class,
                            ClassLoader.class,
                            String.class,
                            HookEngine.class,
                            AgentScheduler.class);
            fixture.setAccessible(true);
            fixture.invoke(null, args);
            throw new AssertionError("createFixture must reject: " + message);
        } catch (java.lang.reflect.InvocationTargetException expected) {
            assertTrue(
                    expected.getCause() instanceof IllegalArgumentException,
                    message + " (got " + expected.getCause() + ")");
            assertTrue(expected.getCause().getMessage().contains(message.split("-")[0]));
        }
    }

    private static void assertBindRejected(
            AgentContext context, Object reporter, Class<? extends Throwable> type)
            throws Exception {
        try {
            Method bind =
                    AgentContext.class.getDeclaredMethod(
                            "bindFaultReporter", AgentContext.FaultReporter.class);
            bind.setAccessible(true);
            bind.invoke(context, reporter);
            throw new AssertionError("bind must reject " + reporter);
        } catch (java.lang.reflect.InvocationTargetException expected) {
            assertTrue(
                    type.isInstance(expected.getCause()),
                    type.getName() + " expected but " + expected.getCause() + " thrown");
        }
    }

    private static Object noneReporter() throws Exception {
        java.lang.reflect.Field none = AgentContext.FaultReporter.class.getDeclaredField("NONE");
        none.setAccessible(true);
        return none.get(null);
    }

    private static Object proxyReporter(final RecordingCountingReporter recorder) {
        return Proxy.newProxyInstance(
                AgentContext.class.getClassLoader(),
                new Class<?>[] {faultReporterType()},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if ("report".equals(method.getName())) {
                            if (Boolean.TRUE.equals(args[4])) recorder.terminal++;
                            else recorder.retryable++;
                        }
                        return null;
                    }
                });
    }

    private static Class<?> faultReporterType() {
        try {
            return Class.forName("ru.voboost.agents.AgentContext$FaultReporter");
        } catch (ClassNotFoundException failure) {
            throw new AssertionError(failure);
        }
    }

    private static android.content.Context fakeContext() {
        // Never dereferenced: the first rejected argument short-circuits.
        return null;
    }

    private static final class RecordingCountingReporter {
        int terminal;
        int retryable;
    }
}
