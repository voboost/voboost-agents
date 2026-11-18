package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsMenuPolicyTest {
    @Test
    void chineseModeAndSelectedStartupCopyUseTheRealRecoveryRoutes() {
        assertEquals("界面", SettingsMenuPolicy.interfaceGroup("zh"));
        for (String language : new String[] {"en", "ru", "zh"}) {
            String none = SettingsMenuPolicy.startupDescription("none", language);
            String hidden = SettingsMenuPolicy.startupDescription("hidden", language);
            String shown = SettingsMenuPolicy.startupDescription("interface", language);
            assertTrue(none.contains("voboost-installer"));
            assertTrue(hidden.contains("TBOX"));
            assertFalse(hidden.contains("voboost-installer"));
            assertFalse(none.equals(hidden));
            assertFalse(hidden.equals(shown));
        }
    }

    @Test
    void rowsContainOnlyConfigurableLogicalAgents() throws Exception {
        // The release catalog ships only the profile's stableAgents (unstable
        // rows join through voboostAgentSet=development), so every row count
        // and id is derived from that source of truth, not hardcoded.
        java.util.List<String> stableIds = new java.util.ArrayList<>();
        org.json.JSONObject profile =
                new org.json.JSONObject(
                        new String(
                                java.nio.file.Files.readAllBytes(
                                        java.nio.file.Paths.get("release-profile.json")),
                                java.nio.charset.StandardCharsets.UTF_8));
        org.json.JSONArray stable = profile.getJSONArray("stableAgents");
        for (int index = 0; index < stable.length(); index++) {
            stableIds.add(stable.getString(index));
        }
        // The settings agent hosts the Voboost tab itself; it is not a row.
        stableIds.remove("settings");
        assertEquals(stableIds.size(), SettingsMenuPolicy.checkboxRowCount());
        assertEquals(
                SettingsMenuPolicy.checkboxRowCount(),
                SettingsMenuPolicy.interfaceRowCount()
                        + SettingsMenuPolicy.vehicleRowCount()
                        + SettingsMenuPolicy.unstableRowCount());
        assertEquals(0, SettingsMenuPolicy.unstableRowCount());
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < SettingsMenuPolicy.checkboxRowCount(); i++) {
            assertTrue(ids.add(SettingsMenuPolicy.checkboxRowId(i)));
            assertFalse(SettingsMenuPolicy.checkboxTitle(i, "en").isEmpty());
            assertFalse(SettingsMenuPolicy.checkboxTitle(i, "ru").isEmpty());
            assertFalse(SettingsMenuPolicy.checkboxDescription(i, "en").isEmpty());
            assertFalse(SettingsMenuPolicy.checkboxDescription(i, "ru").isEmpty());
            assertFalse(SettingsMenuPolicy.checkboxConfigField(i).startsWith("agent"));
        }
        assertEquals(new java.util.HashSet<>(ids).size(), ids.size());
        assertEquals(new java.util.HashSet<>(stableIds), new java.util.HashSet<>(ids));
        assertFalse(ids.contains("settings"));
        assertEquals("font-cyrillic", SettingsMenuPolicy.checkboxRowId(0));
        assertEquals(
                ids.indexOf("vehicle-drive-forced-ev") + 1,
                ids.indexOf("vehicle-drive-pedestrian-warning"));
    }

    @Test
    void unstableGroupIsLocalized() {
        assertEquals("Unstable", SettingsMenuPolicy.unstableGroup("en"));
        assertEquals("Нестабильные", SettingsMenuPolicy.unstableGroup("ru"));
    }

    @Test
    void exactLauncherDescriptionIsPublishedAndPlannedDescriptionsAreAbsent() {
        assertEquals(
                "Показывает ваши приложения на главном экране, сохраняет порядок значков и"
                        + " управляет окнами приложений.",
                SettingsMenuPolicy.checkboxDescription(3, "ru"));
        for (int i = 0; i < SettingsMenuPolicy.checkboxRowCount(); i++) {
            assertFalse(
                    "display-app-transfer-three-finger"
                            .equals(SettingsMenuPolicy.checkboxRowId(i)));
        }
    }

    @Test
    void startupRadioUsesExactValuesAndPerSelectionDescriptions() {
        assertEquals("voboost-startup:none", SettingsMenuPolicy.startupPayload("none"));
        assertEquals("voboost-startup:hidden", SettingsMenuPolicy.startupPayload("hidden"));
        assertEquals("voboost-startup:interface", SettingsMenuPolicy.startupPayload("interface"));
        assertEquals("interface", SettingsMenuPolicy.normalizeStartupMode("other"));
        assertTrue(
                SettingsMenuPolicy.startupDescription("none", "ru").contains("voboost-installer"));
        assertTrue(SettingsMenuPolicy.startupDescription("hidden", "ru").contains("TBOX"));
        assertFalse(SettingsMenuPolicy.startupDescription("interface", "ru").contains("Текущий"));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.startupPayload("bad");
                    }
                });
    }

    @Test
    void tabIsInsertedAfterSystemAndVersionNamesBothComponents() {
        assertEquals(8, SettingsMenuPolicy.insertionIndex(7, 8));
        assertEquals(1, SettingsMenuPolicy.insertionIndex(0, 8));
        assertEquals(2, SettingsMenuPolicy.insertionIndex(1, 8));
        // Out-of-range system index rejected.
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.insertionIndex(-1, 8);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.insertionIndex(8, 8);
                    }
                });
        assertEquals("Voboost 1.2.3", SettingsMenuPolicy.versionHeader("1.2.3"));
    }

    @Test
    void uninstallCopyExplainsOneAutonomousFinalRebootAndAppOwnedConfirmation() {
        assertEquals(
                "Completely remove Voboost. After confirming, do not interact with the multimedia"
                        + " system and wait for one final multimedia reboot.",
                SettingsMenuPolicy.uninstallDescription("en"));
        assertTrue(
                SettingsMenuPolicy.uninstallAwaitingConfirmation("ru")
                        .contains("подтверждение Voboost"));
        assertTrue(SettingsMenuPolicy.uninstallStarted("en").contains("Cleanup will continue"));
        assertFalse(SettingsMenuPolicy.uninstallStarted("en").contains("completed"));
        assertTrue(SettingsMenuPolicy.uninstallRetryableError("ru").contains("повторить попытку"));
    }

    @Test
    void unknownApplicabilityRequiresExplicitBilingualWarning() {
        assertTrue(SettingsMenuPolicy.unknownApplicabilityWarning("en").contains("unverified"));
        assertTrue(
                SettingsMenuPolicy.unknownApplicabilityWarning("ru").contains("не подтверждена"));
    }

    @Test
    void enumOptionPayloadMatchesTheDaemonWireGrammar() {
        assertEquals(
                "vehicle-drive-outing/exit-target:previous",
                SettingsMenuPolicy.optionPayload(
                        "vehicle-drive-outing", "exit-target", "previous"));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.optionPayload("vehicle-drive-outing", "bad/key", "x");
                    }
                });
    }

    @Test
    void localizationAndPayloadBoundariesCoverEveryPublishedMode() {
        assertEquals("Interface", SettingsMenuPolicy.interfaceGroup(null));
        assertEquals("Интерфейс", SettingsMenuPolicy.interfaceGroup("ru"));
        assertEquals("Vehicle", SettingsMenuPolicy.vehicleGroup("fr"));
        assertEquals("Автомобиль", SettingsMenuPolicy.vehicleGroup("ru"));
        assertEquals("Uninstall", SettingsMenuPolicy.uninstallGroup("en"));
        assertEquals("Удаление", SettingsMenuPolicy.uninstallGroup("ru"));
        assertEquals("Uninstall", SettingsMenuPolicy.uninstallButtonText("en"));
        assertEquals("Удалить", SettingsMenuPolicy.uninstallButtonText("ru"));
        assertEquals(
                SettingsMenuPolicy.checkboxTitle(0, "ru"),
                SettingsMenuPolicy.checkboxTitle(0, "ru-RU"));
        assertEquals(
                SettingsMenuPolicy.checkboxTitle(0, "en"),
                SettingsMenuPolicy.checkboxTitle(0, "fr"));
        assertEquals(
                SettingsMenuPolicy.checkboxDescription(0, "en"),
                SettingsMenuPolicy.checkboxDescription(0, null));
        assertEquals(3, SettingsMenuPolicy.startupModeCount());
        for (int index = 0; index < SettingsMenuPolicy.startupModeCount(); index++) {
            String mode = SettingsMenuPolicy.startupMode(index);
            assertFalse(SettingsMenuPolicy.startupLabel(index, "en").isEmpty());
            assertFalse(SettingsMenuPolicy.startupLabel(index, "ru").isEmpty());
            assertFalse(SettingsMenuPolicy.startupDescription(mode, "en").isEmpty());
            assertFalse(SettingsMenuPolicy.startupDescription(mode, "ru").isEmpty());
        }
        assertEquals("font-cyrillic:true", SettingsMenuPolicy.booleanPayload(0, true));
        assertEquals("agent:false", SettingsMenuPolicy.booleanPayload("agent", false));
        assertEquals("Voboost unavailable", SettingsMenuPolicy.versionHeader(null));
        assertEquals("Voboost 1", SettingsMenuPolicy.versionHeader(" 1 "));
        assertTrue(SettingsMenuPolicy.uninstallDescription("ru").contains("мультимедиа"));
        assertTrue(SettingsMenuPolicy.uninstallAwaitingConfirmation("en").contains("confirmation"));
        assertTrue(SettingsMenuPolicy.uninstallStarted("ru").contains("Удаление"));
        assertTrue(SettingsMenuPolicy.uninstallRetryableError("en").contains("retry"));
    }

    @Test
    void hostileTokensAndIndexesAreRejectedAcrossEveryWirePayload() {
        StringBuilder oversized = new StringBuilder();
        for (int index = 0; index < 129; index++) oversized.append('a');
        String[] invalid = {null, "", "UPPER", "bad_key", "bad/key", "рус"};
        for (String value : invalid) {
            assertInvalidOption(value, "key", "value");
            assertInvalidOption("agent", value, "value");
            assertInvalidOption("agent", "key", value);
        }
        assertInvalidOption(oversized.toString(), "key", "value");
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.booleanPayload((String) null, true);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.booleanPayload("", true);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.startupPayload("invalid");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.startupPayload(null);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.insertionIndex(8, 8);
                    }
                });
    }

    private static void assertInvalidOption(String agentId, String optionKey, String value) {
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        SettingsMenuPolicy.optionPayload(agentId, optionKey, value);
                    }
                });
    }
}
