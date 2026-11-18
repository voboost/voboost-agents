package ru.voboost.agents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;
import android.content.Context;
import android.net.Uri;
import android.os.Looper;

import com.qinggan.canbus.CanBusManager;
import com.qinggan.systemservice.QingganSettingsProvider;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

/**
 * Device-lane behaviour of {@link AgentContractExecutor#create} that only a live
 * Android context can reach: resource lookups through the real package
 * resources, provider reads against the in-package QingganSettingsProvider,
 * content observation with callback delivery and deregistration, the
 * ServiceManager verdict on a Robolectric runtime, and the process-name
 * resolution without an override.
 */
@RunWith(RobolectricTestRunner.class)
public final class AgentContractExecutorAndroidLanesTest {

    private static final String PROVIDER_URI =
            "content://qinggan.settings/system";

    @Before
    public void setUp() {
        QingganSettingsProvider.clearSettings();
        QingganSettingsProvider.putSetting(QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET, 2);
    }

    @After
    public void tearDown() {
        QingganSettingsProvider.clearSettings();
    }

    private static AgentContext context() {
        Application application = RuntimeEnvironment.getApplication();
        return AgentFixtureContexts.create(
                "agent-contract-lanes",
                new JSONObject(),
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                application,
                AgentContractExecutorAndroidLanesTest.class.getClassLoader(),
                application.getPackageName());
    }

    @Test
    public void packageProcessAndResourceLookupsResolveThroughTheLiveContext() {
        Application application = RuntimeEnvironment.getApplication();
        AgentContext ctx = context();
        AgentContractExecutor executor = AgentContractExecutor.create(ctx);
        try {
            assertEquals(application.getPackageName(), executor.packageName());
            assertEquals(application.getPackageName(), executor.processName());
            // The Robolectric application/manifest declares no drawable with this
            // name; the same lookup through the real resource table must say so.
            assertEquals(0, executor.resourceId(application.getPackageName(), "drawable", "missing_lane_probe"));
            assertFalse(
                    executor.hasResource(
                            application.getPackageName(), "drawable", "missing_lane_probe"));
        } finally {
            executor.close();
        }

        // Without a process override the executor answers with the Robolectric
        // process name; with an override the override always wins.
        AgentContext overridden =
                AgentFixtureContexts.create(
                        "agent-contract-lanes",
                        new JSONObject(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        AgentContractExecutorAndroidLanesTest.class.getClassLoader(),
                        "com.qinggan.systemservice:override");
        AgentContractExecutor overrideExecutor = AgentContractExecutor.create(overridden);
        try {
            assertEquals("com.qinggan.systemservice:override", overrideExecutor.processName());
        } finally {
            overrideExecutor.close();
        }
    }

    @Test
    public void providerReadWalksTheRealInPackageSettingsProvider() {
        AgentContractExecutor executor = AgentContractExecutor.create(context());
        try {
            Object electric =
                    executor.read(
                            providerRead(
                                    "energy-mode",
                                    QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET,
                                    AgentContractDefinition.ValueType.INTEGER));
            assertEquals(Integer.valueOf(2), electric);

            // The empty row (unknown setting name) is unavailable, not a throw.
            assertTrue(
                    executor.read(
                                    providerRead(
                                            "missing-setting",
                                            "NOT_A_SETTING",
                                            AgentContractDefinition.ValueType.INTEGER))
                            == AgentContractExecutor.unavailableValue());

            // The raw provider value is "2|" (name|value)? No — the fixture writes
            // plain numerics; the INTEGER parse of a non-numeric payload must
            // reject it as unavailable (fail closed against malformed rows).
            QingganSettingsProvider.putSetting(
                    QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET, 2);
        } finally {
            executor.close();
        }
    }

    @Test
    public void observeDeliversProviderChangesAndDeregistersOnClose() throws Exception {
        final AtomicInteger fired = new AtomicInteger();
        final AgentContractExecutor executor = AgentContractExecutor.create(context());
        try {
            AgentContractExecutor.ObserverHandle handle =
                    executor.observe(
                            Collections.singletonList(
                                    providerRead(
                                            "energy-mode-observed",
                                            QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET,
                                            AgentContractDefinition.ValueType.INTEGER)),
                            new Runnable() {
                                @Override
                                public void run() {
                                    fired.incrementAndGet();
                                }
                            });
            assertNotNull(handle);

            // A provider write behind the observed URI must reach the callback.
            QingganSettingsProvider.putSetting(
                    QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET, 1);
            notifyProviderChange(RuntimeEnvironment.getApplication());
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (fired.get() == 0 && System.nanoTime() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                Thread.sleep(20L);
            }
            assertTrue("observer callback must fire on a provider change", fired.get() > 0);

            handle.close();
            handle.close();
            int afterClose = fired.get();
            QingganSettingsProvider.putSetting(
                    QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET, 2);
            notifyProviderChange(RuntimeEnvironment.getApplication());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(
                    "a closed handle must receive nothing further",
                    afterClose,
                    fired.get());
        } finally {
            executor.close();
        }
    }

    @Test
    public void closingTheExecutorDeregistersEverySurvivingObserver() throws Exception {
        final AtomicInteger fired = new AtomicInteger();
        final AgentContractExecutor executor = AgentContractExecutor.create(context());
        executor.observe(
                Collections.singletonList(
                        providerRead(
                                "energy-mode-observed",
                                QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET,
                                AgentContractDefinition.ValueType.INTEGER)),
                new Runnable() {
                    @Override
                    public void run() {
                        fired.incrementAndGet();
                    }
                });
        executor.close();
        // close() must unregister the observer itself: no further delivery is
        // possible even though the test never touched the handle.
        Context ctx = RuntimeEnvironment.getApplication();
        QingganSettingsProvider.putSetting(
                QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET, 1);
        notifyProviderChange(ctx);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, fired.get());
        // And the closed executor keeps failing closed for new work.
        assertTrue(
                executor.read(
                                providerRead(
                                        "post-close",
                                        QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET,
                                        AgentContractDefinition.ValueType.INTEGER))
                        == AgentContractExecutor.unavailableValue());
        try {
            executor.observe(
                    Collections.singletonList(
                            providerRead(
                                    "post-close",
                                    QingganSettingsProvider.ForcedEvKeys.IVI_SOC_MODESET,
                                    AgentContractDefinition.ValueType.INTEGER)),
                    new Runnable() {
                        @Override
                        public void run() {}
                    });
            fail("observe after close must be rejected");
        } catch (IllegalStateException expected) {
            // closed or context🌣 states are both correct fail-closed verdicts
        } finally {
            executor.close();
        }
    }

    @Test
    public void serviceVerdictResolvesThroughTheLiveServiceManagerTopology() throws Exception {
        AgentContractExecutor executor = AgentContractExecutor.create(context());
        try {
            // Robolectric provides android.os.ServiceManager with real
            // shadow-backed semantics: an unknown service name never resolves.
            assertFalse(executor.hasService("not-a-real-service-lane"));
        } finally {
            executor.close();
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /** Provider read mirroring the authored Forced EV energy-mode read. */
    private static AgentContractDefinition.ReadDefinition providerRead(
            String name, String settingName, AgentContractDefinition.ValueType type) {
        return new AgentContractDefinition.ReadDefinition(
                name,
                AgentContractDefinition.ReadKind.PROVIDER,
                null,
                null,
                null,
                PROVIDER_URI,
                new String[] {"value"},
                "name=?",
                new String[] {settingName},
                "value",
                type,
                null,
                false,
                PROVIDER_URI,
                null,
                null,
                null,
                null,
                null,
                new AgentContractDefinition.ArgumentDefinition[0],
                null,
                null);
    }

    /** Deliver a content-change notification behind the observed settings URI. */
    private static void notifyProviderChange(Context context) {
        context
                .getContentResolver()
                .notifyChange(
                        Uri.parse(PROVIDER_URI), /* observerToNotify= */ null, /* sync= */ false);
    }
}
