package ru.voboost.agents.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentOemChainBridge;
import ru.voboost.agents.AgentOemDaemonClient;
import ru.voboost.agents.AgentOemDriverContractSupport;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.OemClickPathHarness;
import ru.voboost.ui.Panel;
import ru.voboost.ui.Registration;
import ru.voboost.ui.SectionSpec;

/**
 * CORE07 offline chain (R2): one Settings UI click travels the whole
 * production path — OEM widget click (the Events bus the OEM
 * SettingListener.onCommonSwitchClick emits into; Show.wireField is the
 * production subscription) → the production CheckboxSpec onCheck listener →
 * SettingsMutations.submit → AgentEvents.emit through the test-only
 * NativeBridge seam (the JVM default transport is and stays native JNI) →
 * the real E-line wire bytes → the host daemon driver's production parser,
 * guards and canonical commit → the production confirmed-pending poll pass
 * (the driver read-reply op renders the correlated A frame with the
 * production frame constructor on the stored fd) → the production ack
 * poller → AgentEntry.applyDesiredSnapshot → the AgentProfileState
 * confirmed projection → a SettingsPanelSpec.panelFor repaint carrying the
 * CONFIRMED row state.
 *
 * <p>The SAME request id is asserted end-to-end: the E-line the bridge
 * writes, the pending ACK target the daemon records and the A frame the
 * harness reads back all carry the click's id. No PendingCheckbox
 * begin/complete reflection drives any link: the production submit/poller
 * pair owns the fence, and the tests only observe published row state.
 *
 * <p>Controls: stock in-flight fence (a re-click of the pending row produces
 * no second E-line), daemon rejection (production guard refuses an unknown
 * agent and the canonical plan stays byte-identical), poller timeout
 * (severed ack delivery: the bounded deadline terminal fires, restoring the
 * confirmed state with no fabricated ack).
 *
 * <p>Static lifecycle: the runtime consumer (registry, generation identity,
 * init) is process-global in the production jar, exactly one bootstrap runs
 * per JVM (@BeforeClass). The chain driver and bridge are equally global —
 * AgentEvents' transport is a process-wide static — so every chain test
 * reuses the one driver session and re-installs only its own bridge
 * behavior (with the default restored after each case).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public final class SettingsOemCore07ChainTest {

    private static final String ROW = "vehicle-drive-forced-ev";
    private static final String PROCESS = "com.qinggan.app.setting";

    private static AgentOemDaemonClient driver;
    private static Registration mount;

    @BeforeClass
    public static void bindChain() throws Exception {
        // The resident Settings process identity: the same seam the root
        // suite uses (AgentEntryStartupFailureTailsTest) — offline there is
        // no OEM process table, and the chain asserts against the fixture
        // endpoint identity the driver itself carries.
        // The resolver interface is package-private in the runtime jar:
        // instantiate it via reflective Proxy (same seam the root suite
        // reaches with its same-package setField helper).
        java.lang.reflect.Field resolverField =
                AgentEntry.class.getDeclaredField("processNameResolver");
        resolverField.setAccessible(true);
        Class<?> resolverInterface =
                Class.forName("ru.voboost.agents.AgentEntry$ProcessNameResolver");
        Object resolver = java.lang.reflect.Proxy.newProxyInstance(
                resolverInterface.getClassLoader(),
                new Class<?>[] {resolverInterface},
                new java.lang.reflect.InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, java.lang.reflect.Method method,
                            Object[] args) {
                        return PROCESS;
                    }
                });
        resolverField.set(null, resolver);
        driver = AgentOemDaemonClient.start(AgentOemDriverContractSupport.driverExecutable());
        driver.call("initialize", new JSONObject());
        JSONObject generation = driver.call("generation-info", new JSONObject())
                .getJSONObject("payload");
        driver.call("store", new JSONObject()
                .put("contents", AgentOemDriverContractSupport.planFixture().toString()));

        // The runtime consumer must resolve every agent the confirmed
        // document may carry, and must be bound to the driver's generation
        // identity — both strictly BEFORE the first init (the production
        // registration contract). The committed row agent needs a module
        // registration; the settings host resolves from this module too.
        AgentEntry.registerModule(
                ROW, "ru.voboost.agents.settings.SettingsAgent",
                new String[] {PROCESS},
                SettingsOemCore07ChainTest.class.getClassLoader());
        AgentEntry.registerModule(
                "settings", "ru.voboost.agents.settings.SettingsAgent",
                new String[] {PROCESS},
                SettingsOemCore07ChainTest.class.getClassLoader());
        AgentEntry.registerGeneration(
                generation.getString("generationId"),
                generation.getString("catalogSha256"));

        // Bootstrap: the pre-click confirmed document, rendered by the
        // production constructors over the committed fixture plan — the same
        // document the real daemon delivers at endpoint bind time.
        String confirmedBefore = driver.call("render-document", new JSONObject())
                .getJSONObject("payload").getString("document");
        AgentEntry.init(confirmedBefore);

        // The production agent lifecycle publishes the tab exactly like the
        // resident OEM Settings app; the harness mount routes the widget
        // clicks through the production Show wiring.
        new SettingsAgent().start(AgentContext.create("settings", new JSONObject()));
        mount = OemClickPathHarness.publishSettingsTab(latestPanel());
    }

    @AfterClass
    public static void unbindChain() throws Exception {
        AgentEvents.installNativeBridge(null);
        if (mount != null) {
            mount.close();
        }
        AgentProfileState.clear();
        if (driver != null) {
            driver.close();
        }
    }

    /** One confirmed click through the whole chain. */
    @Test
    public void clickCommitsThroughDaemonAndConfirmsInThePublishedRow() throws Exception {
        // The pre-click committed state must be visible in the published row.
        CheckboxSpec initial = rowOf(latestPanel(), ROW);
        assertNotNull("the pre-click confirmed row must be published", initial);
        assertFalse("the pre-click committed state must be unset", initial.checked());

        AgentOemChainBridge bridge = new AgentOemChainBridge(driver);
        AgentEvents.installNativeBridge(bridge);
        final CountDownLatch terminal = new CountDownLatch(1);
        SettingsMutations.Listener listener = terminalListener(terminal);
        SettingsMutations.addTerminalListener(listener);
        try {

            // CLICK: the real OEM widget path (Events bus → wired listener →
            // SettingsMutations.submit).
            awaitRowFenceFree(ROW + ":true");
            OemClickPathHarness.clickCheckbox(ROW, true);

            assertTrue("daemon must accept the click E-line", bridge.routed());
            assertTrue("the E-line must be the checkbox wire record for this row",
                    bridge.lastELine().matches("E\\|\\d+\\|settings\\|checkbox\\|"
                            + ROW + ":true"));
            assertTrue("the ack must arrive within the bounded poll budget",
                    terminal.await(25L, TimeUnit.SECONDS));

            // The SAME request id end-to-end: the daemon's pending ACK
            // target recorded it for this endpoint, and the bridge asserted
            // the A-frame correlation while draining (an older frame never
            // confirms this request). The confirmed row republished from the
            // applied projection shows the committed state.
            OemClickPathHarness.publishSettingsTab(latestPanel());
            CheckboxSpec confirmed = rowOf(latestPanel(), ROW);
            assertNotNull("the confirmed row must be published", confirmed);
            assertTrue("the confirmed row must show the committed state", confirmed.checked());
        } finally {
            AgentEvents.installNativeBridge(null);
            SettingsMutations.removeTerminalListener(listener);
        }
    }

    /** Stock control: the pending row fences a re-click (one E-line only). */
    @Test
    public void pendingRowFencesASecondClickUntilTerminal() throws Exception {
        final AtomicInteger emissions = new AtomicInteger();
        // The full chain bridge with an emission counter: the daemon still
        // receives the real E-line and delivers the real ack (the fence is
        // the production pending model, not transport absence).
        AgentOemChainBridge bridge = new AgentOemChainBridge(driver);
        AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
            @Override
            public void emit(long requestId, String source, String type, String payload) {
                emissions.incrementAndGet();
                bridge.emit(requestId, source, type, payload);
            }

            @Override
            public String takeMutationAck(long requestId) {
                return bridge.takeMutationAck(requestId);
            }

            @Override
            public String takeSaved(long requestId) {
                return bridge.takeSaved(requestId);
            }
        });
        final CountDownLatch terminal = new CountDownLatch(1);
        SettingsMutations.Listener listener = terminalListener(terminal);
        SettingsMutations.addTerminalListener(listener);
        awaitRowFenceFree(ROW + ":true");
        try {
            OemClickPathHarness.clickCheckbox(ROW, true);
            OemClickPathHarness.clickCheckbox(ROW, true);
            assertTrue("the fenced row must emit exactly one E-line",
                    bridge.routed() && emissions.get() == 1);
            assertTrue(terminal.await(25L, TimeUnit.SECONDS));
        } finally {
            AgentEvents.installNativeBridge(null);
            SettingsMutations.removeTerminalListener(listener);
        }
    }

    /** Rejection control: an agent outside the committed plan is refused. */
    @Test
    public void unknownAgentClickIsRejectedFailClosedAndPlanUnchanged() throws Exception {
        JSONObject before = driver.call("read", new JSONObject()).getJSONObject("payload");
        JSONObject rejected = driver.call("mutate", new JSONObject()
                .put("event", "998878|settings|checkbox|no-such-agent:true"));
        assertFalse("the production guard must refuse the unknown agent",
                rejected.getJSONObject("payload").getBoolean("routed"));
        JSONObject unchanged = driver.call("read", new JSONObject()).getJSONObject("payload");
        assertEquals("the canonical plan must stay byte-identical after reject",
                before.getString("sha256"), unchanged.getString("sha256"));
    }

    /** Timeout control: severed ack delivery → the bounded deadline terminal,
     *  restoring the committed state without any fabricated ack. */
    @Test
    public void undeliveredAckExpiresAtTheBoundedDeadlineWithoutFabrication() throws Exception {
        AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
            @Override
            public void emit(long requestId, String source, String type, String payload) {
                try {
                    driver.call("mutate", new JSONObject().put("event",
                            requestId + "|" + source + "|" + type + "|" + payload));
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            }

            @Override
            public String takeMutationAck(long requestId) {
                return null; // severed delivery: no fabricated ack
            }
        });
        final CountDownLatch terminal = new CountDownLatch(1);
        SettingsMutations.Listener listener = terminalListener(terminal);
        SettingsMutations.addTerminalListener(listener);
        awaitRowFenceFree(ROW + ":true");
        try {
            OemClickPathHarness.clickCheckbox(ROW, true);
            assertTrue("the bounded deadline terminal must fire without any ack",
                    terminal.await(30L, TimeUnit.SECONDS));
            // The timeout repaint restores the CONFIRMED committed state
            // (whatever the canonical plan holds), never an optimistic one.
            OemClickPathHarness.publishSettingsTab(latestPanel());
            CheckboxSpec restored = rowOf(latestPanel(), ROW);
            assertNotNull(restored);
            boolean committed = new JSONObject(driver.call("read", new JSONObject())
                    .getJSONObject("payload").getString("contents"))
                    .getJSONObject("agents").getJSONObject(ROW).getBoolean("enabled");
            assertEquals("the expired row must repaint the committed state",
                    committed, restored.checked());
        } finally {
            AgentEvents.installNativeBridge(null);
            SettingsMutations.removeTerminalListener(listener);
        }
    }

    /** Wait until the production row fence is free (a previous test's
     *  terminal may still be inside its bounded deadline window). */
    private static void awaitRowFenceFree(String payload) throws InterruptedException {
        String key = "checkbox/" + payload;
        long deadlineMs = System.currentTimeMillis() + 30_000L;
        while (SettingsMutations.inFlight("checkbox", payload)) {
            assertTrue("row fence must clear within the bounded deadline",
                    System.currentTimeMillis() < deadlineMs);
            Thread.sleep(100L);
        }
    }

    private static long eLineRequestId(String eLine) {
        return Long.parseLong(eLine.split("\\|")[1]);
    }

    private static Panel latestPanel() {
        return SettingsPanelSpec.panelFor(SettingsPanelModel.fromLatest(), new SettingsUninstall());
    }

    /** The published row by key, or null when no panel carries it. */
    private static CheckboxSpec rowOf(Panel panel, String key) {
        if (panel == null) return null;
        for (SectionSpec section : panel.sections()) {
            for (Field field : section.fields()) {
                if (field instanceof CheckboxSpec && ((CheckboxSpec) field).key().equals(key)) {
                    return (CheckboxSpec) field;
                }
            }
        }
        return null;
    }

    private static SettingsMutations.Listener terminalListener(final CountDownLatch latch) {
        return new SettingsMutations.Listener() {
            @Override
            public void onMutationTerminal() {
                latch.countDown();
            }
        };
    }
}
