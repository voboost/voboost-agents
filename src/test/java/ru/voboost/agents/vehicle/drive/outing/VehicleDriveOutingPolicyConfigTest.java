package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class VehicleDriveOutingPolicyConfigTest {
    @Test
    void chineseLanguageKeepsConfiguredPolicy() {
        VehicleDriveOutingPolicyConfig parsed =
                VehicleDriveOutingPolicyConfig.parse(
                        "{\"exit-target\":\"previous\",\"above-speed\":\"keep\",\"voboost-language\":\"zh\"}");
        assertEquals("previous", parsed.exitTarget);
        assertEquals("keep", parsed.aboveSpeed);
        assertEquals("zh", parsed.voboostLanguage);
    }

    @Test
    void emptyConfigIsFullOem() {
        VehicleDriveOutingPolicyConfig value = VehicleDriveOutingPolicyConfig.parse("{}");
        assertEquals(VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT, value.exitTarget);
        assertEquals(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT, value.aboveSpeed);
        assertEquals(VehicleDriveOutingPolicyConfig.LANGUAGE_EN, value.voboostLanguage);
        assertFalse(value.restoresPrevious());
        assertFalse(value.keepsOuting());
    }

    @Test
    void acceptsAllFourIndependentCombinations() {
        assertPolicy("comfort", "exit", false, false);
        assertPolicy("comfort", "keep", false, true);
        assertPolicy("previous", "exit", true, false);
        assertPolicy("previous", "keep", true, true);
    }

    @Test
    void acceptsRussianUiLanguageWithoutChangingPolicyAxes() {
        VehicleDriveOutingPolicyConfig value =
                VehicleDriveOutingPolicyConfig.parse(
                        "{\"exit-target\":\"previous\",\"above-speed\":\"keep\","
                                + "\"voboost-language\":\"ru\"}");
        assertEquals(VehicleDriveOutingPolicyConfig.EXIT_TARGET_PREVIOUS, value.exitTarget);
        assertEquals(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_KEEP, value.aboveSpeed);
        assertEquals(VehicleDriveOutingPolicyConfig.LANGUAGE_RU, value.voboostLanguage);
    }

    @Test
    void malformedUnknownOrUnsupportedConfigFailsClosedToOem() {
        assertOriginal("not-json");
        assertOriginal("{\"exit-target\":\"eco\"}");
        assertOriginal("{\"above-speed\":\"raise-threshold\"}");
        assertOriginal("{\"exit-target\":\"previous\",\"extra\":true}");
        assertOriginal("{\"exit-target\":true,\"above-speed\":\"keep\"}");
        assertOriginal("{\"voboost-language\":\"de\"}");
    }

    private static void assertPolicy(
            String exitTarget, String aboveSpeed, boolean previous, boolean keep) {
        VehicleDriveOutingPolicyConfig value =
                VehicleDriveOutingPolicyConfig.parse(
                        "{\"exit-target\":\""
                                + exitTarget
                                + "\",\"above-speed\":\""
                                + aboveSpeed
                                + "\"}");
        assertEquals(exitTarget, value.exitTarget);
        assertEquals(aboveSpeed, value.aboveSpeed);
        assertEquals(previous, value.restoresPrevious());
        assertEquals(keep, value.keepsOuting());
    }

    private static void assertOriginal(String raw) {
        VehicleDriveOutingPolicyConfig value = VehicleDriveOutingPolicyConfig.parse(raw);
        assertEquals(VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT, value.exitTarget);
        assertEquals(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT, value.aboveSpeed);
        assertEquals(VehicleDriveOutingPolicyConfig.LANGUAGE_EN, value.voboostLanguage);
        assertTrue(!value.restoresPrevious() && !value.keepsOuting());
    }
}
