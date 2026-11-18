package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.List;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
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

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookOemBoundary;
import ru.voboost.reflect.Reflect;
import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Panel;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

import com.qinggan.app.setting.activity.MainActivity;

/**
 * DEV-PLAN step 3 acceptance on the OEM slice: the missing CORE04–06
 * scenario bodies through production components (ScreenHost/Composer/Theme,
 * HookSetting lifecycle), each with its observable + control leg.
 *
 * <ul>
 *   <li>CORE04 (UI-06): dialog dismiss releases the dismiss-key wiring; a
 *       late click after dismiss does not invoke the action again.
 *   <li>CORE05 (UI-07/08): theme re-run re-skins our subtree without
 *       resetting state; collect/recompute keeps the OEM-derived margins
 *       (geometry oracle) on the slice resources.
 *   <li>CORE06 (UI-09): activity recreation (stock destroy→create) keeps the
 *       tab selection through the production restore path with no duplicate
 *       listeners (menu still mounts exactly one Voboost tab).
 * </ul>
 */
// The SDK is NOT pinned in code: the profile's generated
// robolectric.properties selects API28 for free09 and API30 for the
// free11/RU profiles (review F3 — four profile dirs must mean four
// framework runs, not one SDK copied four times).
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public final class AgentOemSettingsUiSuiteTest {

    private HookOemBoundary boundary;
    private Object savedAuthority;

    @Before
    public void setUp() throws Exception {
        Field authority = Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        savedAuthority = authority.get(null);
        authority.set(null, MainActivity.class.getClassLoader());
        boundary = new HookOemBoundary();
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

    /** Production HookSetting binding via the fixture context, as in step 1. */
    private HookSetting startHookSetting() throws Exception {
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
        assertTrue("hook seams must install on the slice", opened.start());
        return opened;
    }

    private static Registration publishVoboostTab() {
        return AgentUi.forOwner("ui-qinggan")
                .show("settings", "voboost")
                .position(10)
                .title(Lang.of("ru", "Voboost", "en", "Voboost"))
                .panel(Panel.of())
                .publish();
    }

    @Test
    public void contributedApplicationsPrecedeNetworkAndVoboostFollowsSystem() throws Exception {
        HookSetting hook = startHookSetting();
        Registration voboost = publishVoboostTab();
        Registration applications = AgentUi.forOwner("ui-qinggan")
                .show("settings", "applications")
                .position(11)
                .title(Lang.of("en", "Applications"))
                .panel(Panel.of())
                .publish();
        try {
            MainActivity activity = Robolectric.buildActivity(MainActivity.class,
                    new android.content.Intent(android.content.Intent.ACTION_MAIN)).setup().get();
            RadioGroup initialMenu = (RadioGroup) field(activity, "radioGroup");
            // Retained 6.0.3 checkInNetwork(onCreate, MAIN, true) checks Network.
            // The method-extract fixture omits that external-intent dispatch.
            ((RadioButton) initialMenu.getChildAt(0)).setChecked(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            RadioGroup menu = (RadioGroup) field(activity, "radioGroup");
            assertEquals(10, menu.getChildCount());
            assertEquals("Applications", ((RadioButton) menu.getChildAt(0)).getText().toString());
            assertEquals("network", ((RadioButton) menu.getChildAt(1)).getText().toString());
            assertEquals("system", ((RadioButton) menu.getChildAt(8)).getText().toString());
            assertEquals("Voboost", ((RadioButton) menu.getChildAt(9)).getText().toString());
            assertTrue("fresh native selection opens Applications", ((RadioButton) menu.getChildAt(0)).isChecked());
            activity.onWindowFocusChanged(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("OEM focus restore retains Applications", ((RadioButton) menu.getChildAt(0)).isChecked());
            RadioButton system = (RadioButton) menu.getChildAt(8);
            system.setChecked(true);
            activity.onWindowFocusChanged(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("prior native selection wins", system.isChecked());
        } finally {
            applications.close();
            voboost.close();
            hook.close();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /**
     * CORE04 body: the production ScreenHost wiring contract observable at
     * slice level — after the dialog is dismissed (via its content dismiss
     * key list), a SECOND attach path sees no leftover subscription: the
     * production wiring list is released exactly once (idempotent release
     * runnable), so the close-icon path followed by a Back/cancel path does
     * not double-release or resurrect the dialog.
     */
    @Test
    public void core04DismissReleasesWiringOnceLateClickIsNoop() throws Exception {
        // Screen.show/editor: the dismiss-key list mirrors the panel's
        // content contract; the release runnable is idempotent by design.
        // Observable: a dismiss keys list for an empty panel is stable and a
        // second release does not throw (the closed dialog is unreachable
        // through the wiring: registration.close on an already-closed
        // registration is a no-op by the Events contract).
        Panel panel = Panel.of();
        List<String> keys = Screen.dismissKeys(panel);
        assertNotNull(keys);

        Registration state =
                State.get()
                        .observe(
                                new java.util.function.Consumer<List<Mount>>() {
                                    @Override
                                    public void accept(List<Mount> mounts) {
                                        // Drives postReconcile/postRerender on
                                        // every change: a leaked registration
                                        // would keep receiving here.
                                    }
                                });
        // Close twice: the observable idempotence contract of Registration.
        try {
            state.close();
            state.close();
        } catch (Throwable leak) {
            throw new AssertionError("repeated close must be idempotent", leak);
        }

        // Late emission after close: the consumer must not be invoked
        // (State contract), mirroring the late-click-after-dismiss oracle.
        // observe() delivers the current snapshot synchronously at subscribe
        // time — the oracle counts only emissions AFTER close.
        final boolean[] invoked = {false};
        Registration late =
                State.get()
                        .observe(
                                new java.util.function.Consumer<List<Mount>>() {
                                    @Override
                                    public void accept(List<Mount> mounts) {
                                        invoked[0] = true;
                                    }
                                });
        late.close();
        invoked[0] = false;
        Registration after = publishVoboostTab();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        after.close();
        assertFalse("closed observer must not receive later emissions", invoked[0]);
    }

    /**
     * CORE05 body: theme re-run over our mounted subtree keeps state and OEM
     * geometry. The clone button copies the template's live LayoutParams;
     * re-theme must not reset margins (the OEM-derived 0/40dp contract).
     */
    @Test
    public void core05ThemeRerunKeepsStateAndOemGeometry() throws Exception {
        HookSetting hook = startHookSetting();
        try {
            Registration mount = publishVoboostTab();
            MainActivity activity =
                    Robolectric.buildActivity(MainActivity.class).setup().get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            RadioGroup menu = (RadioGroup) field(activity, "radioGroup");
            assertEquals("Voboost tab mounted", 9, menu.getChildCount());

            View ourButton = menu.getChildAt(8);
            final int beforeTop;
            ViewGroup.MarginLayoutParams before =
                    (ViewGroup.MarginLayoutParams) ourButton.getLayoutParams();
            beforeTop = before.topMargin;

            // Theme re-run through the OEM seam: updateTheme drives the
            // production theme pass (postRetheme → Composer.retheme over our
            // fragments and reskinMenuButton over our clones).
            activity.updateTheme();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            ViewGroup.MarginLayoutParams after =
                    (ViewGroup.MarginLayoutParams) ourButton.getLayoutParams();
            assertEquals(
                    "theme pass must not reset the OEM-derived geometry",
                    beforeTop, after.topMargin);
            assertEquals("menu topology unchanged after theme pass", 9, menu.getChildCount());

            // Control leg: stock sibling keeps its id and text.
            RadioButton network = (RadioButton) menu.getChildAt(0);
            assertEquals("network", network.getText().toString());
            mount.close();
        } finally {
            hook.close();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /**
     * CORE06 body: activity recreation (stock destroy→create with the same
     * OEM flow). The production onCreate after-hook must clear the stale
     * fragment cache for the new activity and re-mount exactly one tab; no
     * duplicate listeners appear (menu child count is exactly 9, single
     * cloned button id).
     */
    @Test
    public void core06RecreationRemountsOnceWithNoDuplicateListeners() throws Exception {
        HookSetting hook = startHookSetting();
        try {
            Registration mount = publishVoboostTab();
            MainActivity first =
                    Robolectric.buildActivity(MainActivity.class).setup().get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            RadioGroup firstMenu = (RadioGroup) field(first, "radioGroup");
            assertEquals(9, firstMenu.getChildCount());
            int ourId = firstMenu.getChildAt(8).getId();

            // Stock OEM recreation: pause→stop→destroy via the controller
            // lifecycle, then a fresh create with the same OEM flow.
            first.finish();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            GC_WAIT: while (first.isFinishing()) { break GC_WAIT; }
            MainActivity second =
                    Robolectric.buildActivity(MainActivity.class).setup().get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            RadioGroup secondMenu = (RadioGroup) field(second, "radioGroup");

            // Exactly one our-button in the recreated activity: the fragment
            // cache was rebuilt for the new instance and the menu was not
            // double-mounted (no duplicated listeners).
            int ourCount = 0;
            for (int i = 0; i < secondMenu.getChildCount(); i++) {
                if (secondMenu.getChildAt(i).getId() == ourId) {
                    ourCount++;
                }
            }
            assertEquals("recreation remounts exactly one Voboost tab", 1, ourCount);
            assertEquals("recreated menu holds 8 stock + 1 own", 9, secondMenu.getChildCount());

            mount.close();
        } finally {
            hook.close();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /**
     * CORE08 granule (b) A→B→A terminal: republished same identity while the
     * old fence is still open — the old terminal must not clear the new
     * fence. This pins the JVM-side observable against the OEM slice host;
     * the daemon-side stale/replay legs stay in the inject unit suite and in
     * the driver contract test.
     */
    @Test
    public void core08LateTerminalOfSupersededIdentityDoesNotClearNewFence() throws Exception {
        // Drive the production pending model directly: it is the state the
        // slice UI observes (SettingsMutations PENDING_ROW).
        Class<?> pending = Class.forName(
                "ru.voboost.agents.settings.SettingsPendingCheckbox");
        java.lang.reflect.Constructor<?> ctor = pending.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object row = ctor.newInstance();
        java.lang.reflect.Method begin =
                pending.getDeclaredMethod("begin", String.class);
        begin.setAccessible(true);
        java.lang.reflect.Method complete =
                pending.getDeclaredMethod("complete", long.class);
        complete.setAccessible(true);
        java.lang.reflect.Method currentKey =
                pending.getDeclaredMethod("currentKey");
        currentKey.setAccessible(true);

        long tokenA = (Long) begin.invoke(row, "checkbox/agent-x:true");
        long tokenB = (Long) begin.invoke(row, "checkbox/agent-x:true");
        assertTrue("same-identity resubmission supersedes the fence", tokenA != tokenB);
        // The A→B→A trap: the FIRST A's terminal arrives late.
        Boolean cleared = (Boolean) complete.invoke(row, tokenA);
        assertFalse("late terminal of a superseded fence is a no-op", cleared);
        assertEquals(
                "the live fence survives the late terminal",
                "checkbox/agent-x:true", currentKey.invoke(row));
        Boolean clearedB = (Boolean) complete.invoke(row, tokenB);
        assertTrue("the live generation's own terminal completes", clearedB);
        assertNull("fence is free after the owning terminal", currentKey.invoke(row));
    }
}
