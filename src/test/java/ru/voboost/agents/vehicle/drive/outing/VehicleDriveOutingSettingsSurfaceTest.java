package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

final class VehicleDriveOutingSettingsSurfaceTest {
    @Test
    void acceptsTheFreeSurfaceWithoutTheUnrelatedIndividualEditor() throws Exception {
        VehicleDriveOutingPolicySettingsProfile.requireSurfaceMethods(FreeSurface.class);
    }

    @Test
    void rejectsAMissingModeUpdateHookBeforePublishingTheEditor() {
        assertThrows(
                NoSuchMethodException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        VehicleDriveOutingPolicySettingsProfile.requireSurfaceMethods(
                                MissingModeUpdate.class);
                    }
                });
    }

    @Test
    void rejectsAStaticLifecycleLookalike() {
        assertThrows(
                NoSuchMethodException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        VehicleDriveOutingPolicySettingsProfile.requireSurfaceMethods(
                                StaticLifecycle.class);
                    }
                });
    }

    public static class FreeSurface {
        protected void initFinishCallback() {}

        public void setDriveMode(int mode) {}

        public void onDestroyView() {}
    }

    public static class MissingModeUpdate {
        protected void initFinishCallback() {}

        public void onDestroyView() {}
    }

    public static class StaticLifecycle {
        protected static void initFinishCallback() {}

        public void setDriveMode(int mode) {}

        public void onDestroyView() {}
    }
}
