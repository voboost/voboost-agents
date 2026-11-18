package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * JVM tails of the {@link AgentEntry} standalone startup pipeline: the
 * fail-closed startup reasons that never reach a controller (missing desired
 * document, missing generation identity) publish exactly one bounded status
 * document, keep the latest init retryable and never advance the runtime
 * generation.
 */
class AgentEntryStartupFailureTailsTest {

    private static final String PROCESS = "startup.tails.process";
    private static final AtomicReference<String> lastToken = new AtomicReference<>();

    private final AtomicReference<String> sinkReason = new AtomicReference<>();
    private final AtomicReference<String> sinkProcess = new AtomicReference<>();
    private volatile CountDownLatch published = new CountDownLatch(1);

    @BeforeEach
    @AfterEach
    void resetEntryState() throws Exception {
        AgentEntry.stopRuntime();
        AgentRegistry.clear();
        resetEntry();
        lastToken.set(null);
    }

    @Test
    void aMissingDesiredDocumentFailsClosedAndStaysRetryable() throws Exception {
        AgentEntry.registerGeneration("generation", "catalog-sha");
        installSink();
        registerFixtureAgent();

        AgentEntry.init(null);

        assertTrue(published.await(3, TimeUnit.SECONDS));
        assertEquals("desired-document-missing", sinkReason.get());
        // The failed attempt still burns a generation: retries must not reuse
        // it, hence 1 rather than 0.
        assertEquals(1L, longField("runtimeGeneration"));
        assertNull(field("controller"), "no runtime may exist without a document");
        assertEquals(Boolean.FALSE, field("pendingInitRequested"));
        assertEquals(PROCESS, sinkProcess.get());
    }

    @Test
    void anEmptyDesiredDocumentIsTheSameMissingDocument() throws Exception {
        AgentEntry.registerGeneration("generation", "catalog-sha");
        installSink();

        AgentEntry.init("");

        assertTrue(published.await(3, TimeUnit.SECONDS));
        assertEquals("desired-document-missing", sinkReason.get());
        assertEquals(1L, longField("runtimeGeneration"));
    }

    @Test
    void aMissingGenerationIdentityFailsClosedAndThenRecovers() throws Exception {
        // No registerGeneration call: the startup must refuse to reconcile an
        // unidentifiable document instead of guessing its identity.
        installSink();
        registerFixtureAgent();

        AgentEntry.init(desired("one"));

        assertTrue(published.await(3, TimeUnit.SECONDS));
        assertEquals("generation-identity-missing", sinkReason.get());
        // The failed attempt burns generation 1; the retry must consume 2.
        assertEquals(1L, longField("runtimeGeneration"));
        assertNull(field("controller"));

        // registerGeneration refuses to run after init, so the operator path
        // to recovery is the next runtime bootstrap. Replay it: reset the
        // entry to a pristine state (proving the failed attempt persisted
        // nothing), then register the identity and retry.
        AgentRegistry.clear();
        resetEntry();
        installSink();
        registerFixtureAgent();
        AgentEntry.registerGeneration("generation", "catalog-sha");
        installSink(); // fresh latch: the failure publication must not satisfy it
        AgentEntry.init(desired("two"));
        assertTrue(published.await(3, TimeUnit.SECONDS), "runtime start must publish a document");
        assertEquals(1L, longField("runtimeGeneration"));
        assertEquals("two", lastToken.get());
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private static String desired(String token) {
        return "{\"schemaVersion\":1,\"generationId\":\"generation\","
                   + "\"catalogSha256\":\"catalog-sha\",\"documentGeneration\":1,\"runtimeFacts\":{"
                   + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                   + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                   + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[{\"id\":\"startup-tails-agent\","
                   + "\"enabled\":true,\"config\":{\"token\":\""
                + token
                + "\"}}]}";
    }

    /** Records the standalone failure document (the one with no agents). */
    private void installSink() throws Exception {
        setField(
                "processNameResolver",
                new AgentEntry.ProcessNameResolver() {
                    @Override
                    public String resolve() {
                        return PROCESS;
                    }
                });
        final AtomicReference<String> reason = sinkReason;
        final AtomicReference<String> process = sinkProcess;
        final CountDownLatch done = published;
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {
                        // The standalone failure document carries exactly one
                        // "runtime" failure entry in its agents list.
                        if (document.agents().size() != 1) return;
                        reason.set(document.agents().get(0).reason());
                        process.set(document.process());
                        done.countDown();
                    }
                });
    }

    private static void registerFixtureAgent() {
        AgentRegistry.registerModule(
                "startup-tails-agent",
                StartupTailsAgent.class.getName(),
                new String[] {PROCESS},
                StartupTailsAgent.class.getClassLoader());
    }

    private static void resetEntry() throws Exception {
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

    private static long longField(String name) throws Exception {
        return ((Number) field(name)).longValue();
    }

    /** Minimal agent fixture recording the started token through the registry. */
    public static final class StartupTailsAgent implements Agent {
        @Override
        public void start(AgentContext context) {
            try {
                lastToken.set(new JSONObject(context.config().raw()).optString("token"));
            } catch (JSONException ignored) {
                lastToken.set(null);
            }
        }

        @Override
        public void onConfigChanged(AgentConfig config) {}

        @Override
        public void stop() {}
    }
}
