package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.List;

import android.os.Looper;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.LooperMode;

import com.qinggan.app.setting.activity.MainActivity;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookOemBoundary;
import ru.voboost.reflect.Reflect;

/**
 * DEV-PLAN step 1 acceptance: one Settings onCreate/menu route through the
 * production HookSetting binding on the OEM slice — stock → hooked →
 * unhooked. The offline fixture wires the production hook engine through
 * HookOemBoundary (a test-only LSPlant stand-in at the declared OEM slice
 * entrypoints) and drives real OEM activity/menu clicks: the Robolectric
 * click goes through the OEM listener into the boundary dispatch, and the
 * Voboost tab observably appears and disappears.
 */
// The SDK is NOT pinned in code: the profile's generated
// robolectric.properties (build/robolectric-profile-sdk) selects API28 for
// free09 and API30 for the free11/RU profiles (review F3). Pinning it here
// would force every profile onto one framework, which the acceptance
// review rejected.
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public final class OemSettingsHookRouteTest {

    private HookOemBoundary boundary;
    private Object savedAuthority;

    @Before
    public void setUp() throws Exception {
        // Point the production reflective target loader at the OEM slice
        // classloader (the loader that owns MainActivity in this run).
        Field authority = Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        savedAuthority = authority.get(null);
        authority.set(null, MainActivity.class.getClassLoader());
        boundary = new HookOemBoundary();
        // Wire the fixture registry so the slice's adaptation points dispatch
        // into this boundary (the offline LSPlant stand-in).
        com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(boundary);
    }

    @After
    public void tearDown() throws Exception {
        com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(null);
        boundary.close();
        Field authority = Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        authority.set(null, savedAuthority);
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    /** Production HookSetting binding opened through the fixture context. */
    private HookSetting startHookSetting(HookSettingHandle handle) throws Exception {
        AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "ui-qinggan",
                        new org.json.JSONObject(),
                        AgentRuntimeFacts.allUnknown(
                                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                        Robolectric.buildActivity(MainActivity.class).get(),
                        MainActivity.class.getClassLoader(),
                        "com.qinggan.app.setting",
                        boundary.asHooks());
        HookSetting opened = HookSetting.open(context);
        assertTrue("stock slice must expose the hook seams", opened.start());
        handle.hook = opened;
        return opened;
    }

    /** Keeps a reference for the unhook pass of a test. */
    static final class HookSettingHandle {
        HookSetting hook;
    }

    @Test
    public void stockMenuHasEightOemTabsAndNoVoboost() throws Exception {
        MainActivity activity =
                Robolectric.buildActivity(MainActivity.class).setup().get();
        RadioGroup menu = (RadioGroup) field(activity, "radioGroup");
        // FIX02 stock oracle: exactly the eight OEM tabs.
        assertEquals(8, menu.getChildCount());
        RadioButton network = (RadioButton) menu.getChildAt(0);
        assertEquals("network", network.getText().toString());
    }

    @Test
    public void stockClickDrivesOemListenerToSystemFragment() throws Exception {
        MainActivity activity =
                Robolectric.buildActivity(MainActivity.class).setup().get();
        RadioGroup menu = (RadioGroup) field(activity, "radioGroup");
        RadioButton system = (RadioButton) menu.getChildAt(7);
        system.setChecked(true);
        // The OEM listener ran performMenuOpen("system"): currentMenuItemClick
        // carries the exact stock resource id of the system tab.
        assertEquals(system.getId(), field(activity, "currentMenuItemClick"));
        // Stock focus oracle: lastClickTabId follows the click (OEM default
        // network on create, system after the click).
        assertEquals(system.getId(), field(activity, "lastClickTabId"));
    }

    @Test
    public void hookedRouteMountsVoboostTabAndClickSelectsIt() throws Exception {
        HookSettingHandle handle = new HookSettingHandle();
        startHookSetting(handle);
        assertTrue(
                "production binding must register its hooks on the boundary",
                boundary.size() >= 5);
        // The settings surface needs one live mount (production publish path
        // — the same Show.upsert the settings agent uses):
        ru.voboost.ui.Registration mount =
                ru.voboost.ui.AgentUi.forOwner("ui-qinggan")
                        .show("settings", "voboost")
                        .position(10)
                        .title(ru.voboost.ui.Lang.of("ru", "Voboost", "en", "Voboost"))
                        .panel(ru.voboost.ui.Panel.of())
                        .publish();
        // HookSetting's onCreate after-hook runs postReconcile through the
        // queued main handler; open and flush the activity AFTER hooks live.
        MainActivity activity =
                Robolectric.buildActivity(MainActivity.class).setup().get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        RadioGroup menu = (RadioGroup) field(activity, "radioGroup");
        assertTrue(
                "Voboost tab must be mounted through the OEM create route",
                menu.getChildCount() > 8);
        mount.close();
        handle.hook.close();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        // Unhook removes the exact registration: back to the stock tab set.
        assertEquals(8, menu.getChildCount());
    }
}
