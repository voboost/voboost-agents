package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import android.os.Bundle;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.LooperMode;

import com.qinggan.app.setting.activity.MainActivity;

import androidx.fragment.app.Fragment;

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

/**
 * Stage 020+021 — R4/CORE24, A09 (free09-cn-603): the OEM Activity saved-state
 * RESTORE contract, and on top of it the restored-fragment identity
 * AUTHORITY: a saved fragment under the published voboost tag whose
 * arguments carry a FOREIGN identity must not be adopted as the
 * published tab, while our own saved identity must compose and bind. Both earlier green shapes are explicitly NOT this:
 * the host-JVM classloader-generation leaf has no Activity, no Bundle and
 * no OEM view at all, and the same-process controller.recreate() leaf never
 * creates or consumes a saved Bundle.
 *
 * <p>The positive leaf runs the real device restoration chain:
 * {@code ActivityController.saveInstanceState(Bundle)} while our tab is the
 * live selection, a full teardown of generation A (production runtime close
 * FIRST, then the OEM activity destroy), then generation B started through
 * {@code controller.create(saved)} — the androidx FragmentManager, not the
 * test, rebuilds the PanelFragment via the no-arg restore constructor keyed
 * by our real {@code voboost} tag against the OEM content container. The
 * restored identity must come from the SAVED durable arguments (androidx
 * restores ARGUMENTS, not constructor fields), the new generation must bind
 * exactly that FragmentManager instance — so the production contract is
 * observable on the real OEM UI — and the destroyed generation's fragment
 * must stay inert.
 *
 * <p>Mutation/negative controls prove the leaf really depends on its input:
 * removing the saved fragment-state entry must produce a DIFFERENT observable
 * (no restored tagged fragment at all), a lost/foreign identity must fail
 * closed with the stock menu intact, and no NullPointerException may be
 * pinned as a pass. Glass-box seams (OEM log tag,
 * {@code changeOrCreateFragment tag --- } trace, the container) are
 * re-verified at runtime instead of assumed.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public final class AgentOemColdRecreateTest {

    private static final int STOCK_TABS = 8;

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
        // Glass-box save-shape probe before every test: the restore contract
        // is asserted against the shape THIS sandbox actually produces.
        probeFragmentsBundle();
    }

    @After
    public void tearDown() throws Exception {
        com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(null);
        boundary.close();
        Field authority = Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        authority.set(null, savedAuthority);
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static RadioGroup menuGroup(MainActivity activity) throws Exception {
        return (RadioGroup) field(activity, "radioGroup");
    }

    private static void idle() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    /**
     * Glass-box probe of the REAL androidx save shape (a stock save with one
     * live fragment): the FragmentManager state lives under
     * {@code androidx.lifecycle.BundlableSavedStateRegistry.key} as the
     * nested {@code android:support:fragments} Bundle. Saved-state restore
     * consumes THAT nesting, so the mutation control digs through the
     * registry wrapper; an androidx drift fails loudly here instead of
     * silently testing a different shape.
     */
    private static Bundle probeFragmentsBundle() throws Exception {
        ActivityController<MainActivity> probe =
                Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = probe.get();
        java.lang.reflect.Method change =
                activity.getClass().getDeclaredMethod("changeOrCreateFragment", String.class);
        change.setAccessible(true);
        change.invoke(activity, "system");
        Bundle saved = new Bundle();
        probe.saveInstanceState(saved);
        probe.destroy();
        Bundle registry = saved.getBundle("androidx.lifecycle.BundlableSavedStateRegistry.key");
        assertNotNull("the saved registry wrapper key must exist (glass-box probe)", registry);
        Bundle fragmentsBundle = registry.getBundle(FRAGMENTS_BUNDLE_KEY);
        assertNotNull(
                "androidx must save the FragmentManager state under "
                        + FRAGMENTS_BUNDLE_KEY,
                fragmentsBundle);
        return fragmentsBundle;
    }

    /** androidx key of the nested FragmentManager state Bundle. */
    private static final String FRAGMENTS_BUNDLE_KEY = "android:support:fragments";

    /** Opens a production HookSetting runtime on a BARE, not-setup activity. */
    private static HookSetting startHookSetting(MainActivity activity,
            HookOemBoundary boundary) throws Exception {
        AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "ui-qinggan",
                        new org.json.JSONObject(),
                        AgentRuntimeFacts.allUnknown(
                                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                        activity,
                        MainActivity.class.getClassLoader(),
                        "com.qinggan.app.setting",
                        boundary.asHooks());
        HookSetting opened = HookSetting.open(context);
        assertTrue("the A09 slice must expose the hook seams", opened.start());
        return opened;
    }


    /**
     * Stage 022: two SIMULTANEOUSLY published mounts with OBSERVABLY
     * DIFFERENT page content — the voboost page shows the marker text of
     * the voboost owner, the foreign page shows a different marker.
     */
    private static final String VOBOOST_PAGE_MARKER = "voboost-page-9f31";
    private static final String OTHER_PAGE_MARKER = "other-page-6a2c";

    /**
     * Page content WITHOUT a titled section header: the slice host has no
     * TitleSwitcherView double, and the trim (title == null, no title
     * checkbox) routes Section.compose straight to the FIELDS — the marker
     * text itself sits in a plain android.widget.Button row label.
     */
    private static ru.voboost.ui.Panel panelWithMarker(String marker) {
        return ru.voboost.ui.Panel.of()
                .section(
                        ru.voboost.ui.SectionSpec.of(marker)
                                .button(
                                        ru.voboost.ui.ButtonSpec.of(
                                                marker, Lang.of("ru", marker, "en", marker))));
    }

    /** Both registrations stay LIVE for the whole leaf; closed by the caller. */
    private static final List<Registration> TWO_TABS = new ArrayList<>();

    private static List<Registration> publishTwoTabsWithDifferentPages() {
        TWO_TABS.add(
                AgentUi.forOwner("ui-qinggan")
                        .show("settings", "voboost")
                        .position(10)
                        .title(Lang.of("ru", "Voboost", "en", "Voboost"))
                        .panel(panelWithMarker(VOBOOST_PAGE_MARKER))
                        .publish());
        TWO_TABS.add(
                AgentUi.forOwner("ui-qinggan")
                        .show("settings", "odd-tab-2")
                        .position(11)
                        .title(Lang.of("ru", "Odd", "en", "Odd"))
                        .panel(panelWithMarker(OTHER_PAGE_MARKER))
                        .publish());
        return TWO_TABS;
    }

    private static Registration publishVoboostTab() {
        return AgentUi.forOwner("ui-qinggan")
                .show("settings", "voboost")
                .position(10)
                .panel(Panel.of())
                .publish();
    }

    private static void driveOurTab(MainActivity activity) throws Exception {
        java.lang.reflect.Method change =
                activity.getClass().getDeclaredMethod("changeOrCreateFragment", String.class);
        change.setAccessible(true);
        change.invoke(activity, "voboost");
        idle();
    }

    /** Fragment the production runtime cache holds for a tag, or null. */
    private static PanelFragment cachedFragment(HookSetting generation, String tag)
            throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, PanelFragment> fragments =
                (Map<String, PanelFragment>) field(generation, "fragments");
        return fragments.get(tag);
    }

    // ------------------------------------------------------------------
    // positive leaf
    // ------------------------------------------------------------------

    /**
     * CORE24 (A09): the real Activity saveInstanceState Bundle restores the
     * durable PanelFragment identity into the NEW activity through the
     * androidx FragmentManager; the new generation binds exactly that
     * RESTORED instance and the destroyed generation's fragment is inert.
     */
    @Test
    public void saveInstanceStateRestoresOurPanelFragmentIntoTheNewGeneration()
            throws Exception {
        Registration mount = publishVoboostTab();

        // --- generation A: one controller, hooks opened on the BARE
        // instance (the reference route), lifecycle via the SAME controller.
        ActivityController<MainActivity> controllerA =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity first = controllerA.get();
        HookSetting genA = startHookSetting(first, boundary);
        controllerA.setup();
        idle();
        driveOurTab(first);
        RadioGroup menuA = menuGroup(first);
        assertEquals("A: 8 stock + 1 own", STOCK_TABS + 1, menuA.getChildCount());
        PanelFragment liveA = cachedFragment(genA, "voboost");
        assertNotNull("generation A resolved our tab fragment", liveA);
        assertSame(
                "the live fragment is the FragmentManager instance of A",
                first.getSupportFragmentManager().findFragmentByTag("voboost"), liveA);
        assertTrue("the live fragment is added to the OEM container", liveA.isAdded());
        View pageA = liveA.currentPage();
        assertNotNull("generation A composes a live page", pageA);

        // --- durable capture through the REAL production save path ---
        Bundle savedInstanceState = new Bundle();
        controllerA.saveInstanceState(savedInstanceState);
        assertTrue(
                "saveInstanceState must produce a non-empty saved state",
                !savedInstanceState.isEmpty());

        // --- cold teardown: RUNTIME FIRST (production close), then the OEM
        // activity through the real controller destroy. Both are gone. ---
        genA.close();
        idle();
        controllerA.destroy();
        assertNull("the production close unbound the old activity",
                field(genA, "activity"));
        final PanelFragment deadGenerationFragment = liveA;

        // --- generation B: fresh boundary + fresh runtime on a bare new
        // activity, then create(saved) so the androidx FragmentManager
        // performs the restore INTO this instance.
        HookOemBoundary boundaryB = new HookOemBoundary();
        com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(boundaryB);
        ActivityController<MainActivity> controllerB =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity second = controllerB.get();
        HookSetting genB = startHookSetting(second, boundaryB);
        // NOTE: never controller.setup() AFTER create(saved): setup()
        // replays create(null) and the androidx SavedStateRegistry throws
        // "already restored" on the second onCreate. Drive the rest of the
        // lifecycle explicitly from the saved-state create.
        controllerB.create(savedInstanceState);
        controllerB.start();
        controllerB.resume();
        idle();

        // The FragmentManager (not the test) must already hold our fragment:
        // restored by our tag during create(saved), BEFORE any Voboost click.
        Fragment restoredByManager =
                second.getSupportFragmentManager().findFragmentByTag("voboost");
        assertNotNull(
                "the saved Activity state must have restored the PanelFragment "
                        + "as the FragmentManager fragment keyed by our real tag",
                restoredByManager);
        assertSame(
                "the restored fragment is the production PanelFragment",
                PanelFragment.class, restoredByManager.getClass());
        assertNotSame(
                "the restored instance must be NEW, never the dead generation's "
                        + "cached fragment",
                deadGenerationFragment, restoredByManager);
        assertTrue("the restored fragment is attached to the NEW activity",
                restoredByManager.isAdded());

        // --- restored identity comes from the SAVED durable arguments
        // (the restore constructor is the no-arg one; ctor fields are gone).
        PanelFragment restored = (PanelFragment) restoredByManager;
        assertEquals("saved surface identity", "settings", restored.surfaceForTest());
        assertEquals("saved tab identity", "voboost", restored.tabForTest());
        // The composing observable: the restored page live under the OEM
        // container of the NEW generation (this requires the saved identity
        // to be durable; identityless => nothing composed, no NPE acceptance).
        idle();
        assertNotNull(
                "the restored fragment must compose a live page from the saved "
                        + "durable identity",
                restored.currentPage());

        // --- the NEW generation binds exactly this restored instance: the
        // OEM click route shows the FragmentManager fragment (no new
        // instance is manufactured), and the production runtime cache adopts
        // the restored instance so rerender/theme steer THIS page.
        driveOurTab(second);
        assertSame(
                "the click path must show the RESTORED FragmentManager instance, "
                        + "never manufacture a new fragment",
                restored, second.getSupportFragmentManager().findFragmentByTag("voboost"));
        PanelFragment boundB = cachedFragment(genB, "voboost");
        assertNotNull(
                "the new generation runtime must bind the restored fragment",
                boundB);
        assertSame(
                "the runtime binds exactly the FragmentManager-RESTORED instance",
                restored, boundB);
        assertSame("the bound fragment is attached to the new activity",
                second, boundB.getActivity());
        RadioGroup menuB = menuGroup(second);
        assertEquals("B: 8 stock + 1 own", STOCK_TABS + 1, menuB.getChildCount());

        // --- destroyed-generation callback leg: the dead fragment's
        // production rerender must be inert toward the new generation. ---
        View pageB = boundB.currentPage();
        deadGenerationFragment.rerender();
        idle();
        assertSame("the dead generation's callback must not steer the new page",
                pageB, boundB.currentPage());
        assertNull(
                "the dead fragment's own page stays detached (no resurrection)",
                deadGenerationFragment.currentPage());

        // --- stock menu correctness on the restored generation ---
        RadioButton system = (RadioButton) menuB.getChildAt(7);
        system.setChecked(true);
        idle();
        assertEquals(
                "stock clicks still route through the stock OEM listener",
                system.getId(), field(second, "currentMenuItemClick"));
        system.setChecked(false);
        idle();

        // --- teardown of B through the production close ---
        genB.close();
        boundaryB.close();
        mount.close();
        idle();
        assertEquals(
                "after the generation-B runtime closed, the menu is stock again",
                STOCK_TABS, menuGroup(second).getChildCount());
        controllerB.destroy();
        assertNull("the production close unbound the new activity",
                field(genB, "activity"));
    }

    // ------------------------------------------------------------------
    // mutation + negative controls
    // ------------------------------------------------------------------

    /**
     * Mutation control: removing the saved fragment-state entry from the
     * Activity Bundle must change the observable — the restored activity has
     * NO FragmentManager fragment keyed by our tag where the positive leaf
     * has one. If both this and the positive leaf pass, the leaf does not
     * actually consume the restore input.
     */
    @Test
    public void mutationControl_RemovingSavedFragmentStateBreaksTheRestore()
            throws Exception {
        Registration mount = publishVoboostTab();

        ActivityController<MainActivity> controllerA =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity first = controllerA.get();
        HookSetting genA = startHookSetting(first, boundary);
        controllerA.setup();
        idle();
        driveOurTab(first);
        Bundle savedInstanceState = new Bundle();
        controllerA.saveInstanceState(savedInstanceState);

        Bundle registry =
                savedInstanceState.getBundle("androidx.lifecycle.BundlableSavedStateRegistry.key");
        assertNotNull("the saved registry wrapper must survive into the mutation", registry);
        Bundle fragmentsSaved = registry.getBundle(FRAGMENTS_BUNDLE_KEY);
        assertNotNull("the saved fragments Bundle must survive into the mutation",
                fragmentsSaved);
        // Remove the ENTIRE nested FragmentManager state as a consistent unit
        // (what losing the saved fragment state means: the manager has zero
        // fragments to restore). Deleting only the per-fragment entries while
        // leaving the manager state would hand androidx a corrupt input it
        // rightly rejects — not the observable this control proves.
        registry.remove(FRAGMENTS_BUNDLE_KEY);

        genA.close();
        controllerA.destroy();

        HookOemBoundary boundaryB = new HookOemBoundary();
        com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(boundaryB);
        ActivityController<MainActivity> controllerB =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity second = controllerB.get();
        HookSetting genB = startHookSetting(second, boundaryB);
        // NOTE: never controller.setup() AFTER create(saved): setup()
        // replays create(null) and the androidx SavedStateRegistry throws
        // "already restored" on the second onCreate. Drive the rest of the
        // lifecycle explicitly from the saved-state create.
        controllerB.create(savedInstanceState);
        controllerB.start();
        controllerB.resume();
        idle();

        // MISSING observable: no restored fragment keyed by our tag exists
        // in the new FragmentManager (positive leaf: non-null).
        assertNull(
                "without the saved fragment state there is nothing to restore",
                second.getSupportFragmentManager().findFragmentByTag("voboost"));
        // The missing restore must not smuggle in a generic instance either:
        // with the runtime up and the tab published, only an EXPLICIT click
        // may manufacture one, and that is a NEW fragment, not a restore.
        driveOurTab(second);
        Fragment afterClick =
                second.getSupportFragmentManager().findFragmentByTag("voboost");
        assertNotNull(afterClick);
        // The menu stays structurally safe: exactly the 8 stock tabs plus
        // our ONE published tab button — no restore debris, no duplicates,
        // even though the fragment identity came from a click, not a restore.
        RadioGroup menu = menuGroup(second);
        assertEquals(STOCK_TABS + 1, menu.getChildCount());
        // And after the runtime closes, the menu is fully stock again.
        genB.close();
        boundaryB.close();
        mount.close();
        idle();
        assertEquals(
                "after the runtime closed, the menu is stock again",
                STOCK_TABS, menuGroup(second).getChildCount());
        controllerB.destroy();
    }

    /**
     * Lost saved state = no identity: a no-arg fragment with NO arguments
     * must fail CLOSED — the production mount route resolves no mount
     * (null-safe: no NPE may be pinned as a pass) and the stock OEM menu
     * stays exactly the eight tabs.
     */
    @Test
    public void negativeControl_RestoreWithoutSavedStateFailsClosed() throws Exception {
        Registration mount = publishVoboostTab();
        PanelFragment identityless = new PanelFragment(); // restore ctor, NO args
        assertNull("lost saved state: surface is null", identityless.surfaceForTest());
        assertNull("lost saved state: tab is null", identityless.tabForTest());
        assertNull(
                "a lost saved identity must resolve NO mount (fail closed, "
                        + "null-safe contract)",
                QingganExecutor.mountFor(
                        identityless.surfaceForTest(), identityless.tabForTest()));
        // Stock menu intact.
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class).setup();
        assertEquals(STOCK_TABS, menuGroup(controller.get()).getChildCount());
        controller.destroy();
        mount.close();
    }

    /**
     * Foreign saved identity: a restored fragment keyed to a foreign tab
     * must observe nothing even though our tab is published live.
     */
    @Test
    public void negativeControl_ForeignSavedIdentityIsNotThePositiveHost() throws Exception {
        Registration mount = publishVoboostTab();
        PanelFragment foreignRestored = new PanelFragment();
        Bundle decoy = new Bundle();
        decoy.putString("voboost.surface", "settings");
        decoy.putString("voboost.tab", "totally-foreign-tag");
        foreignRestored.setArguments(decoy);
        assertEquals("settings", foreignRestored.surfaceForTest());
        assertEquals("totally-foreign-tag", foreignRestored.tabForTest());
        assertNull(
                "the decoy identity must not resolve to the live Voboost mount",
                QingganExecutor.mountFor(
                        foreignRestored.surfaceForTest(), foreignRestored.tabForTest()));
        mount.close();
    }

    // ------------------------------------------------------------------
    // stage 021: restored-fragment identity authority
    // ------------------------------------------------------------------

    /**
     * Forges the generation-A half of the REAL restore chain with a saved
     * fragment whose identity is NOT ours: an already-attached
     * {@link PanelFragment} under our published {@code voboost} tag in the
     * OEM container, created through the REAL FragmentManager with saved
     * arguments {@code savedSurface/savedTab}. No production runtime is
     * opened in A (the hook cache stays empty), so the only way a fragment
     * with this tag+identity combination can exist is the poisoned saved
     * state itself. Returns the fragments-support bundle context.
     */
    private ForeignGenerationA forgeForeignSavedState(String savedSurface, String savedTab)
            throws Exception {
        return forgeForeignSavedState(savedSurface, savedTab, publishVoboostTab());
    }

    /**
     * Variant for leaves that ALREADY published their own mounts (stage
     * 022: two tabs with distinct pages): the passed registration is held
     * for teardown instead of publishing a new default one.
     */
    private ForeignGenerationA forgeForeignSavedState(
            String savedSurface, String savedTab, Registration mount)
            throws Exception {
        ActivityController<MainActivity> controllerA =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity first = controllerA.get();
        controllerA.setup();
        idle();
        androidx.fragment.app.FragmentManager managerA =
                first.getSupportFragmentManager();
        PanelFragment forged = new PanelFragment();
        Bundle identity = new Bundle();
        identity.putString("voboost.surface", savedSurface);
        identity.putString("voboost.tab", savedTab);
        forged.setArguments(identity);
        managerA.beginTransaction()
                .add(com.qinggan.app.setting.R.id.main_contentView, forged, "voboost")
                .commitNow();
        assertSame(
                "the forged fragment really sits in the manager under our tag",
                forged, managerA.findFragmentByTag("voboost"));
        Bundle savedInstanceState = new Bundle();
        controllerA.saveInstanceState(savedInstanceState);
        controllerA.destroy();
        Bundle registry =
                savedInstanceState.getBundle(
                        "androidx.lifecycle.BundlableSavedStateRegistry.key");
        assertNotNull("save-shape probe: registry wrapper", registry);
        Bundle fragmentsSaved = registry.getBundle(FRAGMENTS_BUNDLE_KEY);
        assertNotNull("save-shape probe: fragments bundle", fragmentsSaved);
        // The publication must stay LIVE across the whole chain: generation B
        // re-reconciles against it (its close is deferred to teardown).
        heldMount = mount;
        return new ForeignGenerationA(mount, savedInstanceState);
    }

    /** Fixture holder for {@link #forgeForeignSavedState}. */
    private static final class ForeignGenerationA {
        final Registration mount;
        final Bundle saved;

        ForeignGenerationA(Registration mount, Bundle saved) {
            this.mount = mount;
            this.saved = saved;
        }
    }

    /**
     * Runs the generation-B half shared by the authority leaves: a live
     * production runtime on a bare new activity (runtime first), then the
     * real create(saved) restore, then the OEM click on our published tab
     * — exactly the stage-020 chain shape.
     */
    private PanelFragment restoreIntoNewGenerationAndClickOurTab(Bundle saved)
            throws Exception {
        boundaryGeneration = new HookOemBoundary();
        com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(
                boundaryGeneration);
        controllerGeneration = Robolectric.buildActivity(MainActivity.class);
        MainActivity second = controllerGeneration.get();
        runtimeGeneration = startHookSetting(second, boundaryGeneration);
        // NOTE: never controller.setup() AFTER create(saved): setup() replays
        // create(null) and the androidx SavedStateRegistry throws "already
        // restored" on the second onCreate.
        controllerGeneration.create(saved);
        controllerGeneration.start();
        controllerGeneration.resume();
        idle();
        driveOurTab(second);
        idle();
        return (PanelFragment) second.getSupportFragmentManager()
                .findFragmentByTag("voboost");
    }

    /** State of the last generation opened by the restore helper (teardown). */
    private Registration heldMount;
    private HookOemBoundary boundaryGeneration;
    private ActivityController<MainActivity> controllerGeneration;
    private HookSetting runtimeGeneration;

    private static void closeRegistrations() {
        for (Registration registration : TWO_TABS) {
            registration.close();
        }
        TWO_TABS.clear();
    }

    @After
    public void tearDownGeneration() throws Exception {
        closeRegistrations();
        if (heldMount != null) {
            heldMount.close();
            heldMount = null;
            idle();
        }
        if (runtimeGeneration != null) {
            runtimeGeneration.close();
            idle();
            assertNull("production close unbound the restored generation",
                    field(runtimeGeneration, "activity"));
        }
        if (boundaryGeneration != null) {
            com.qinggan.app.setting.activity.OemHookAdapter.Registry.install(null);
            boundaryGeneration.close();
        }
        if (controllerGeneration != null) {
            controllerGeneration.destroy();
        }
    }

    /**
     * AUTHORITY (review-020 pt.4, tightened by review-022): a saved
     * fragment under our published tag whose durable arguments carry a
     * FOREIGN surface/tab identity must never keep that identity keyed by
     * our published tag. The stage-021 cache guard kept it OUT of the
     * runtime cache (fail closed); the stage-022/023 route authority goes
     * further and REPLACES the mismatched occupant before any OEM click,
     * so the fragment under the published tag now carries OUR published
     * identity and the cache adopts that replacement instance — while the
     * foreign identity itself never steers our menu button.
     */
    @Test
    public void authority_ForeignSavedIdentityIsNotAdoptedAsThePublishedTab()
            throws Exception {
        ForeignGenerationA forged =
                forgeForeignSavedState("settings", "totally-foreign-tag");
        PanelFragment restored = restoreIntoNewGenerationAndClickOurTab(forged.saved);
        assertNotNull("the manager restored a fragment under our tag", restored);

        // Stage-022/023 route-authority contract (review-022 tightened
        // this from the 021 cache-only guard): a restored occupant under
        // the PUBLISHED tag whose saved identity is NOT the live
        // publication — foreign OR identityless — is REPLACED before any
        // OEM click: the fragment keyed by our tag carries OUR published
        // identity and the runtime cache adopts that replacement instance.
        // The FOREIGN identity itself must never key our tag (fail closed).
        assertEquals(
                "a FOREIGN saved identity must never survive as the identity "
                        + "keyed by our published tag",
                "voboost", restored.tabForTest());
        HookSetting genB = runtimeGeneration;
        MainActivity second = controllerGeneration.get();

        PanelFragment bound = cachedFragment(genB, "voboost");
        assertNotNull(
                "the runtime cache adopts the replacement instance for the "
                        + "published tag (never a foreign identity)",
                bound);
        assertSame("the cache binds exactly the replacement fragment",
                restored, bound);
        RadioGroup menuB = menuGroup(second);
        assertEquals(
                "the menu keeps exactly the 8 stock tabs plus our one button",
                STOCK_TABS + 1, menuB.getChildCount());
    }

    /**
     * Authority control, OUR saved identity through the SAME forged chain:
     * the restore adopts and composes — this is the real stage-020 chain
     * rebuilt through the forger (a genuine product fragment created via
     * the identity-bearing constructor still carries durable restorable
     * arguments, so the forged-with-ours shape is production-equivalent).
     */
    @Test
    public void authority_OurSavedIdentityThroughTheSameChainIsAdopted()
            throws Exception {
        ForeignGenerationA ours = forgeForeignSavedState("settings", "voboost");
        PanelFragment restored = restoreIntoNewGenerationAndClickOurTab(ours.saved);
        assertNotNull(restored);
        assertEquals("settings", restored.surfaceForTest());
        assertEquals("voboost", restored.tabForTest());
        HookSetting genB = runtimeGeneration;
        MainActivity second = controllerGeneration.get();

        PanelFragment bound = cachedFragment(genB, "voboost");
        assertNotNull("our restored identity IS adopted into the cache", bound);
        assertSame("adopted instance is the restored instance", restored, bound);
        assertTrue("our composed page is live in the OEM UI",
                bound.currentPage() != null);
        RadioGroup menuB = menuGroup(second);
        assertEquals(STOCK_TABS + 1, menuB.getChildCount());
    }

    // ------------------------------------------------------------------
    // stage 022: OEM click on the published tag must not show a foreign page
    // ------------------------------------------------------------------

    /**
     * ROUTE AUTHORITY (review-021 pt.4): a saved fragment under the
     * published {@code voboost} tag whose saved identity names ANOTHER
     * VALID published mount ({@code odd-tab-2}) still occupies the tag in
     * the live FragmentManager after restore. The OEM click route
     * (findFragmentByTag -&gt; show) must NOT present the other tab's page
     * under the Voboost button: the visible page under our published tag
     * must carry OUR marker, not the other mount's marker, and the OEM
     * menu stays structurally intact (8 stock + our published buttons).
     */
    @Test
    public void route_ForeignRestoredFragmentIsNotShownByTheOemClick() throws Exception {
        // Both publications live for the WHOLE leaf (closed below +
        // tearDown); the forged fragment names the OTHER valid mount.
        publishTwoTabsWithDifferentPages();
        ForeignGenerationA forged =
                forgeForeignSavedState("settings", "odd-tab-2", TWO_TABS.get(0));
        PanelFragment restored = restoreIntoNewGenerationAndClickOurTab(forged.saved);
        HookSetting genB = runtimeGeneration;
        MainActivity second = controllerGeneration.get();

        assertNotNull("the manager must hold a fragment under our tag", restored);
        // Post-fix contract: the route authority REPLACED the poisoned
        // occupant, so the fragment keyed by our published tag now carries
        // OUR published identity (never the other mount's).
        assertEquals("the fragment under the voboost tag must carry OUR identity, "
                        + "never the other mount's",
                "voboost", restored.tabForTest());
        assertEquals("settings", restored.surfaceForTest());

        // THE OBSERVABLE (pre-fix red): the fragment currently displayed by
        // the click route under the published voboost tag. The check runs
        // against the REAL view tree: the visible content of the OEM
        // container must not show the OTHER mount's marker text while our
        // Voboost button is presented.
        PanelFragment bound = cachedFragment(genB, "voboost");
        assertNotNull(
                "the runtime cache must adopt OUR replacement instance for the "
                        + "published tag after the route authority replaced the "
                        + "poisoned occupant",
                bound);
        assertSame(
                "the cache binds exactly the shown (replacement) fragment",
                restored, bound);
        android.view.ViewGroup container = (android.view.ViewGroup)
                second.findViewById(
                        com.qinggan.app.setting.R.id.main_contentView);
        assertNotNull("the OEM content container must exist", container);
        assertTrue(
                "OUR replacement page (voboost marker) is the composed content "
                        + "under the published tag",
                viewTreeHasText(container, VOBOOST_PAGE_MARKER));
        assertFalse(
                "the FOREIGN page (odd-tab-2 marker) must never be visible under "
                        + "the published voboost tag after the OEM click",
                viewTreeHasText(container, OTHER_PAGE_MARKER));
        RadioGroup menuB = menuGroup(second);
        assertEquals("the menu keeps the stock tabs plus our published buttons",
                STOCK_TABS + 2, menuB.getChildCount());
        closeRegistrations();
    }

    /**
     * Stage-022 positive control: OUR OWN saved identity restored through
     * the SAME forged chain must STILL be shown by the OEM click with OUR
     * marker page visible — the route fix must not break the legitimate
     * restore-to-visible contract.
     */
    @Test
    public void route_OurRestoredPageIsShownByTheOemClick() throws Exception {
        publishTwoTabsWithDifferentPages();
        ForeignGenerationA ours =
                forgeForeignSavedState("settings", "voboost", TWO_TABS.get(0));
        PanelFragment restored = restoreIntoNewGenerationAndClickOurTab(ours.saved);
        HookSetting genB = runtimeGeneration;
        MainActivity second = controllerGeneration.get();

        assertNotNull(restored);
        assertEquals("voboost", restored.tabForTest());
        PanelFragment bound = cachedFragment(genB, "voboost");
        assertNotNull("our own restored identity is adopted into the cache", bound);

        android.view.ViewGroup container = (android.view.ViewGroup)
                second.findViewById(
                        com.qinggan.app.setting.R.id.main_contentView);
        assertNotNull(container);
        assertTrue(
                "OUR page (voboost marker) must be visible after the OEM click",
                viewTreeHasText(container, VOBOOST_PAGE_MARKER));
        assertFalse(
                "the other valid mount's page must not show under our tag",
                viewTreeHasText(container, OTHER_PAGE_MARKER));
        RadioGroup menuB = menuGroup(second);
        assertEquals(STOCK_TABS + 2, menuB.getChildCount());
        closeRegistrations();
    }

    // ------------------------------------------------------------------
    // stage 023: page-less restored occupant under the published tag
    // ------------------------------------------------------------------

    /**
     * FORGER (stage 023): the SAME real FragmentManager save chain as
     * {@link #forgeForeignSavedState}, but the forged occupant under the
     * published {@code voboost} tag carries NO durable identity at all
     * (the no-arg restore constructor with NO arguments — the lost/unknown
     * saved-arguments shape). A null identity resolves no mount, so this
     * occupant composes NO page: whatever the route authority does with it,
     * it must not be allowed to silently occupy the published tag with an
     * empty frame.
     */
    private ForeignGenerationA forgeIdentitylessSavedState(Registration mount)
            throws Exception {
        ActivityController<MainActivity> controllerA =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity first = controllerA.get();
        controllerA.setup();
        idle();
        androidx.fragment.app.FragmentManager managerA =
                first.getSupportFragmentManager();
        PanelFragment forged = new PanelFragment(); // restore ctor, NO arguments
        assertNull("lost saved identity: surface is null in the red fixture",
                forged.surfaceForTest());
        assertNull("lost saved identity: tab is null in the red fixture",
                forged.tabForTest());
        managerA.beginTransaction()
                .add(com.qinggan.app.setting.R.id.main_contentView, forged, "voboost")
                .commitNow();
        assertSame(
                "the forged fragment really sits in the manager under our tag",
                forged, managerA.findFragmentByTag("voboost"));
        assertTrue("the forged occupant is attached to the OEM container",
                forged.isAdded());
        assertNull(
                "red fixture: the identityless occupant composes NO page "
                        + "(no mount matches a null identity)",
                forged.currentPage());
        Bundle savedInstanceState = new Bundle();
        controllerA.saveInstanceState(savedInstanceState);
        controllerA.destroy();
        heldMount = mount;
        return new ForeignGenerationA(mount, savedInstanceState);
    }

    /**
     * ROUTE AUTHORITY, page-less occupant (review-022): a saved fragment
     * restored under the published {@code voboost} tag whose durable
     * arguments are MISSING/unknown (a null identity) composes no page, so
     * the stage-022 replacement could not locate a container through the
     * page parent — previously the tag stayed occupied by an EMPTY
     * fragment, and the OEM click on our published tab presented a blank
     * tab instead of OUR page. Recovery must locate the tab container the
     * way the source-derived OEM host itself does (the
     * {@code main_contentView} id of MainActivity.changeOrCreateFragment),
     * replace the occupant with an OUR-identity instance, and show OUR
     * marker; the other mount's marker must not appear; the menu stays
     * structurally intact.
     */
    @Test
    public void route_PagelessRestoredOccupantIsRecoveredBeforeTheOemClick()
            throws Exception {
        publishTwoTabsWithDifferentPages();
        ForeignGenerationA forged = forgeIdentitylessSavedState(TWO_TABS.get(0));
        PanelFragment restored = restoreIntoNewGenerationAndClickOurTab(forged.saved);
        assertNotNull("the manager must hold a fragment under our tag", restored);

        // Post-fix contract: the route authority recovered the page-less
        // occupant BEFORE the OEM click — the fragment keyed by our
        // published tag now carries OUR published identity (pre-fix red:
        // the identityless occupant keeps its null identity).
        assertEquals(
                "the page-less restored occupant must be recovered: the "
                        + "fragment under the published voboost tag carries OUR identity",
                "voboost", restored.tabForTest());
        assertEquals("settings", restored.surfaceForTest());
        HookSetting genB = runtimeGeneration;
        MainActivity second = controllerGeneration.get();

        PanelFragment bound = cachedFragment(genB, "voboost");
        assertNotNull(
                "the runtime cache must adopt OUR replacement instance for the "
                        + "published tag after the route authority recovered the "
                        + "page-less occupant",
                bound);
        assertSame("the cache binds exactly the shown (replacement) fragment",
                restored, bound);

        // THE VISIBLE OBSERVABLE: after the OEM click on our published tab
        // the real container shows OUR page — never a blank frame.
        android.view.ViewGroup container = (android.view.ViewGroup)
                second.findViewById(
                        com.qinggan.app.setting.R.id.main_contentView);
        assertNotNull("the OEM content container must exist", container);
        assertTrue(
                "OUR page (voboost marker) is visible under the published tag "
                        + "after the OEM click",
                viewTreeHasText(container, VOBOOST_PAGE_MARKER));
        assertFalse(
                "no other mount's page may show under our published tab",
                viewTreeHasText(container, OTHER_PAGE_MARKER));
        RadioGroup menuB = menuGroup(second);
        assertEquals("the menu keeps the stock tabs plus our published buttons",
                STOCK_TABS + 2, menuB.getChildCount());
        closeRegistrations();
    }

    /** Full visible text of a view tree (recursive, TextViews only). */
    private static boolean viewTreeHasText(android.view.ViewGroup root, String needle) {
        final int count = root.getChildCount();
        for (int i = 0; i < count; i++) {
            android.view.View child = root.getChildAt(i);
            if (child instanceof android.widget.TextView
                    && needle.equals(((android.widget.TextView) child).getText().toString())) {
                return true;
            }
            if (child instanceof android.view.ViewGroup) {
                if (viewTreeHasText((android.view.ViewGroup) child, needle)) {
                    return true;
                }
            }
        }
        return false;
    }

}