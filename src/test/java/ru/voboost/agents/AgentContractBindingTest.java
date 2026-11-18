package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentContractBindingTest {
    private final AgentContractCatalog catalog = AgentContractPolicyFixtures.catalog();

    @Test
    void vehicleTimingKeepsBaselineUnknownAndMatchingTransition() throws Exception {
        AgentContractBinding binding = bind(new FakeExecutor());
        org.json.JSONObject baseline =
                timing(
                        binding.readTiming(
                                "forced-ev",
                                "drive-mode",
                                AgentContractExecutor.unavailableValue(),
                                AgentContractBinding.SemanticState.UNKNOWN,
                                42L));
        assertEquals("unavailable", baseline.getString("readStatus"));
        assertTrue(baseline.getBoolean("baseline"));
        assertFalse(baseline.getBoolean("stateMatched"));
        assertEquals(42L, baseline.getLong("observedAtBootMs"));
        assertEquals("android.elapsedRealtime", baseline.getString("clockDomain"));
        assertEquals(
                null,
                binding.readTiming(
                        "forced-ev",
                        "drive-mode",
                        AgentContractExecutor.unavailableValue(),
                        AgentContractBinding.SemanticState.UNKNOWN,
                        43L));
        org.json.JSONObject negative =
                timing(
                        binding.readTiming(
                                "forced-ev",
                                "drive-mode",
                                2,
                                AgentContractBinding.SemanticState.NO_MATCH,
                                44L));
        assertEquals("returned", negative.getString("readStatus"));
        assertFalse(negative.getBoolean("baseline"));
        assertFalse(negative.getBoolean("stateMatched"));
        org.json.JSONObject matched =
                timing(
                        binding.readTiming(
                                "forced-ev",
                                "drive-mode",
                                5,
                                AgentContractBinding.SemanticState.MATCH,
                                45L));
        assertTrue(matched.getBoolean("stateMatched"));
        assertFalse(matched.getBoolean("baseline"));
        assertEquals(5, matched.getInt("value"));
        assertEquals(
                null,
                binding.readTiming(
                        "forced-ev",
                        "drive-mode",
                        5,
                        AgentContractBinding.SemanticState.MATCH,
                        46L));
        assertEquals(
                null,
                binding.readTiming(
                        "electric",
                        "drive-mode",
                        2,
                        AgentContractBinding.SemanticState.MATCH,
                        47L));
    }

    private org.json.JSONObject timing(String record) throws Exception {
        return new org.json.JSONObject(record.substring(AgentDiagnostics.PREFIX.length()))
                .getJSONObject("fields");
    }

    @Test
    void bootClockIsSampledImmediatelyAfterEachBackendRead() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        executor.resetReadCounts();
        executor.clockReads = 0;
        executor.verifyReadClock = true;
        binding.snapshot("forced-ev", "electric", "transport-up", "lifecycle-resumed");
        assertEquals(3, executor.clockReads);
        binding.semantic("forced-ev");
        assertEquals(4, executor.clockReads);
    }

    @Test
    void diagnosticsExposeOnlyBoundedContractScalars() {
        assertEquals(Integer.valueOf(5), AgentContractExecutor.diagnosticScalar(5));
        assertEquals(Boolean.TRUE, AgentContractExecutor.diagnosticScalar(true));
        assertEquals("redacted", AgentContractExecutor.diagnosticScalar("credential"));
    }

    @Test
    void semanticSnapshotReadsEveryReferencedSlotExactlyOnce() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        executor.resetReadCounts();

        AgentContractSemanticSnapshot snapshot =
                binding.snapshot(
                        "forced-ev",
                        "electric",
                        "lifecycle-reset",
                        "lifecycle-resumed",
                        "transport-down",
                        "transport-up");

        assertTrue(snapshot.complete());
        assertEquals(1, executor.driveReads);
        assertEquals(1, executor.transportReads);
        assertEquals(1, executor.accReads);
        assertEquals(AgentContractBinding.SemanticState.NO_MATCH, snapshot.state("forced-ev"));
        assertEquals(AgentContractBinding.SemanticState.MATCH, snapshot.state("electric"));
    }

    @Test
    void executeAttemptsDirectlyWithoutMidProcessRevalidation() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        // Facts going unavailable after bind no longer gates execute(): the
        // contract was checked once at selection; classes cannot change
        // mid-process.
        executor.factsAvailable = false;
        AgentContractExecutor.ActionResult attempted = binding.execute("force-ev");
        assertTrue(attempted.attempted());
        assertEquals(1, executor.actions);
        assertEquals("fixture", attempted.resultClass());
        assertEquals("accepted", attempted.resultValue());
    }

    @Test
    void revalidateConfirmsSameContractWithoutReplacingResolvedBinding() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        AgentContractResolvedBindings resolved = binding.bindings();

        AgentContractRevalidation result = binding.revalidate();

        assertEquals(AgentContractSelection.Status.SELECTED, result.status());
        assertTrue(result.sameContract());
        assertEquals(binding.id(), result.selectedId());
        assertTrue(resolved == binding.bindings());
        assertEquals(0, executor.actions);
    }

    @Test
    void revalidationReportsHandleDriftButExecuteKeepsResolvedHandles() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        executor.driftBindings = true;

        AgentContractRevalidation revalidation = binding.revalidate();
        AgentContractExecutor.ActionResult result = binding.execute("force-ev");

        assertEquals(AgentContractSelection.Status.SELECTED, revalidation.status());
        assertEquals(binding.id(), revalidation.selectedId());
        assertFalse(revalidation.sameContract());
        // Mid-process drift can no longer happen; execute uses the resolved
        // binding handles without re-running selection.
        assertTrue(result.attempted());
        assertEquals(1, executor.actions);
    }

    @Test
    void revalidateReportsPendingAndChangedContractWithoutMutation() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        executor.factsAvailable = false;
        AgentContractRevalidation pending = binding.revalidate();
        assertEquals(AgentContractSelection.Status.PENDING, pending.status());
        assertFalse(pending.sameContract());

        executor.factsAvailable = true;
        executor.driveStateId = 1198;
        AgentContractRevalidation changed = binding.revalidate();
        assertEquals(AgentContractSelection.Status.SELECTED, changed.status());
        assertFalse(changed.sameContract());
        assertEquals("dreamer-h56-force-v2", changed.selectedId());
        assertEquals(0, executor.actions);
    }

    @Test
    void revalidateReportsAmbiguousWithoutReplacingBinding() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractSelection selected =
                new AgentContractSelector().select("vehicle-drive-forced-ev", executor, catalog);
        AgentContractDefinition definition = catalog.contracts().get(0);
        AgentContractCatalog ambiguous =
                new AgentContractCatalog(
                        catalog.schemaVersion(),
                        catalog.feature(),
                        catalog.sourceSha256(),
                        java.util.Arrays.asList(definition, definition));
        AgentContractBinding binding =
                new AgentContractBinding(definition, ambiguous, executor, selected.bindings());

        AgentContractRevalidation result = binding.revalidate();

        assertEquals(AgentContractSelection.Status.AMBIGUOUS, result.status());
        assertFalse(result.sameContract());
        assertEquals(0, executor.actions);
    }

    @Test
    void closedBindingRevalidationIsUnsupported() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        binding.close();

        AgentContractRevalidation result = binding.revalidate();

        assertEquals(AgentContractSelection.Status.UNSUPPORTED, result.status());
        assertEquals("contract-binding-closed", result.reason());
        assertFalse(result.sameContract());
    }

    @Test
    void executeDoesNotRecheckIdentityMidProcess() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        executor.modeStateId = 958;
        AgentContractExecutor.ActionResult result = binding.execute("force-ev");
        assertTrue(result.attempted());
        assertEquals(1, executor.actions);
    }

    @Test
    void rejectedAckDoesNotSelectOrTryAnotherContract() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        executor.acceptActions = false;
        AgentContractExecutor.ActionResult result = binding.execute("force-ev");
        assertTrue(result.attempted());
        assertFalse(result.accepted());
        assertFalse(result.retryable());
        assertEquals(1, executor.actions);
        assertEquals("qinggan-canbus", binding.id());
    }

    @Test
    void cleanupFailureRetainsOwnershipForRetry() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        binding.observe(
                new Runnable() {
                    @Override
                    public void run() {}
                });
        executor.failFirstObserverClose = true;
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        binding.close();
                    }
                });
        assertEquals(0, executor.executorCloses);
        binding.close();
        assertEquals(1, executor.executorCloses);
    }

    @Test
    void closeFenceBlocksConcurrentMutationAndObserverRegistration() throws Exception {
        final FakeExecutor executor = new FakeExecutor();
        final AgentContractBinding binding = bind(executor);
        executor.blockClose = true;
        final AtomicReference<AgentContractExecutor.ActionResult> action = new AtomicReference<>();
        final AtomicReference<Throwable> observeFailure = new AtomicReference<>();
        Thread close =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                binding.close();
                            }
                        });
        close.start();
        assertTrue(executor.closeEntered.await(5, TimeUnit.SECONDS));
        Thread execute =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                action.set(binding.execute("force-ev"));
                            }
                        });
        Thread observe =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    binding.observe(
                                            new Runnable() {
                                                @Override
                                                public void run() {}
                                            });
                                } catch (Throwable failure) {
                                    observeFailure.set(failure);
                                }
                            }
                        });
        execute.start();
        observe.start();
        executor.allowClose.countDown();
        close.join(5000);
        execute.join(5000);
        observe.join(5000);
        assertFalse(action.get().attempted());
        assertFalse(action.get().retryable());
        assertTrue(observeFailure.get() instanceof IllegalStateException);
        assertEquals(0, executor.actions);
        assertEquals(0, executor.observerRegistrations);
    }

    private AgentContractBinding bind(FakeExecutor executor) {
        AgentContractSelection selection =
                new AgentContractSelector().select("vehicle-drive-forced-ev", executor, catalog);
        assertTrue(selection.isSelected());
        return selection.bind(executor);
    }

    private static final class FakeExecutor extends AgentContractExecutor {
        boolean serviceAvailable = true;
        boolean factsAvailable = true;
        boolean acceptActions = true;
        boolean failFirstObserverClose;
        boolean driftBindings;
        int driveStateId = 957;
        int modeStateId = 957;
        boolean verifyReadClock;
        int clockReads;
        int driveReads;
        int accReads;
        int transportReads;
        int actions;
        int observerCloses;
        int observerRegistrations;
        int executorCloses;
        boolean blockClose;
        final CountDownLatch closeEntered = new CountDownLatch(1);
        final CountDownLatch allowClose = new CountDownLatch(1);

        void resetReadCounts() {
            driveReads = 0;
            accReads = 0;
            transportReads = 0;
        }

        @Override
        public String packageName() {
            return "com.qinggan.systemservice";
        }

        @Override
        public String processName() {
            return "com.qinggan.systemservice";
        }

        @Override
        public AgentRuntimeFacts.Fact runtimeFact(String axis) {
            if (!factsAvailable) {
                return AgentRuntimeFacts.allUnknown(
                                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE)
                        .fact(axis);
            }
            return AgentRuntimeFacts.known(
                            "8155", driveStateId == 1198 ? "dreamer" : "free", 9, "hybrid", "china")
                    .fact(axis);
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
            return serviceAvailable;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return driftBindings ? DriftedBindingHandles.class : BindingHandles.class;
        }

        @Override
        public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
            try {
                return BindingHandles.class.getDeclaredConstructor();
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            try {
                return BindingHandles.class.getDeclaredMethod(
                        staticMember ? "staticHandle" : "instanceHandle");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            try {
                if ("IVI_SOC_FORCEEVMODE".equals(name)) {
                    return (driftBindings ? DriftedForceMode.class : ForceMode.class)
                            .getDeclaredField("VALUE");
                }
                return BindingHandles.class.getDeclaredField(staticMember ? "STATIC" : "instance");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return Integer.valueOf("IVI_SOC_MODESET".equals(name) ? modeStateId : driveStateId);
        }

        @Override
        long observedAtBootMs() {
            clockReads++;
            if (verifyReadClock) assertEquals(driveReads + transportReads + accReads, clockReads);
            return clockReads * 10L;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            if (definition.kind == AgentContractDefinition.ReadKind.STATIC_FIELD) {
                transportReads++;
                return Boolean.TRUE;
            }
            if ("acc-status".equals(definition.name)) {
                accReads++;
                return Integer.valueOf(2);
            }
            driveReads++;
            return "forced-state".equals(definition.name) ? Integer.valueOf(1) : Integer.valueOf(2);
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            actions++;
            return acceptActions ? ActionResult.acceptedResult() : ActionResult.rejected();
        }

        @Override
        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            observerRegistrations++;
            return new ObserverHandle() {
                @Override
                public void close() {
                    observerCloses++;
                    if (failFirstObserverClose && observerCloses == 1) {
                        throw new IllegalStateException("observer-close-failed");
                    }
                }
            };
        }

        @Override
        public void close() {
            executorCloses++;
            if (blockClose) {
                closeEntered.countDown();
                try {
                    if (!allowClose.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("executor-close-timeout");
                    }
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("executor-close-interrupted", failure);
                }
            }
        }
    }

    private static final class BindingHandles {
        static Object STATIC;
        Object instance;

        BindingHandles() {}

        static void staticHandle() {}

        void instanceHandle() {}
    }

    private static final class DriftedBindingHandles {
        static Object STATIC;
        Object instance;

        DriftedBindingHandles() {}

        static void staticHandle() {}

        void instanceHandle() {}
    }

    private static final class ForceMode {
        static final int VALUE = 5;
    }

    private static final class DriftedForceMode {
        static final int VALUE = 5;
    }
}
