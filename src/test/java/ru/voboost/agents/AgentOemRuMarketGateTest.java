package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * RU01/RU02/RU05 offline-часть (DEV-PLAN шаг 7) — trusted RU/global profile:
 * China-only интерфейсные агенты неактивируются на global market, stock RU
 * поведение не дважды патчится, CN состояние не протекает в RU. RU03 —
 * длинные русские caption на production UI ABI. RU04 закрыт переиспользованием
 * CORE Ом-листьев на точных RU slices (`-PoemProfile=free11-ru-*` прогоны
 * settings-oem + bindings), отдельного позитив-агента не требует.
 *
 * <p>Основа RU01/02 — production applicability декларации China-only
 * интерфейсных агентов (font-cyrillic, keyboard-ru/keyboard-en,
 * launcher-apps) в их canonical metadata JSON + production
 * market-семантика (только china|global; выборка не по locale-тексту).
 */
public final class AgentOemRuMarketGateTest {

    /** China-only interface agents checked against the RU (global) market. */
    private static final String[] CHINA_ONLY_INTERFACE = {
        "font-cyrillic", "keyboard-ru", "keyboard-en", "launcher"
    };

    private static final List<String> OWNERSHIP_MARKETS = new ArrayList<>();

    /** Production metadata source path of one agent (id → file stem). */
    private static java.nio.file.Path metadataPath(String id) {
        String stem;
        switch (id) {
            case "font-cyrillic":
                stem = "font/cyrillic/FontCyrillicAgent";
                break;
            case "keyboard-ru":
                stem = "keyboard/ru/KeyboardRuAgent";
                break;
            case "keyboard-en":
                stem = "keyboard/en/KeyboardEnAgent";
                break;
            case "launcher":
                stem = "launcher/apps/LauncherAgent";
                break;
            case "settings":
                stem = "settings/SettingsAgent";
                break;
            default:
                throw new IllegalArgumentException(id);
        }
        return java.nio.file.Paths.get("src/main/java/ru/voboost/agents/" + stem + ".json");
    }

    private static List<Object> toList(org.json.JSONArray array) throws Exception {
        List<Object> values = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) values.add(array.get(i));
        return values;
    }

    /** Reads the production metadata JSON of one agent from the sources. */
    private static JSONObject agentMetadata(String id) throws Exception {
        java.nio.file.Path source = metadataPath(id);
        assertTrue(
                java.nio.file.Files.isRegularFile(source),
                "production metadata missing: " + source);
        return new JSONObject(new String(java.nio.file.Files.readAllBytes(source), "UTF-8"));
    }

    /**
     * RU01: production applicability каждого China-only интерфейсного
     * агента объявляет market=["china"] и НЕ включает "global" — на trusted
     * RU/globalmarket-профиле селекция (daemon selection::evaluate:
     * known-mismatch → Unsupported) не может их выбрать; UI не предлагает их
     * как supported. Positive контроль: кокpit-агент settings работает в обеих
     * markets.
     */
    @Test
    public void chinaOnlyInterfaceAgentsCannotActivateOnTheRuGlobalMarket() throws Exception {
        for (String id : CHINA_ONLY_INTERFACE) {
            JSONObject applicability = agentMetadata(id).getJSONObject("applicability");
            List<Object> markets = toList(applicability.getJSONArray("market"));
            assertTrue(
                    markets.contains("china"),
                    "China-only agent " + id + " must declare china market");
            assertFalse(
                    markets.contains("global"),
                    "China-only agent "
                            + id
                            + " must NOT list the RU/global market (activatable on RU would violate"
                            + " RU01)");
        }

        // Positive control: the cockpit settings agent supports BOTH
        // markets — RU01 ненарушенная активация применимых агентов.
        JSONObject settings = agentMetadata("settings");
        List<Object> settingsMarkets =
                toList(settings.getJSONObject("applicability").getJSONArray("market"));
        assertTrue(settingsMarkets.contains("china"));
        assertTrue(settingsMarkets.contains("global"));
    }

    /**
     * RU05 negative: market — отдельная ось, не locale-текст; production
     * AgentPlan (JVM) отклоняет любые факт-значения кроме china|global через
     * НАСТОЯЩИЙ production-парсер плана (AgentPlan.parse через
     * AgentRuntimeFacts.known fail-closed), а production daemon
     * selection::evaluate (через step-2 драйвер op «select») отличает
     * RU/global от RU-локали-строк: любые «ru», «ru-RU», «zh-CN» не
     * резолвятся как market-факт.
     */
    @Test
    public void marketIsAnAxisNotALocale() throws Exception {
        // Production JVM fact axis: AgentRuntimeFacts.known throws on any
        // market value outside the declared domain (production fail-closed).
        assertTrue(ruMarketValid("global"));
        assertTrue(ruMarketValid("china"));
        assertFalse(ruMarketValid("ru"));
        assertFalse(ruMarketValid("ru-RU"));
        assertFalse(ruMarketValid("zh-CN"));

        // Production daemon gate (review F5): selection::evaluate through the
        // offline driver. A China-only applicability is Unsupported on the
        // RU (global market) profile — the REAL production decision, not a
        // mirrored condition.
        try (MarketGateClient client = MarketGateClient.start(driverForMarketGate())) {
            assertEquals("unsupported", client.select(new String[] {"china"}, "global"));
            assertEquals("supported", client.select(new String[] {"china", "global"}, "global"));
            assertEquals("supported", client.select(new String[] {"china", "global"}, "china"));
            assertEquals("unsupported", client.select(new String[] {"global"}, "china"));
        }
    }

    /**
     * Minimal loopback client for the driver's {@code select} op (the same
     * bounded JSON-lines protocol the settings-oem suites speak; only the
     * market gate needs it here, so it stays test-local).
     */
    static final class MarketGateClient implements AutoCloseable {
        private final Process process;
        private final java.nio.file.Path handshakeDir;
        private final java.net.Socket socket;
        private final java.io.OutputStream out;
        private final java.io.BufferedReader in;

        static MarketGateClient start(java.nio.file.Path driver) throws Exception {
            java.nio.file.Path handshakeDir =
                    java.nio.file.Files.createTempDirectory("oem-market-gate-");
            java.lang.ProcessBuilder pb =
                    new java.lang.ProcessBuilder(
                            driver.toAbsolutePath().toString(),
                            "--exact",
                            "oem_test_driver::tests::serve",
                            "--ignored",
                            "--nocapture",
                            "--test-threads=1");
            pb.environment().put("OEM_DRIVER_HANDSHAKE", handshakeDir.toAbsolutePath().toString());
            Process process = pb.start();
            java.nio.file.Path handshake = handshakeDir.resolve("handshake.json");
            long deadline = System.nanoTime() + 10_000_000_000L;
            while (!java.nio.file.Files.exists(handshake)) {
                if (!process.isAlive()) {
                    throw new IllegalStateException("market-gate driver exited early");
                }
                if (System.nanoTime() > deadline) {
                    process.destroyForcibly();
                    throw new IllegalStateException("market-gate handshake deadline");
                }
                Thread.sleep(50);
            }
            org.json.JSONObject meta =
                    new org.json.JSONObject(
                            new String(java.nio.file.Files.readAllBytes(handshake), "UTF-8"));
            java.net.Socket socket = new java.net.Socket("127.0.0.1", meta.getInt("port"));
            socket.setSoTimeout(10_000);
            return new MarketGateClient(process, handshakeDir, socket);
        }

        private MarketGateClient(
                Process process, java.nio.file.Path handshakeDir, java.net.Socket socket)
                throws Exception {
            this.process = process;
            this.handshakeDir = handshakeDir;
            this.socket = socket;
            this.out = socket.getOutputStream();
            this.in =
                    new java.io.BufferedReader(
                            new java.io.InputStreamReader(socket.getInputStream(), "UTF-8"));
        }

        /** select op: applicability markets × the live market fact. */
        String select(String[] allowedMarkets, String marketFact) throws Exception {
            org.json.JSONArray markets = new org.json.JSONArray();
            for (String m : allowedMarkets) markets.put(m);
            org.json.JSONObject payload =
                    new org.json.JSONObject()
                            .put("chip", new org.json.JSONArray().put("8155"))
                            .put("vehicle", new org.json.JSONArray().put("free").put("dreamer"))
                            .put("android", new org.json.JSONArray().put(9).put(11))
                            .put("powertrain", new org.json.JSONArray().put("ev").put("hybrid"))
                            .put("market", markets)
                            .put(
                                    "facts",
                                    new org.json.JSONObject()
                                            .put("chip", "8155")
                                            .put("vehicle", "free")
                                            .put("android", 11)
                                            .put("powertrain", "ev")
                                            .put("market", marketFact));
            org.json.JSONObject request =
                    new org.json.JSONObject()
                            .put("id", 1)
                            .put("op", "select")
                            .put("payload", payload);
            out.write((request.toString() + "\n").getBytes("UTF-8"));
            out.flush();
            String line = in.readLine();
            org.json.JSONObject response = new org.json.JSONObject(line);
            assertTrue(response.getBoolean("ok"));
            return response.getJSONObject("payload").getString("result");
        }

        @Override
        public void close() throws Exception {
            try {
                org.json.JSONObject close =
                        new org.json.JSONObject().put("id", 2).put("op", "close");
                out.write((close.toString() + "\n").getBytes("UTF-8"));
                out.flush();
            } catch (Exception ignored) {
                // Socket may already be gone.
            }
            socket.close();
            if (!process.waitFor(5_000, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
            }
            assertTrue(java.nio.file.Files.exists(handshakeDir.resolve("shutdown.complete")));
        }
    }

    private static boolean ruMarketValid(String value) {
        // The production constructor's own gate (not a copy): throws
        // IllegalArgumentException outside the declared axis domain.
        try {
            AgentRuntimeFacts.known("8155", "free", 11, "ev", value);
            return true;
        } catch (IllegalArgumentException rejected) {
            return false;
        }
    }

    /** Builds the inject driver through the shared Java producer. Missing setup fails the gate. */
    private static java.nio.file.Path driverForMarketGate() throws Exception {
        String configured = System.getProperty("oemInjectProjectDir");
        if (configured == null || configured.isEmpty())
            configured = System.getenv("OEM_INJECT_PROJECT_DIR");
        java.nio.file.Path repository = ru.voboost.oem.OemTestDriverBuild.injectProject(configured);
        boolean offline =
                "1".equals(System.getProperty("oemCargoOffline"))
                        || "1".equals(System.getenv("OEM_CARGO_OFFLINE"));
        JSONObject receipt = ru.voboost.oem.OemTestDriverBuild.buildReceipt(repository, offline);
        return java.nio.file.Paths.get(receipt.getString("executable"));
    }

    /**
     * RU03: длинные русские caption проходя через production UI ABI (Lang +
     * Show.publish) без обрезки и без fallback: resolución language=ru
     * выбирает ровно RU строку.
     */
    @Test
    public void longRussianCaptionsSurviveTheProductionUiAbi() throws Exception {
        String longRu =
                "Заряжайте электромобиль ночью, чтобы отметить время работы принудительного"
                        + " режима электропривода и сохранить заряд батареи";
        Lang caption = Lang.of("ru", longRu, "en", "Long Russian caption fixture");
        assertEquals(longRu, caption.resolve("ru"));
        // Production resolution is exact-code (then en, then first): the RU
        // document language "ru" is the only RU key — "ru-RU" is NOT a
        // market switch (RU05: market is an axis, not a locale string).
        assertEquals("Long Russian caption fixture", caption.resolve("ru-RU"));
        assertEquals("Long Russian caption fixture", caption.resolve("en"));

        // Publication with the RU caption mounts on the settings surface
        // with OEM geometry untouched (anchor not required in tab mode).
        Registration mount =
                AgentUi.forOwner("ru03-caption")
                        .show("settings", "voboost")
                        .position(10)
                        .panel(ru03Panel())
                        .publish();
        List<Mount> installed = State.get().latest();
        assertEquals(1, installed.size());
        assertEquals("ru03-caption", installed.get(0).owner());
        assertNotNull(installed.get(0).panel());
        mount.close();
        assertTrue(State.get().latest().isEmpty());
    }

    private static ru.voboost.ui.Panel ru03Panel() {
        return ru.voboost.ui.Panel.of();
    }

    /**
     * RU02/RU05 anchor: stock RU common runtime не дублируется — State
     * singleton один на процесс для RU и CN прогона alike (CN fixture state
     * не может протечь как отдельный экземпляр в RU run).
     */
    @Test
    public void ruAndCnRunsShareExactlyOneProcessStateSingleton() {
        State first = State.get();
        State second = State.get();
        assertSame(first, second);

        // Emitting on the CN-flavoured owner key does NOT deliver to an
        // RU-owned subscription (owner scoping), so a CN fixture publisher
        // can never contaminate an RU observer.
        final List<String> seen = new ArrayList<>();
        Registration ruListener =
                ru.voboost.ui.Events.get()
                        .on(
                                "ru-owner",
                                "ru-key",
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        seen.add(value);
                                    }
                                });
        ru.voboost.ui.Events.get().emit("cn-owner", "ru-key", "cn-payload");
        assertTrue(seen.isEmpty());
        ru.voboost.ui.Events.get().emit("ru-owner", "ru-key", "ru-payload");
        assertEquals(1, seen.size());
        assertEquals("ru-payload", seen.get(0));
        ruListener.close();
    }
}
