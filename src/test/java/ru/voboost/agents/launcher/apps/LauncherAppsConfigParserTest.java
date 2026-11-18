package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;

class LauncherAppsConfigParserTest {
    @Test
    void daemonLocaleProjectionAcceptsOnlyLiteralBooleanRussianEnablement() {
        String base = "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{}";
        assertEquals(new LauncherAppsConfig(), LauncherAppsConfigParser.parse(base + "}"));
        assertEquals(
                new LauncherAppsConfig(),
                LauncherAppsConfigParser.parse(base + ",\"i18nRuEnabled\":false}"));
        assertEquals(
                new LauncherAppsConfig(),
                LauncherAppsConfigParser.parse(base + ",\"i18nRuEnabled\":true}"));
        assertReason(base + ",\"i18nRuEnabled\":\"true\"}", "invalid-launcher-locale-enablement");
        assertReason(base + ",\"i18nRuEnabled\":1}", "invalid-launcher-locale-enablement");
        assertReason(base + ",\"i18nRuEnabled\":null}", "invalid-launcher-locale-enablement");
        assertReason(base + ",\"i18nEnEnabled\":true}", "invalid-launcher-config-fields");
    }

    @Test
    void parsesCompleteVisibilitySlice() throws Exception {
        LauncherAppsConfig parsed =
                LauncherAppsConfigParser.parse(
                        new AgentConfig(
                                new JSONObject()
                                        .put("schemaVersion", 2)
                                        .put("enabled", true)
                                        .put("itemVisibility", new JSONObject()),
                                true));

        assertEquals(new LauncherAppsConfig(), parsed);
    }

    @Test
    void rejectsMissingDisabledAndUnknownFields() throws Exception {
        assertReason(null, "configuration-required");
        assertEquals(
                "configuration-required",
                assertThrows(
                                LauncherAppsConfigException.class,
                                new Executable() {
                                    @Override
                                    public void execute() {
                                        LauncherAppsConfigParser.parse(
                                                new AgentConfig(new JSONObject(), false));
                                    }
                                })
                        .reason());
        assertReason("{}", "configuration-required");
        assertReason(
                "{\"schemaVersion\":1,\"builtInPlacement\":\"show\"}",
                "invalid-launcher-config-fields");
        assertReason("{\"schemaVersion\":1,\"folders\":[]}", "invalid-launcher-config-fields");
        assertReason("{\"schemaVersion\":1,\"items\":{}}", "invalid-launcher-config-fields");
    }

    @Test
    void rejectsMalformedDuplicateAndUnsupportedSchemas() {
        assertReason("not-json", "invalid-launcher-config");
        assertReason("[]", "invalid-launcher-config");
        assertReason("{\"schemaVersion\":1,\"schemaVersion\":1}", "invalid-launcher-config");
        assertReason("{\"schemaVersion\":0}", "unsupported-config-schema");
        assertReason("{\"schemaVersion\":1.0}", "invalid-launcher-config-schema");
        assertReason("{\"schemaVersion\":\"1\"}", "invalid-launcher-config-schema");
    }

    @Test
    void enforcesUtf8ByteLimitBeforeParsing() {
        StringBuilder oversized = new StringBuilder("{\"padding\":\"");
        for (int index = 0; index < 33 * 1024; index++) oversized.append("я");
        oversized.append("\"}");
        assertReason(oversized.toString(), "launcher-config-too-large");
    }

    @Test
    void preservesVisibilityAndRejectsMalformedIdentityAndNonBooleanValue() {
        LauncherAppsConfig parsed =
                LauncherAppsConfigParser.parse(
                        "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{\"i.1111111111111111111111111111111111111111111111111111111111111111\":false}}");
        org.junit.jupiter.api.Assertions.assertFalse(
                parsed.visible(
                        "i.1111111111111111111111111111111111111111111111111111111111111111"));
        org.junit.jupiter.api.Assertions.assertTrue(
                parsed.visible(
                        "i.2222222222222222222222222222222222222222222222222222222222222222"));
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{\"label\":false}}",
                "invalid-launcher-identity");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{\"i.1111111111111111111111111111111111111111111111111111111111111111\":0}}",
                "invalid-launcher-visibility");
        assertReason("{\"schemaVersion\":1}", "unsupported-config-schema");
    }

    private static void assertReason(String raw, String reason) {
        LauncherAppsConfigException failure =
                assertThrows(
                        LauncherAppsConfigException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                LauncherAppsConfigParser.parse(raw);
                            }
                        });
        assertEquals(reason, failure.reason());
    }
}
