package ru.voboost.agents.vehicle.drive.outing;

/** Process-local semantic probe. Firmware names, versions and hashes are deliberately absent. */
final class VehicleDriveOutingRuntimeProbe {
    interface Resolver<T> {
        T resolve() throws Exception;
    }

    private VehicleDriveOutingRuntimeProbe() {}

    static VehicleDriveOutingPolicyProfile.Capabilities requireVehicle(
            String process, String packageName, final ClassLoader loader) throws Exception {
        return require(
                VehicleDriveOutingPolicyProfile.PROCESS,
                process,
                packageName,
                new Resolver<VehicleDriveOutingPolicyProfile.Capabilities>() {
                    @Override
                    public VehicleDriveOutingPolicyProfile.Capabilities resolve() throws Exception {
                        return VehicleDriveOutingPolicyProfile.resolve(loader);
                    }
                });
    }

    static VehicleDriveOutingPolicySettingsProfile.Capabilities requireSettings(
            String process, String packageName, final ClassLoader loader) throws Exception {
        return require(
                VehicleDriveOutingPolicySettingsProfile.PROCESS,
                process,
                packageName,
                new Resolver<VehicleDriveOutingPolicySettingsProfile.Capabilities>() {
                    @Override
                    public VehicleDriveOutingPolicySettingsProfile.Capabilities resolve()
                            throws Exception {
                        return VehicleDriveOutingPolicySettingsProfile.resolve(loader);
                    }
                });
    }

    static <T> T require(
            String expectedProcess,
            String observedProcess,
            String observedPackage,
            Resolver<T> resolver)
            throws Exception {
        if (expectedProcess == null
                || !expectedProcess.equals(observedProcess)
                || !expectedProcess.equals(observedPackage)) {
            throw new IllegalStateException(
                    "outing-runtime-process-mismatch: expected="
                            + expectedProcess
                            + " observed="
                            + observedProcess
                            + " package="
                            + observedPackage);
        }
        if (resolver == null) throw new IllegalStateException("outing-runtime-resolver-missing");
        T capabilities = resolver.resolve();
        if (capabilities == null) {
            throw new IllegalStateException("outing-runtime-semantic-contract-incomplete");
        }
        return capabilities;
    }
}
