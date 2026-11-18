package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentContractDefinition;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentLogCapture;

/**
 * JVM coverage for the {@link FontCyrillicAgent} stop surface when it owns
 * published contract bindings: the owned optional binding, the orphaned
 * optional executor and the primary binding are each closed exactly once,
 * failures on each lane are accumulated (the first failure surfaces, later
 * ones are suppressed) and the agent never drops an owned resource silently.
 *
 * <p>A fully successful {@code start()} is a device-only outcome (the LSPlant
 * install bounds exist only behind the native hook surface), so these cleanup
 * lanes are driven through the ownership-injection seam the start-matrix test
 * established for the retained optional executor.
 */
class FontCyrillicAgentStopMatrixTest {

    @Test
    void stopClosesTheOwnedOptionalBindingAndThePrimaryBindingExactlyOnce() throws Exception {
        FontCyrillicAgent agent = idleAgent();
        CountingExecutor optional = new CountingExecutor(0);
        CountingExecutor primary = new CountingExecutor(0);
        setField(agent, "optionalOemBinding", syntheticBinding(optional));
        setField(agent, "binding", syntheticBinding(primary));

        agent.stop();

        assertEquals(1, optional.closeAttempts, "optional binding closed once");
        assertEquals(1, primary.closeAttempts, "primary binding closed once");
        assertNull(field(agent, "optionalOemBinding"), "stop must release the ownership");
        assertNull(field(agent, "binding"));
    }

    @Test
    void stopSurfacesTheFirstCloseFailureAndSuppressesTheLaterOnes() throws Exception {
        FontCyrillicAgent agent = idleAgent();
        CountingExecutor optional = new CountingExecutor(Integer.MAX_VALUE);
        CountingExecutor primary = new CountingExecutor(Integer.MAX_VALUE);
        setField(agent, "optionalOemBinding", syntheticBinding(optional));
        setField(agent, "binding", syntheticBinding(primary));

        IllegalStateException surfaced;
        try (AgentLogCapture capture = new AgentLogCapture()) {
            surfaced = assertThrows(IllegalStateException.class, stop(agent));
            assertEquals(2, capture.errors.size(), capture.errors.toString());
            assertTrue(capture.errors.get(0).contains("optional-binding"));
            assertTrue(capture.errors.get(1).contains("primary-binding"));
            assertTrue(capture.errors.get(0).contains("executor-close-failed"));
            assertTrue(capture.errors.get(1).contains("executor-close-failed"));
        }
        assertEquals("executor-close-failed", surfaced.getMessage());
        assertEquals(1, surfaced.getSuppressed().length);
        assertEquals("executor-close-failed", surfaced.getSuppressed()[0].getMessage());
        // Both owned resources were attempted exactly once despite the throw.
        assertEquals(1, optional.closeAttempts);
        assertEquals(1, primary.closeAttempts);
    }

    @Test
    void stopClosesAnOrphanedOptionalExecutorWhenNoOptionalBindingWasBound() throws Exception {
        FontCyrillicAgent agent = idleAgent();
        CountingExecutor optional = new CountingExecutor(0);
        CountingExecutor primary = new CountingExecutor(0);
        setField(agent, "optionalOemExecutor", optional);
        setField(agent, "binding", syntheticBinding(primary));

        agent.stop();

        assertEquals(1, optional.closeAttempts);
        assertNull(field(agent, "optionalOemExecutor"));
        assertEquals(1, primary.closeAttempts);
    }

    @Test
    void stopSurfacesAPersistentlyFailingOptionalExecutorWithoutDroppingThePrimaryBinding()
            throws Exception {
        FontCyrillicAgent agent = idleAgent();
        CountingExecutor optional = new CountingExecutor(Integer.MAX_VALUE);
        CountingExecutor primary = new CountingExecutor(0);
        setField(agent, "optionalOemExecutor", optional);
        setField(agent, "binding", syntheticBinding(primary));

        IllegalStateException surfaced = assertThrows(IllegalStateException.class, stop(agent));
        assertEquals("executor-close-failed", surfaced.getMessage());
        // The primary binding was still closed behind the failing optional.
        assertEquals(1, primary.closeAttempts);
        assertEquals(1, optional.closeAttempts);
    }

    @Test
    void closeBindingsAggregatesFailuresAcrossEveryOwnedLane() throws Exception {
        FontCyrillicAgent agent = idleAgent();
        // Failure lanes: the late closeBindings call (start rollback) sees
        // every lane fail and must surface the FIRST failure, suppressing the
        // later ones in order.
        CountingExecutor optional = new CountingExecutor(Integer.MAX_VALUE);
        CountingExecutor primary = new CountingExecutor(Integer.MAX_VALUE);
        CountingExecutor fallback = new CountingExecutor(Integer.MAX_VALUE);
        setField(agent, "optionalOemBinding", syntheticBinding(optional));
        setField(agent, "binding", syntheticBinding(primary));

        IllegalStateException surfaced =
                assertThrows(IllegalStateException.class, closeBindings(agent, fallback));
        assertEquals("executor-close-failed", surfaced.getMessage());
        assertEquals(1, optional.closeAttempts);
        assertEquals(1, primary.closeAttempts);
        assertEquals(0, fallback.closeAttempts, "the primary binding owns the close");
        // A failed close leaves the owned reference in place for the retry.
        assertTrue(field(agent, "optionalOemBinding") != null);
        assertTrue(field(agent, "binding") != null);
    }

    @Test
    void closeBindingsClosesThePrimaryExecutorWhenNoBindingWasPublished() throws Exception {
        FontCyrillicAgent agent = idleAgent();
        CountingExecutor fallback = new CountingExecutor(0);
        // No published binding: the primary executor created by the factory
        // for this start attempt is the resource the rollback must release.
        try {
            closeBindings(agent, fallback).execute();
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
        assertEquals(1, fallback.closeAttempts, "the unpublished executor is closed");
    }

    @Test
    void closeBindingsSuppressesALaterPrimaryFailureBehindAnEarlierOptionalOne() throws Exception {
        FontCyrillicAgent agent = idleAgent();
        CountingExecutor optional = new CountingExecutor(1);
        CountingExecutor primary = new CountingExecutor(Integer.MAX_VALUE);
        setField(agent, "optionalOemExecutor", optional);
        setField(agent, "binding", syntheticBinding(primary));

        IllegalStateException surfaced =
                assertThrows(
                        IllegalStateException.class, closeBindings(agent, new CountingExecutor(0)));
        assertEquals("executor-close-failed", surfaced.getMessage());
        // The primary failure is attached as suppressed, not lost.
        assertEquals(1, optional.closeAttempts);
        assertEquals(1, primary.closeAttempts);
        assertTrue(surfaced.getSuppressed().length >= 1, "the later failure is suppressed");
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    /** Executor counting closes; close fails the first {@code closeFailures} times. */
    private static final class CountingExecutor extends AgentContractExecutor {
        final int closeFailures;
        int closeAttempts;

        CountingExecutor(int closeFailures) {
            this.closeFailures = closeFailures;
        }

        @Override
        public String packageName() {
            return "synthetic";
        }

        @Override
        public String processName() {
            return "synthetic";
        }

        @Override
        public boolean hasClass(String name) {
            return true;
        }

        @Override
        public boolean hasMethod(
                String owner, String name, String descriptor, boolean staticMember) {
            return true;
        }

        @Override
        public boolean hasField(
                String owner, String name, String descriptor, boolean staticMember) {
            return true;
        }

        @Override
        public boolean hasService(String name) {
            return false;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return Object.class;
        }

        @Override
        public java.lang.reflect.Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            if (name == null || descriptor.isEmpty()) return null;
            try {
                return FontCyrillicAgentStopMatrixTest.class.getDeclaredMethod(name);
            } catch (ReflectiveOperationException failure) {
                return null;
            }
        }

        @Override
        public java.lang.reflect.Method resolveMethodBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            return resolveMethodBinding(
                    owner, selector.name, selector.descriptor, selector.staticMember);
        }

        @Override
        public java.lang.reflect.Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            return null;
        }

        @Override
        public java.lang.reflect.Field resolveFieldBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            return resolveFieldBinding(
                    owner, selector.name, selector.descriptor, selector.staticMember);
        }

        @Override
        public java.lang.reflect.Constructor<?> resolveConstructorBinding(
                String owner, String descriptor) {
            return null;
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ObserverHandle observe(
                java.util.List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
            closeAttempts++;
            if (closeAttempts <= closeFailures) {
                throw new IllegalStateException("executor-close-failed");
            }
        }
    }

    /**
     * A real selected binding over a one-contract synthetic catalog whose
     * probes answer true, so the binding closes through its own executor.
     */
    private static AgentContractBinding syntheticBinding(CountingExecutor executor)
            throws Exception {
        Method handle = FontCyrillicAgentStopMatrixTest.class.getDeclaredMethod("syntheticTarget");
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "font-cyrillic",
                        "synthetic",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                "java.lang.Object",
                                null,
                                null,
                                null,
                                null,
                                null),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0],
                        new AgentContractDefinition.BindingDefinition[] {
                            new AgentContractDefinition.BindingDefinition(
                                    "resources-get-font",
                                    AgentContractDefinition.BindingKind.METHOD,
                                    "synthetic",
                                    "syntheticTarget",
                                    "()V",
                                    null)
                        });
        AgentContractSelection selection =
                new ru.voboost.agents.AgentContractSelector()
                        .select(
                                "font-cyrillic",
                                executor,
                                new AgentContractCatalog(
                                        1,
                                        "font-cyrillic",
                                        "sha",
                                        Collections.singletonList(definition)));
        assertTrue(selection.isSelected(), selection.reason());
        assertEquals(handle, selection.bindings().method("resources-get-font"));
        return selection.bind(executor);
    }

    private static FontCyrillicAgent idleAgent() {
        return new FontCyrillicAgent(
                new FontCyrillicAgent.ContractExecutorFactory() {
                    @Override
                    public AgentContractExecutor create(ru.voboost.agents.AgentContext context) {
                        throw new IllegalStateException("no executor expected on stop lanes");
                    }
                });
    }

    private static Executable stop(final FontCyrillicAgent agent) {
        return new Executable() {
            @Override
            public void execute() {
                agent.stop();
            }
        };
    }

    /** Drives the private start-rollback seam with the unpublished executor. */
    private static Executable closeBindings(
            final FontCyrillicAgent agent, final AgentContractExecutor fallback) throws Exception {
        final java.lang.reflect.Method method =
                FontCyrillicAgent.class.getDeclaredMethod(
                        "closeBindings", AgentContractExecutor.class);
        method.setAccessible(true);
        return new Executable() {
            @Override
            public void execute() throws Throwable {
                try {
                    method.invoke(agent, fallback);
                } catch (java.lang.reflect.InvocationTargetException failure) {
                    throw failure.getCause() == null ? failure : failure.getCause();
                }
            }
        };
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = FontCyrillicAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = FontCyrillicAgent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    @SuppressWarnings("unused")
    private static void syntheticTarget() {}
}
