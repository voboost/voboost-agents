package com.qinggan.systemservice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.DFVehicleState;
import com.qinggan.canbus.VehicleState;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Forced EV contract fixture tests for {@code :stubs:systemservice}.
 *
 * <p>These tests prove that the stub models the host side of the Forced EV
 * contract, exercising the same symbols and call sequence the real
 * {@code ForcedEvAgent} uses via reflection:
 *
 * <ol>
 *   <li>reflection contract: {@code DFVehicleState.IVI_SOC_MODESET},
 *       no-arg static {@code CanBusManager.getInstance()},
 *       {@code setVehicleState(VehicleState, int)};
 *   <li>provider query shape {@code name=?}/{@code value} on
 *       {@code content://qinggan.settings/system};
 *   <li>observable {@code 2 -> 5} result through the agent's exact call path;
 *   <li>apply only for Electric {@code 2} (Hybrid/Save/other are NOT overridden);
 *   <li>retry/readiness on early application unavailability
 *       ({@code getInstance()} throws {@code IllegalStateException} before
 *       {@code markConnected()});
 *   <li>enable/disable ContentObserver lifecycle (register on enable,
 *       unregister on disable).
 * </ol>
 *
 * <p>The "should apply" decision logic itself lives in {@code ForcedEvAgent} and
 * is unit-tested there. Here we assert the host fixture exposes exactly the
 * symbols, query shape, and observable result that decision feeds on and writes
 * to.
 */
@RunWith(RobolectricTestRunner.class)
public class ForcedEvContractTest {

    private static final String SYSTEM_SETTINGS_URI = "content://qinggan.settings/system";
    private static final String MODESET_KEY = "IVI_SOC_MODESET";
    private static final String FORCE_STATE_KEY = "FORCE_EV_MODE_SET";
    private static final int MODE_ELECTRIC = 2;
    private static final int MODE_HYBRID = 3;
    private static final int MODE_SAVE = 4;
    private static final int MODE_FORCED_EV = 5;

    private ContentResolver resolver;
    private Uri settingsUri;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        resolver = context.getContentResolver();
        settingsUri = Uri.parse(SYSTEM_SETTINGS_URI);
        // The provider seeds IVI_SOC_MODESET = 1 on first access. Reset all
        // fixture state so each test starts from a clean slate.
        QingganSettingsProvider.clearSettings();
        CanBusManager.resetForTest();
        // Force provider onCreate (registers + attaches the shared store) by
        // issuing a throwaway query against the authority.
        resolver.query(settingsUri, new String[]{"value"}, "name=?",
                new String[]{MODESET_KEY}, null).close();
    }

    // ------------------------------------------------------------------
    // 1. Reflection contract: the exact symbols ForcedEvAgent resolves.
    // ------------------------------------------------------------------

    @Test
    public void dfVehicleState_reflectionContract_resolves() throws Exception {
        // ForcedEvAgent: r.use("com.qinggan.canbus.DFVehicleState")
        Class<?> stateCls = Class.forName("com.qinggan.canbus.DFVehicleState");
        // r.getStaticField(stateCls, "IVI_SOC_MODESET")
        Field iviModeset = stateCls.getField("IVI_SOC_MODESET");
        assertEquals(VehicleState.class, iviModeset.getType());
        VehicleState value = (VehicleState) iviModeset.get(null);
        assertEquals(957, value.getValue());
    }

    @Test
    public void canBusManager_reflectionContract_resolves() throws Exception {
        Class<?> mgrCls = Class.forName("com.qinggan.canbus.CanBusManager");
        // No-arg static getInstance() (resolvable via findStatic on declared methods).
        Method getInstance = null;
        for (Method m : mgrCls.getDeclaredMethods()) {
            if (m.getName().equals("getInstance") && m.getParameterTypes().length == 0
                    && java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                getInstance = m;
                break;
            }
        }
        assertNotNull("CanBusManager must expose a no-arg static getInstance()", getInstance);
        // Instance setVehicleState(VehicleState, int) returning int.
        Method setVehicleState =
                mgrCls.getMethod("setVehicleState", VehicleState.class, int.class);
        assertEquals(int.class, setVehicleState.getReturnType());
        assertFalse("setVehicleState must be an instance method",
                java.lang.reflect.Modifier.isStatic(setVehicleState.getModifiers()));

        Method initialize = mgrCls.getMethod(
                "getInstance", Context.class, com.qinggan.common.OnInitListener.class);
        assertTrue("Context/listener getInstance must be static",
                java.lang.reflect.Modifier.isStatic(initialize.getModifiers()));
    }

    // ------------------------------------------------------------------
    // 2. Provider query shape: name=? / value.
    // ------------------------------------------------------------------

    @Test
    public void providerQuery_electricRow_exposesValueColumn() {
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC);
        try (Cursor c = resolver.query(settingsUri, new String[]{"value"}, "name=?",
                new String[]{MODESET_KEY}, null)) {
            assertNotNull(c);
            assertTrue("provider must return the IVI_SOC_MODESET row", c.moveToFirst());
            int idx = c.getColumnIndex("value");
            assertTrue("cursor must expose a 'value' column", idx >= 0);
            assertEquals(MODE_ELECTRIC, c.getInt(idx));
        }
    }

    @Test
    public void providerQuery_unknownName_returnsEmptyCursor() {
        try (Cursor c = resolver.query(settingsUri, new String[]{"value"}, "name=?",
                new String[]{"NO_SUCH_KEY"}, null)) {
            assertNotNull(c);
            assertFalse("unknown name must return zero rows", c.moveToFirst());
        }
    }

    @Test
    public void providerQuery_supportsInsertUpdateDeleteAndNotifies() {
        ContentValues cv = new ContentValues();
        cv.put("name", MODESET_KEY);
        cv.put("value", MODE_ELECTRIC);
        Uri inserted = resolver.insert(settingsUri, cv);
        assertNotNull(inserted);

        // Read back through the agent's exact query shape.
        assertEquals(MODE_ELECTRIC, readModeViaProvider());

        // Update to Forced EV through the provider and read back.
        ContentValues upd = new ContentValues();
        upd.put("value", MODE_FORCED_EV);
        assertEquals(1, resolver.update(settingsUri, upd, "name=?", new String[]{MODESET_KEY}));
        assertEquals(MODE_FORCED_EV, readModeViaProvider());

        // Delete clears the row.
        assertEquals(1, resolver.delete(settingsUri, "name=?", new String[]{MODESET_KEY}));
        assertEquals(-1, readModeViaProvider());
    }

    // ------------------------------------------------------------------
    // 3. Observable 2 -> 5 result through the agent's exact call sequence.
    // ------------------------------------------------------------------

    @Test
    public void forcedEv_electricMode_agentSequence_commitsForcedEv5() throws Exception {
        CanBusManager.markConnected(); // systemservice past early init
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC); // vehicle in Electric

        // Replay the exact ForcedEvAgent.applyForceEv() call sequence.
        Class<?> mgrCls = Class.forName("com.qinggan.canbus.CanBusManager");
        Class<?> stateCls = Class.forName("com.qinggan.canbus.DFVehicleState");
        Object iviModeset = stateCls.getField("IVI_SOC_MODESET").get(null);
        Object mgr = mgrCls.getMethod("getInstance").invoke(null);
        assertNotNull(mgr);
        Object result = mgrCls.getMethod("setVehicleState", VehicleState.class, int.class)
                .invoke(mgr, iviModeset, MODE_FORCED_EV);

        // The real stack returns 0 on success.
        assertEquals(0, result);
        // Observable: CanBusManager recorded (IVI_SOC_MODESET, 5).
        assertEquals(DFVehicleState.IVI_SOC_MODESET.getValue(), CanBusManager.lastSetStateId());
        assertEquals(MODE_FORCED_EV, CanBusManager.lastSetValue());
        assertEquals(1, CanBusManager.setVehicleStateInvocationCount());
        // Observable end-to-end: the provider now reads back 5 for IVI_SOC_MODESET
        // (the shared store committed the manager write).
        assertEquals(MODE_FORCED_EV, readModeViaProvider());
    }

    @Test
    public void forcedEv_h56aSequence_keepsElectric2AndAcknowledgesForceState1() throws Exception {
        CanBusManager.markConnected();
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC);
        QingganSettingsProvider.putSetting(FORCE_STATE_KEY, 0);

        int ack =
                CanBusManager.getInstance()
                        .setVehicleState(DFVehicleState.FORCE_EV_MODE_SET, 1);

        assertEquals(0, ack);
        assertEquals(DFVehicleState.FORCE_EV_MODE_SET.getValue(), CanBusManager.lastSetStateId());
        assertEquals(1, CanBusManager.lastSetValue());
        assertEquals(MODE_ELECTRIC, readViaProvider(MODESET_KEY));
        assertEquals(1, readViaProvider(FORCE_STATE_KEY));
    }

    // ------------------------------------------------------------------
    // 4. Apply only for Electric 2: Hybrid/Save/other are NOT overridden.
    // ------------------------------------------------------------------

    @Test
    public void forcedEv_hybridMode_notOverridden() {
        CanBusManager.markConnected();
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_HYBRID);

        // The agent's decision gate: shouldApplyForcedEv(mode, enabled).
        boolean shouldApply = shouldApplyForcedEv(MODE_HYBRID, true);
        assertFalse("Hybrid mode must NOT trigger Forced EV", shouldApply);
        // Nothing committed yet.
        assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
        assertEquals(Integer.MIN_VALUE, CanBusManager.lastSetValue());
        // Provider still reads Hybrid.
        assertEquals(MODE_HYBRID, readModeViaProvider());
    }

    @Test
    public void forcedEv_saveMode_notOverridden() {
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_SAVE);
        assertFalse("Save mode must NOT trigger Forced EV",
                shouldApplyForcedEv(MODE_SAVE, true));
        assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
        assertEquals(MODE_SAVE, readModeViaProvider());
    }

    @Test
    public void forcedEv_disabled_neverAppliesEvenForElectric() {
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC);
        assertFalse("disabled feature must NOT trigger Forced EV even in Electric",
                shouldApplyForcedEv(MODE_ELECTRIC, false));
        assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
    }

    @Test
    public void forcedEv_electricEnabled_applies() {
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC);
        assertTrue("Electric mode with feature enabled MUST trigger Forced EV",
                shouldApplyForcedEv(MODE_ELECTRIC, true));
    }

    // ------------------------------------------------------------------
    // 5. Retry / readiness on early application unavailability.
    // ------------------------------------------------------------------

    @Test(expected = IllegalStateException.class)
    public void canBusManager_earlyInit_getInstanceThrows() {
        // Default state (reset in setUp): not connected.
        CanBusManager.getInstance();
    }

    @Test
    public void canBusManager_afterMarkConnected_getInstanceReturnsSingleton() {
        CanBusManager.markConnected();
        CanBusManager a = CanBusManager.getInstance();
        CanBusManager b = CanBusManager.getInstance();
        assertNotNull(a);
        assertSame("getInstance must return the same singleton after connect", a, b);
    }

    @Test
    public void canBusManager_contextOverloadInitializesSingleton() {
        Context context = ApplicationProvider.getApplicationContext();
        AtomicInteger callbacks = new AtomicInteger();

        CanBusManager initialized = CanBusManager.getInstance(
                context,
                connected -> {
                    if (connected) callbacks.incrementAndGet();
                });

        assertNotNull(initialized);
        assertSame(
                "context overload and no-arg lookup must share one singleton",
                initialized,
                CanBusManager.getInstance());
        assertEquals(1, callbacks.get());
    }

    @Test
    public void forcedEv_earlyInit_thenConnected_retriesSuccessfully() throws Exception {
        // Phase 1: systemservice early init — applyForceEv would fail at getInstance.
        boolean phase1Applied;
        try {
            Class.forName("com.qinggan.canbus.CanBusManager")
                    .getMethod("getInstance").invoke(null);
            phase1Applied = true;
        } catch (java.lang.reflect.InvocationTargetException ite) {
            phase1Applied = !(ite.getCause() instanceof IllegalStateException);
        }
        assertFalse("during early init applyForceEv must NOT commit", phase1Applied);
        assertEquals(0, CanBusManager.setVehicleStateInvocationCount());

        // Phase 2: systemservice finishes init — the same observer fire now succeeds.
        CanBusManager.markConnected();
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC);
        Class<?> mgrCls = Class.forName("com.qinggan.canbus.CanBusManager");
        Class<?> stateCls = Class.forName("com.qinggan.canbus.DFVehicleState");
        Object iviModeset = stateCls.getField("IVI_SOC_MODESET").get(null);
        Object mgr = mgrCls.getMethod("getInstance").invoke(null);
        mgrCls.getMethod("setVehicleState", VehicleState.class, int.class)
                .invoke(mgr, iviModeset, MODE_FORCED_EV);
        assertEquals(1, CanBusManager.setVehicleStateInvocationCount());
        assertEquals(MODE_FORCED_EV, readModeViaProvider());
    }

    // ------------------------------------------------------------------
    // 6. Enable/disable ContentObserver lifecycle.
    // ------------------------------------------------------------------

    @Test
    public void contentObserver_registerUnregister_isSupportedAndFiresOnNotify() {
        final AtomicInteger fires = new AtomicInteger(0);
        ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                fires.incrementAndGet();
            }
        };

        // registerContentObserver(Uri, notifyForDescendants, observer) — the
        // enable path ForcedEvAgent.registerObserver() uses.
        resolver.registerContentObserver(settingsUri, false, observer);

        // A provider insert triggers notifyChange internally; in Robolectric's
        // default unpause mode main-looper dispatch is delivered before the
        // call returns. This mirrors how a real vehiclesetting UI write reaches
        // the agent.
        ContentValues cv = new ContentValues();
        cv.put("name", MODESET_KEY);
        cv.put("value", MODE_ELECTRIC);
        resolver.insert(settingsUri, cv);
        org.robolectric.Robolectric.flushForegroundThreadScheduler();
        assertTrue("observer must fire on provider notifyChange after register",
                fires.get() >= 1);

        // unregisterContentObserver(observer) is the disable path
        // ForcedEvAgent.unregisterObserver() uses.
        resolver.unregisterContentObserver(observer);
        int firesBefore = fires.get();
        ContentValues cv2 = new ContentValues();
        cv2.put("value", MODE_FORCED_EV);
        resolver.update(settingsUri, cv2, "name=?", new String[]{MODESET_KEY});
        org.robolectric.Robolectric.flushForegroundThreadScheduler();
        assertEquals("observer must NOT fire after unregister",
                firesBefore, fires.get());
    }

    // ------------------------------------------------------------------
    // Cold-start: a read immediately after enable returns the current value
    // without waiting for a change. (The agent calls onModeMaybeChanged()
    // right after registerObserver(); the provider must answer that read.)
    // ------------------------------------------------------------------

    @Test
    public void coldCheck_immediatelyAfterEnable_returnsCurrentProviderValue() {
        QingganSettingsProvider.putSetting(MODESET_KEY, MODE_ELECTRIC);
        // The agent's start() reads the mode immediately. That read must
        // succeed and return the value just set, before any notifyChange.
        int mode = readModeViaProvider();
        assertEquals(MODE_ELECTRIC, mode);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Read IVI_SOC_MODESET through the exact provider query shape ForcedEvAgent uses. */
    private int readModeViaProvider() {
        return readViaProvider(MODESET_KEY);
    }

    private int readViaProvider(String key) {
        try (Cursor c = resolver.query(settingsUri, new String[]{"value"}, "name=?",
                new String[]{key}, null)) {
            if (c == null || !c.moveToFirst()) {
                return -1;
            }
            int idx = c.getColumnIndex("value");
            if (idx < 0) {
                return -1;
            }
            return c.getInt(idx);
        }
    }

    /**
     * Mirror of {@code ForcedEvAgent.shouldApplyForcedEv(mode, enabled)}: apply
     * only when enabled AND the vehicle is in Electric (mode 2). The real
     * implementation lives in the voboost agents module and is unit-tested
     * there; this local copy lets the fixture assert the host does not require
     * Hybrid/Save to be overridden.
     */
    private static boolean shouldApplyForcedEv(int mode, boolean enabled) {
        return enabled && mode == MODE_ELECTRIC;
    }

    private static void assertSame(String message, Object expected, Object actual) {
        assertEquals(message, true, expected == actual);
    }
}
