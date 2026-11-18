package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Member;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;

final class VehicleDriveOutingPolicyHookTransactionTest {
    @Test
    void stopUnhooksInReverseAndIsIdempotent() throws Exception {
        final List<Integer> order = new ArrayList<>();
        List<VehicleDriveOutingPolicyHookTransaction.Request> requests =
                Arrays.asList(request(), request(), request());
        VehicleDriveOutingPolicyHookTransaction transaction =
                VehicleDriveOutingPolicyHookTransaction.install(
                        new VehicleDriveOutingPolicyHookTransaction.Installer() {
                            private int next;

                            @Override
                            public HookHandle install(Member member, HookMethod callback) {
                                return new FakeUnhook(next++, order);
                            }
                        },
                        requests);
        transaction.close();
        transaction.close();
        assertEquals(Arrays.asList(2, 1, 0), order);
    }

    @Test
    void partialInstallRollsBack() {
        final List<Integer> order = new ArrayList<>();
        VehicleDriveOutingPolicyHookTransaction.InstallFailure failure =
                assertThrows(
                        VehicleDriveOutingPolicyHookTransaction.InstallFailure.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                VehicleDriveOutingPolicyHookTransaction.install(
                                        new VehicleDriveOutingPolicyHookTransaction.Installer() {
                                            private int next;

                                            @Override
                                            public HookHandle install(
                                                    Member member, HookMethod callback) {
                                                if (next == 2) {
                                                    throw new IllegalStateException("boom");
                                                }
                                                return new FakeUnhook(next++, order);
                                            }
                                        },
                                        Arrays.asList(request(), request(), request()));
                            }
                        });
        assertEquals(2, failure.installedBeforeFailure());
        assertEquals(Arrays.asList(1, 0), order);
        assertEquals(null, failure.pendingCleanup());
    }

    private static VehicleDriveOutingPolicyHookTransaction.Request request() {
        try {
            return new VehicleDriveOutingPolicyHookTransaction.Request(
                    Object.class.getMethod("toString"), new HookMethod() {});
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static final class FakeUnhook implements HookHandle {
        private final int index;
        private final List<Integer> order;
        private boolean installed = true;

        FakeUnhook(int index, List<Integer> order) {
            this.index = index;
            this.order = order;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            order.add(Integer.valueOf(index));
            installed = false;
        }
    }
}
