package ru.voboost.agents;

import static org.junit.Assert.assertNotNull;

import java.nio.file.Path;

import org.json.JSONObject;

/** Shared Java driver receipt resolution and fixture plan for the OEM offline contract suites. */
public final class AgentOemDriverContractSupport {

    private AgentOemDriverContractSupport() {}

    /** Resolves the driver through the Java build producer and validates its existing receipt pin. */
    public static Path driverExecutable() throws Exception {
        String configured = System.getProperty("oemInjectProjectDir");
        if (configured == null || configured.isEmpty())
            configured = System.getenv("OEM_INJECT_PROJECT_DIR");
        Path repository = ru.voboost.oem.OemTestDriverBuild.injectProject(configured);
        boolean offline =
                "1".equals(System.getProperty("oemCargoOffline"))
                        || "1".equals(System.getenv("OEM_CARGO_OFFLINE"));
        JSONObject receipt = ru.voboost.oem.OemTestDriverBuild.buildReceipt(repository, offline);
        assertNotNull("driver receipt sha256 required", receipt.optString("sha256", null));
        Path executable = java.nio.file.Paths.get(receipt.getString("executable"));
        String expectedSha = System.getProperty("oemDriverSha");
        AgentOemDaemonClient.verifyExecutable(executable, expectedSha);
        if (!expectedSha.equals(receipt.getString("sha256"))) {
            throw new IllegalStateException("driver build receipt sha256 mismatch");
        }
        return executable;
    }

    /** The canonical strict fixture plan (daemon settings_ctx catalog). */
    public static JSONObject planFixture() throws Exception {
        return new JSONObject()
                .put("schemaVersion", 2)
                .put("userRevision", 0)
                .put("fieldRevisions", new JSONObject())
                .put("startup", "interface")
                .put(
                        "agents",
                        new JSONObject()
                                // Enable Settings so the panel can submit mutations.
                                .put(
                                        "settings",
                                        new JSONObject()
                                                .put("enabled", true)
                                                .put("options", new JSONObject()))
                                .put(
                                        "vehicle-drive-forced-ev",
                                        new JSONObject()
                                                .put("enabled", false)
                                                .put("options", new JSONObject()))
                                // Outing requires both cataloged option keys.
                                .put(
                                        "vehicle-drive-outing",
                                        new JSONObject()
                                                .put("enabled", false)
                                                .put(
                                                        "options",
                                                        new JSONObject()
                                                                .put("exit-target", "comfort")
                                                                .put("above-speed", "exit"))));
    }
}
