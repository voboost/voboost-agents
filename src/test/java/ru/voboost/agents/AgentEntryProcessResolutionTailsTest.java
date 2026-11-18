package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * JVM coverage tails for {@link AgentEntry}: the real platform process-name
 * probe (Process.myProcessName -> ActivityThread fallback -> /proc/self/cmdline)
 * and the default resolver/status-sink plumbing that production installs.
 */
class AgentEntryProcessResolutionTailsTest {

    @BeforeEach
    void resetFixture() throws Exception {
        setField("initialized", Boolean.FALSE);
        setField("controller", null);
        setField("controllerPublisher", null);
        setField("retiringController", null);
        setField("retiringPublisher", null);
        setField("pendingDesiredJson", null);
        setField("pendingInitRequested", Boolean.FALSE);
        setField("runtimeGeneration", Long.valueOf(0L));
        setField("generationId", null);
        setField("catalogSha256", null);
        setField("handoffObserver", null);
        setField("statusQueueObserver", null);
        AgentEntry.registerGeneration("generation", "catalog");
    }

    @AfterEach
    void clearFixture() throws Exception {
        AgentEntry.stopRuntime();
        AgentRegistry.clear();
        setField("initialized", Boolean.FALSE);
        setField("controller", null);
        setField("controllerPublisher", null);
        setField("retiringController", null);
        setField("retiringPublisher", null);
        setField("pendingDesiredJson", null);
        setField("pendingInitRequested", Boolean.FALSE);
        setField("runtimeGeneration", Long.valueOf(0L));
        setField("generationId", null);
        setField("catalogSha256", null);
        setField("handoffObserver", null);
        setField("statusQueueObserver", null);
    }

    @Test
    void theDefaultResolverProbesTheRealPlatformProcessNameDegradingGracefully() throws Exception {
        // The production resolver delegates to platformProcessName(); on the
        // host JVM every platform lookup degrades (Process.myProcessName is
        // a Stub! throw, ActivityThread is an ANR-side class, /proc is a
        // Linux-only path) so the probe falls through every layer and
        // returns null without throwing — the exact fail-closed contract.
        setDefaultResolver();
        Method platform = AgentEntry.class.getDeclaredMethod("platformProcessName");
        platform.setAccessible(true);
        String process = (String) platform.invoke(null);
        // On a Linux CI host the cmdline layer may genuinely answer; the
        // contract under test is only "never throws, never blocks".
        assertTrue(process == null || !process.isEmpty(), "a probe result is null or well-formed");

        Method resolve = AgentEntry.class.getDeclaredMethod("resolveProcessName");
        resolve.setAccessible(true);
        String viaResolver = (String) resolve.invoke(null);
        assertEquals(process, viaResolver, "the default resolver mirrors the platform probe");
    }

    @Test
    void theDefaultStatusSinkPublishesThroughTheTransportUnharmed() throws Exception {
        // The production status sink forwards an innocuous document through
        // AgentStatusTransport.publish; on the JVM the transport must not
        // throw for a well-formed document.
        Object sink = field("statusSink");
        Method publish = sink.getClass().getMethod("publish", AgentStatusDocument.class);
        publish.setAccessible(true);
        AgentStatusDocument document =
                new AgentStatusDocument(
                        "test.process",
                        "generation",
                        "catalog",
                        1L,
                        java.util.Collections.<AgentStatusDocument.Entry>emptyList());
        publish.invoke(sink, document);
    }

    private static void setDefaultResolver() throws Exception {
        // Reinstate the production anonymous resolver (lane 52-57) that the
        // other suites replace with fixed stubs.
        Object production =
                Class.forName("ru.voboost.agents.AgentEntry$1")
                        .getDeclaredConstructor()
                        .newInstance();
        Field field = AgentEntry.class.getDeclaredField("processNameResolver");
        field.setAccessible(true);
        field.set(null, production);
    }

    private static void setField(String name, Object value) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static Object field(String name) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }
}
