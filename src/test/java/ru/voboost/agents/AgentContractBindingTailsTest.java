package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM coverage tails for {@link AgentContractBinding}: closed-binding
 * degradation of semantic/verify, snapshot validation, close-time failures
 * (observer and executor) and the unknownSnapshot duplicate guard.
 */
class AgentContractBindingTailsTest {

    private final AgentContractCatalog catalog = AgentContractPolicyFixtures.catalog();

    @Test
    void aClosedBindingDegradesEverySemanticSurfaceToUnknown() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        binding.close();

        assertEquals(AgentContractBinding.SemanticState.UNKNOWN, binding.semantic("forced-ev"));
        assertFalse(binding.verify("forced-ev-active"));
        // Snapshot after close yields UNKNOWN for every requested name.
        AgentContractSemanticSnapshot snapshot =
                binding.snapshot("forced-ev", "pedestrian-warning");
        assertEquals(AgentContractBinding.SemanticState.UNKNOWN, snapshot.state("forced-ev"));
    }

    @Test
    void snapshotValidatesItsNameList() {
        FakeExecutor executor = new FakeExecutor();
        AgentContractBinding binding = bind(executor);
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        binding.snapshot();
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        binding.snapshot((String[]) null);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        binding.snapshot("forced-ev", "forced-ev");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        binding.snapshot(new String[] {null});
                    }
                });
    }

    @Test
    void closeSurfacesObserverFailuresAndSuppressesTheRest() {
        FakeExecutor executor = new FakeExecutor();
        executor.failFirstObserverClose = true;
        AgentContractBinding binding = bind(executor);
        binding.observe(
                new Runnable() {
                    @Override
                    public void run() {}
                });
        binding.observe(
                new Runnable() {
                    @Override
                    public void run() {}
                });
        RuntimeException failure =
                assertThrows(
                        RuntimeException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                binding.close();
                            }
                        });
        assertTrue(failure.getSuppressed().length >= 1, "later failures are suppressed");
        // A faulted close leaves the binding wedged in its closing state:
        // every further observe() refuses outright instead of half-working.
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        binding.observe(
                                new Runnable() {
                                    @Override
                                    public void run() {}
                                });
                    }
                });
    }

    private AgentContractBinding bind(FakeExecutor executor) {
        AgentContractSelection selection =
                new AgentContractSelector().select("vehicle-drive-forced-ev", executor, catalog);
        assertTrue(selection.isSelected());
        return selection.bind(executor);
    }

    private static final class FakeExecutor extends AgentContractExecutor {
        boolean failFirstObserverClose;
        private int observerCloses;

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
            return AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china").fact(axis);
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
            return true;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return BindingHandles.class;
        }

        @Override
        public java.lang.reflect.Constructor<?> resolveConstructorBinding(
                String owner, String descriptor) {
            try {
                return BindingHandles.class.getDeclaredConstructor();
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public java.lang.reflect.Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            try {
                return BindingHandles.class.getDeclaredMethod(
                        staticMember ? "staticHandle" : "instanceHandle");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public java.lang.reflect.Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            try {
                if ("IVI_SOC_FORCEEVMODE".equals(name)) {
                    return ForceMode.class.getDeclaredField("VALUE");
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
            return Integer.valueOf(957);
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            if (definition.kind == AgentContractDefinition.ReadKind.STATIC_FIELD) {
                return Boolean.TRUE;
            }
            return "forced-state".equals(definition.name) ? Integer.valueOf(1) : Integer.valueOf(2);
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            return ActionResult.acceptedResult();
        }

        @Override
        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, final Runnable callback) {
            return new ObserverHandle() {
                @Override
                public void close() {
                    observerCloses++;
                    if (failFirstObserverClose) {
                        throw new IllegalStateException("observer-close-refused");
                    }
                }
            };
        }

        @Override
        public void close() {
            if (observerCloses == 1 && failFirstObserverClose) {
                failFirstObserverClose = false;
                throw new IllegalStateException("executor-close-refused");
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

    private static final class ForceMode {
        static final int VALUE = 5;
    }
}
