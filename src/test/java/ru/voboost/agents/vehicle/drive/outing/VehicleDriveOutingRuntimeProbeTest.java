package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

final class VehicleDriveOutingRuntimeProbeTest {
    @Test
    void completeSiblingA11ContractAdmitsUnknownReleaseWithoutIdentityAllowlist() throws Exception {
        final Object semanticCapabilities = new Object();
        Object admitted =
                VehicleDriveOutingRuntimeProbe.require(
                        VehicleDriveOutingPolicyProfile.PROCESS,
                        VehicleDriveOutingPolicyProfile.PROCESS,
                        VehicleDriveOutingPolicyProfile.PROCESS,
                        new VehicleDriveOutingRuntimeProbe.Resolver<Object>() {
                            @Override
                            public Object resolve() {
                                return semanticCapabilities;
                            }
                        });
        assertEquals(semanticCapabilities, admitted);
    }

    @Test
    void mismatchAndIncompleteContractRejectBeforeHooks() {
        final int[] resolutions = {0};
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        VehicleDriveOutingRuntimeProbe.require(
                                VehicleDriveOutingPolicyProfile.PROCESS,
                                VehicleDriveOutingPolicyProfile.PROCESS,
                                "com.qinggan.app.unknown",
                                new VehicleDriveOutingRuntimeProbe.Resolver<Object>() {
                                    @Override
                                    public Object resolve() {
                                        resolutions[0]++;
                                        return new Object();
                                    }
                                });
                    }
                });
        assertEquals(0, resolutions[0]);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        VehicleDriveOutingRuntimeProbe.require(
                                VehicleDriveOutingPolicySettingsProfile.PROCESS,
                                VehicleDriveOutingPolicySettingsProfile.PROCESS,
                                VehicleDriveOutingPolicySettingsProfile.PROCESS,
                                new VehicleDriveOutingRuntimeProbe.Resolver<Object>() {
                                    @Override
                                    public Object resolve() {
                                        return null;
                                    }
                                });
                    }
                });
    }
}
