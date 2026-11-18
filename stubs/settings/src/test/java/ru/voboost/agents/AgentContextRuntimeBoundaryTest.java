package ru.voboost.agents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import android.content.Context;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.Before;
import org.junit.After;
import java.lang.reflect.Field;
import ru.voboost.reflect.Reflect;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Validate host provenance and malformed callback details with a real Android context. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class AgentContextRuntimeBoundaryTest {
    private Field authority;
    private Object previous;
    @Before
    public void bindProvenFixtureHostLoader() throws Exception {
        authority = Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        previous = authority.get(null);
        authority.set(null, RuntimeEnvironment.getApplication().getClassLoader());
    }
    @After
    public void restoreLoaderAuthority() throws Exception {
        authority.set(null, previous);
    }
    @Test
    public void fixtureRejectsMissingProcessAndServicesAfterTheContextCheck() {
        Context android = RuntimeEnvironment.getApplication();
        ClassLoader loader = android.getClassLoader();
        HookEngine hooks = new HookEngine("settings");
        AgentScheduler scheduler = new AgentScheduler("settings");
        assertRejected(android, loader, null, hooks, scheduler, "fixture-process-required");
        assertRejected(android, loader, "", hooks, scheduler, "fixture-process-required");
        assertRejected(android, loader, "settings", null, scheduler, "fixture-service-boundary-required");
        assertRejected(android, loader, "settings", hooks, null, "fixture-service-boundary-required");
    }

    @Test
    public void productionContextUsesTheBoundApplicationAndIsolatesMalformedFaultDetails() {
        AgentContext context = AgentContext.create("settings", null);
        assertSame(RuntimeEnvironment.getApplication(), context.androidContext());
        final JSONObject[] delivered = new JSONObject[2];
        context.bindFaultReporter(new AgentContext.FaultReporter() {
            private int index;
            @Override
            public void report(long sequence, String key, String reason, JSONObject details, boolean terminal) {
                delivered[index++] = details;
            }
            @Override
            public void clear(long sequence, String key) {}
        });
        context.reportRetryableFault("first", "missing-details", null);
        context.reportTerminalFault("second", "broken-details", new JSONObject() {
            @Override
            public String toString() {
                throw new IllegalStateException("fixture serialization failure");
            }
        });
        assertEquals(0, delivered[0].length());
        assertEquals(0, delivered[1].length());
    }

    private static void assertRejected(Context android, ClassLoader loader, String process,
            HookEngine hooks, AgentScheduler scheduler, String expected) {
        try {
            AgentContext.createFixture("settings", new JSONObject(),
                    AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                    android, loader, process, hooks, scheduler);
            fail("missing runtime boundary must be rejected");
        } catch (IllegalArgumentException failure) {
            assertEquals(expected, failure.getMessage());
        }
    }
}
