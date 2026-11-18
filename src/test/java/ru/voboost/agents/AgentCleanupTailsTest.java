package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Coverage tails for {@link AgentCleanup}: the null-handle and still-installed
 * guards, the reversed-batch ordering, and the checked-failure wrapping into
 * the canonical cleanup-pending IllegalStateException.
 */
class AgentCleanupTailsTest {

    @Test
    void aNullHandleIsASilentNoOp() {
        AgentCleanup.unhook(null);
    }

    @Test
    void aHandleThatStaysInstalledIsAlwaysPending() {
        final BrokenHook stuck = new BrokenHook();
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentCleanup.unhook(stuck);
                    }
                });
        assertEquals(1, stuck.unhooks);
        assertTrue(stuck.installed());
    }

    @Test
    void reversedBatchUnwindsTailFirstAndDropsASingleFailedHandleIntoThePendingReport() {
        final List<String> order = new ArrayList<>();
        final List<HookHandle> handles =
                new ArrayList<>(
                        Arrays.asList(
                                recording(order, "first", true),
                                recording(order, "second", false),
                                recording(order, "third", false)));
        IllegalStateException pending =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                AgentCleanup.unhookAllReverse(handles);
                            }
                        });
        assertEquals("third", order.get(0));
        assertEquals("second", order.get(1));
        assertEquals("first", order.get(2));
        // Unwinding tolerates the repeated pending marker: only the still-failed
        // handle stays owned; both clean handles were dropped even before the throw.
        assertEquals(1, handles.size());
        assertEquals("agent-hook-cleanup-pending", pending.getMessage().split(":")[0]);
    }

    @Test
    void emptyAndNullBatchesCompleteWithoutSideEffects() {
        AgentCleanup.unhookAllReverse(null);
        List<HookHandle> empty = new ArrayList<>();
        AgentCleanup.unhookAllReverse(empty);
        assertTrue(empty.isEmpty());
    }

    static HookHandle recording(final List<String> order, final String name, final boolean broken) {
        return new HookHandle() {
            private boolean installed = true;

            @Override
            public boolean installed() {
                return installed;
            }

            @Override
            public void unhook() {
                order.add(name);
                if (broken) {
                    // stay installed: a hook that cannot be proven gone remains owned
                    return;
                }
                installed = false;
            }
        };
    }

    private static final class BrokenHook implements HookHandle {
        int unhooks;

        @Override
        public boolean installed() {
            return true;
        }

        @Override
        public void unhook() {
            unhooks++;
        }
    }
}
