package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class VehicleDriveOutingPolicyProfileTest {
    @Test
    void pinsVehicleAirProcessAndSyntheticSeam() {
        assertEquals("vehicle-drive-outing", VehicleDriveOutingAgent.AGENT_ID);
        assertEquals("com.qinggan.app.vehicle", VehicleDriveOutingPolicyProfile.PROCESS);
        assertEquals(
                "registered-outing-speed-fallback", VehicleDriveOutingPolicyProfile.ADAPTER_ID);
        assertEquals(
                "com.qinggan.app.vehiclebase.ui97.VoiceListenerService$5$1",
                VehicleDriveOutingPolicyProfile.FALLBACK_CLASS);
    }

    @Test
    void pinsVehicleSettingProcessAndUiSeam() {
        assertEquals(
                "com.qinggan.app.vehiclesetting", VehicleDriveOutingPolicySettingsProfile.PROCESS);
        assertEquals(
                "drive-preference-outing-editor",
                VehicleDriveOutingPolicySettingsProfile.ADAPTER_ID);
        assertEquals(
                "com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceFragment",
                VehicleDriveOutingPolicySettingsProfile.FRAGMENT_CLASS);
    }

    @Test
    void pinsCanonicalUiEventKeys() {
        assertEquals("exit-target", VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY);
        assertEquals("above-speed", VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY);
    }
}
