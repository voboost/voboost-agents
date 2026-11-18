package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import android.os.Bundle;
import android.os.Parcel;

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
import androidx.fragment.app.FragmentManager;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookOemBoundary;
import ru.voboost.reflect.Reflect;
import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Panel;
import ru.voboost.ui.Registration;

/**
 * Stage 066 — CORE24 report-060 residual: the FragmentManager RESTORE leg
 * inside generation B, at the cross-loader cut the device model actually
 * has, plus the old-callback inertness leg across the same cut.
 *
 * <p>What was already green: {@link AgentOemCrossLoaderRestorePocTest}
 * (report-060 PoC) proves the durable identity arguments survive the
 * Parcel cut and a B-identity PanelFragment can resolve the live mount —
 * but its leaf stops at {@code mountFor}: the androidx FragmentManager
 * never RESTORED anything inside the child loader, and the old-callback
 * inertness was never exercised across the cut. {@link
 * AgentOemColdRecreateTest} closes the restore INSIDE one flat
 * classloader sandbox — exactly the gap its own control notes ("flat
 * Robolectric classpath этот gate не закрывает", UI-10).
 *
 * <p>This class restores the durable identity ACROSS the cross-loader cut
 * through the REAL androidx FragmentManager of a B-identity host activity:
 * the parent-side production runtime puts a real PanelFragment under our
 * real published tag (the production changeOrCreateFragment route), the
 * REAL parent FragmentManager saves that fragment
 * (saveFragmentInstanceState is exercised and asserted as an A-side
 * observable), the durable identity ARGUMENTS of that exact production
 * fragment are flattened through the framework Parcel and cross the cut,
 * and inside B a REAL FragmentManager of a B-identity MainActivity takes
 * ownership of a B-identity PanelFragment built from exactly those bytes
 * (the FragmentFactory restore shape: no-arg constructor, durable identity
 * from the wire, commit under the real tag), which composes a live page
 * over the one common bus. What crosses the cut is the durable identity —
 * the full nested Fragment.SavedState does NOT (see below); the B-side
 * add(...) is the manager TAKING OWNERSHIP of the identity-restored
 * fragment, not a replay of the saved A-side state.
 *
 * <p>HOST BOUNDARY (a limitation of the CURRENT Robolectric host model,
 * recorded in stage 066, not a claim about every host approach): the full
 * nested Fragment.SavedState pathway (setInitialSavedState) does not cross
 * THIS cut — Robolectric's Parcel is a Java-serialization shadow whose
 * resolveClass is bound to the sandbox loader, so the nested inner
 * androidx FragmentState materializes on the sandbox identity and the
 * B-side restore casts fail on identity (ClassCastException at
 * FragmentStateManager.restoreState). Observed experimentally with the
 * real parent SavedState bytes inside the real B manager. Whether the
 * nested SavedState crosses a real ART Parcel cut is a DEVICE-phase
 * question; what this host leaf proves is the restore shape the device
 * also runs — durable identity bytes + FragmentManager ownership +
 * generation inertness — plus the same fail-closed identity rules.
 *
 * <p>The inertness leaf (P4): after the teardown of generation A, the
 * captured A-identity fragment object — the exact instance whose state
 * crossed the cut — must stay INERT toward generation B: its rerender
 * probe neither resurrects its own dead page nor touches the B page, the
 * B fragment answers the same operations on the live common bus, and the
 * one-bus/two-identities fence holds (State is one instance, the
 * fragment classes differ, the restored instance is never the A object).
 *
 * <p>Boundaries (not claimed): still the host cross-loader model — the
 * physical ART/zygote process restart remains device-native scope. The
 * leaves are stage-027-protocol PoC EXTRAS: not in matrix bindings until
 * an independent review accepts them.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public final class AgentOemCrossLoaderFragmentManagerRestoreTest {

    private static final String FQCN = "ru.voboost.ui.qinggan.PanelFragment";
    private static final String FQCN_ACTIVITY =
            "com.qinggan.app.setting.activity.MainActivity";
    private static final String FQCN_SAVEDSTATE_NAME =
            "androidx.fragment.app.Fragment$SavedState";

    private Object savedAuthority;
    private HookOemBoundary boundary;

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

    // ------------------------------------------------------------------
    // generation-B loader (stage-060 delegation contract)
    // ------------------------------------------------------------------

    /**
     * Child-first generation loader with the stage-060 delegation contract:
     * the OEM com.qinggan slice is child-first (new identity), androidx and
     * ru.voboost app classes are redefined from parent bytes (new app
     * identities), android and kotlin delegate to the parent (SHARED
     * bootclasspath and runtime), and the ru.voboost.ui common bus
     * (State, Events, Mount, ...) delegates so there is ONE bus across
     * generations.
     */
    private static final class ModuleLoader extends java.net.URLClassLoader {
        private final java.net.URLClassLoader urlParent =
                AgentOemCrossLoaderFragmentManagerRestoreTest.class.getClassLoader()
                                instanceof java.net.URLClassLoader
                        ? (java.net.URLClassLoader)
                                AgentOemCrossLoaderFragmentManagerRestoreTest.class
                                        .getClassLoader()
                        : null;

        ModuleLoader(java.net.URL slice) {
            super(
                    new java.net.URL[] {slice},
                    AgentOemCrossLoaderFragmentManagerRestoreTest.class.getClassLoader());
            try {
                assertSame(org.json.JSONObject.class, loadClass("org.json.JSONObject"));
                assertSame(org.json.JSONException.class, loadClass("org.json.JSONException"));
            } catch (ClassNotFoundException failure) {
                throw new IllegalStateException("android-json-bootclasspath-missing", failure);
            }
        }

        private static boolean isCommonBus(String name) {
            return name.equals("ru.voboost.ui.State")
                    || name.equals("ru.voboost.ui.Events")
                    || name.equals("ru.voboost.ui.Mount")
                    || name.equals("ru.voboost.ui.Panel")
                    || name.equals("ru.voboost.ui.Registration")
                    || name.equals("ru.voboost.ui.AgentUi")
                    || name.equals("ru.voboost.ui.Lang");
        }

        /**
         * Shared HOST infrastructure on this firmware (device model): the
         * com.pateo.material widget library is framework-adjacent OEM code
         * that many processes link againstshared, exactly like android.* —
         * it is NOT part of this application's own DEX. The layout inflater
         * and the view casts run against ONE pateo identity; the app slice
         * (com.qinggan.app.setting.*, the application APK) is what stays
         * child-first for the new generation identity.
         */
        private static boolean isSharedHostInfra(String name) {
            return name.startsWith("com.pateo.");
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("java.")
                    || name.startsWith("javax.")
                    || name.startsWith("sun.")
                    || name.startsWith("jdk.")
                    || name.startsWith("org.junit")
                    // Android's org.json APIs share bootclasspath identity across generations.
                    || name.startsWith("org.json.")
                    || isCommonBus(name)
                    || isSharedHostInfra(name)) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                if (name.startsWith("ru.voboost.") || name.startsWith("androidx.")) {
                    java.net.URLClassLoader p = urlParent;
                    if (p == null) throw new ClassNotFoundException(name);
                    String resource = name.replace('.', '/') + ".class";
                    java.net.URL url = p.findResource(resource);
                    if (url == null) throw new ClassNotFoundException(name);
                    byte[] raw;
                    try (InputStream in = url.openStream();
                            ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[8192];
                        for (int n; (n = in.read(buf)) > 0; ) {
                            out.write(buf, 0, n);
                        }
                        raw = out.toByteArray();
                    } catch (IOException e) {
                        throw new ClassNotFoundException(name, e);
                    }
                    loaded =
                            defineClass(
                                    name,
                                    ByteBuffer.wrap(raw),
                                    (java.security.ProtectionDomain) null);
                } else if (name.startsWith("android.")
                        || name.startsWith("kotlin.")
                        || name.startsWith("kotlinx.")) {
                    loaded = super.loadClass(name, false);
                } else {
                    loaded = findClass(name);
                }
            }
            if (resolve) resolveClass(loaded);
            return loaded;
        }
    }

    /**
     * The generation-B slice: the compiled app classes JAR (not the javac
     * dir — the R class the OEM activity needs is bundled by AGP into the
     * compile-app-classes jar, and the module resources like the menu
     * layout resolve through the Robolectric sandbox).
     */
    private static Path sliceJar() {
        Path rel =
                Paths.get(
                        "stubs/settings-oem/build/intermediates/compile_app_classes_jar"
                                + "/release/bundleReleaseClassesToCompileJar/classes.jar");
        if (Files.isRegularFile(rel)) return rel;
        Path cwdRel = Paths.get(System.getProperty("user.dir")).normalize();
        for (Path d = cwdRel; d != null; d = d.getParent()) {
            Path cand = d.resolve(rel);
            if (Files.isRegularFile(cand)) return cand;
        }
        return rel;
    }

    /** The loader over the app-classes slice jar (a jar URL for URLClassLoader). */
    private static ModuleLoader newSliceLoader() throws Exception {
        Path jar = sliceJar();
        assertTrue(
                "prebuilt A09 slice app-classes jar missing (compile the "
                        + "slice first): "
                        + jar,
                Files.isRegularFile(jar));
        return new ModuleLoader(
                new java.net.URL("jar", "", jar.toUri().toString() + "!/"));
    }

    private static java.lang.reflect.Method declared(
            Class<?> owner, String name, Class<?>... params) throws Exception {
        java.lang.reflect.Method m = owner.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
    }

    private static void idle() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    /** Production runtime on generation A, exactly as AgentOemColdRecreateTest opens it. */
    private static HookSetting startHookSetting(MainActivity activity,
            HookOemBoundary line) throws Exception {
        AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "ui-qinggan",
                        new org.json.JSONObject(),
                        AgentRuntimeFacts.allUnknown(
                                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                        activity,
                        MainActivity.class.getClassLoader(),
                        "com.qinggan.app.setting",
                        line.asHooks());
        HookSetting opened = HookSetting.open(context);
        assertTrue("the A09 slice must expose the hook seams", opened.start());
        return opened;
    }

    private static Registration publishVoboostMount() {
        return AgentUi.forOwner("ui-qinggan")
                .show("settings", "voboost")
                .position(42)
                .panel(Panel.of())
                .publish();
    }

    private static void driveOurTab(Object activity) throws Exception {
        // reflective drive: inside generation B the same member runs on the
        // B-identity slice class; on the parent it is the profile slice.
        java.lang.reflect.Method change =
                activity.getClass().getDeclaredMethod("changeOrCreateFragment", String.class);
        change.setAccessible(true);
        change.invoke(activity, "voboost");
        idle();
    }

    /**
     * The A-side fixture shared by both leaves: a live production
     * generation A (real runtime, real published mount, real tagged
     * fragment), the saved-state wire produced by the REAL parent
     * FragmentManager, and the cold teardown (runtime first, activity
     * destroy). Returns the exact A-identity fragment captured for the
     * inertness leg.
     */
    private static final class GenerationA {
        final PanelFragment liveA;
        final byte[] wire;
        final HookSetting runtime;

        GenerationA(PanelFragment liveA, byte[] wire, HookSetting runtime) {
            this.liveA = liveA;
            this.wire = wire;
            this.runtime = runtime;
        }
    }

    private GenerationA buildGenerationA() throws Exception {
        Registration mount = publishVoboostMount();
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity activity = controller.get();
        HookSetting runtimeA = startHookSetting(activity, boundary);
        controller.setup();
        idle();
        driveOurTab(activity);
        FragmentManager managerA = activity.getSupportFragmentManager();
        PanelFragment liveA = (PanelFragment) managerA.findFragmentByTag("voboost");
        assertNotNull("generation A holds the production tagged fragment", liveA);
        assertNotNull("generation A fragment composes its live page", liveA.currentPage());

        Fragment.SavedState stateA = managerA.saveFragmentInstanceState(liveA);
        assertNotNull("the real FragmentManager saves our fragment's state", stateA);
        // HOST BOUNDARY (recorded honestly): the SavedState payload nests a
        // Java-serialized inner FragmentState; Robolectric's Parcel is a
        // Java-serialization shadow whose resolveClass is bound to the
        // SANDBOX loader, so a nested Parcelable identity CANNOT cross this
        // host cut (proven experimentally in stage 066: the inner cast in
        // FragmentStateManager.restoreState fails on identity). What DOES
        // cross — proven by stage-060 P2 — is the durable identity
        // ARGUMENTS Bundle (the framework Parcel of the identity exactly
        // as the OEM save path persists it). The B-side leg below restores
        // from THAT wire through the real B FragmentManager; the nested
        // full SavedState pathway stays device-phase (ART Parcel).
        Parcel parcel = Parcel.obtain();
        Bundle argumentsA = liveA.getArguments();
        assertNotNull("the live fragment must carry durable identity arguments", argumentsA);
        parcel.writeBundle(argumentsA);
        byte[] wireBytes = parcel.marshall();
        parcel.recycle();
        assertTrue(wireBytes != null && wireBytes.length > 0);

        // cold teardown: production runtime FIRST, then the activity.
        runtimeA.close();
        idle();
        controller.destroy();
        idle();
        assertNull("the production close unbound the old activity",
                fieldOrNull(runtimeA, "activity"));
        mount.close();

        // local mount copy for the B world is republished by the leaves
        return new GenerationA(liveA, wireBytes, runtimeA);
    }

    private static Object fieldOrNull(Object target, String name) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (Exception e) {
            return "field-missing:" + name;
        }
    }

    // ------------------------------------------------------------------
    // P3 — FragmentManager restore INSIDE generation B
    // ------------------------------------------------------------------

    /**
     * The REAL androidx FragmentManager of a B-identity host activity takes
     * ownership of our production fragment's durable identity restored
     * inside the child-first generation-B loader: the ARGUMENTS wire bytes
     * produced from the real production fragment are unmarshalled with the
     * B loader, a no-arg factory fragment gets the restored identity
     * through the production setArguments, a REAL B-side FragmentManager
     * commits it under our real published tag, and the restored
     * fragment's durable identity composes a live page against the one
     * common bus. This leaf claims durable-identity rehydration + B
     * FragmentManager ownership — NOT a restore of the A-side nested
     * Fragment.SavedState (that pathway does not cross this host cut;
     * see the class HOST BOUNDARY note).
     */
    @Test
    public void p3_bFragmentManagerOwnsTheIdentityRestoredFromTheAWire() throws Exception {

        final GenerationA gen = buildGenerationA();
        Path dump = Paths.get("build/oem-offline/core24-stage-066/fmarguments-A-to-B.bin");
        Files.createDirectories(dump.getParent());
        Files.write(dump, gen.wire);

        final Registration mountB = publishVoboostMount();
        try {
            ModuleLoader b = null;
            try {
                b = newSliceLoader();
                Class<?> panelB = b.loadClass(FQCN);
                Class<?> fragB = b.loadClass("androidx.fragment.app.Fragment");
                Class<?> activityB = b.loadClass(FQCN_ACTIVITY);

                // identity fences on the B side
                assertTrue(
                        "A-identity class must be foreign to B",
                        !panelB.isInstance(gen.liveA));

                // a real host activity INSIDE B
                android.app.Activity activityReal =
                        Robolectric.buildActivity(
                                        activityB.asSubclass(android.app.Activity.class))
                                .setup()
                                .get();
                // B-identity FragmentManager recovered via reflection —
                // never cast to the PARENT's androidx types (parallel worlds).
                Object managerB =
                        activityReal
                                .getClass()
                                .getMethod("getSupportFragmentManager")
                                .invoke(activityReal);
                assertNotNull(
                        "generation B has a live FragmentManager", managerB);

                // Unmarshal the durable identity arguments with the B loader
                // — the stage-060 P2 wire — nested inner FragmentState
                // identity CANNOT cross the HOST cut (see buildGenerationA
                // boundary note; device-phase ART Parcel).
                Parcel in = Parcel.obtain();
                in.unmarshall(gen.wire, 0, gen.wire.length);
                in.setDataPosition(0);
                Bundle argumentsB = in.readBundle(b);
                in.recycle();
                assertNotNull("the identity wire must unmarshal inside B", argumentsB);
                assertEquals("settings", argumentsB.getString("voboost.surface"));
                assertEquals("voboost", argumentsB.getString("voboost.tab"));

                // The FragmentFactory restore shape: the no-arg constructor,
                // the restored durable identity re-attached through the
                // production setArguments the live path uses, and the REAL
                // FragmentManager committing the restore under our real tag.
                // Every B-identity call below is reflective because the
                // parent has no typed reference to these classes.
                Object fragInstance = panelB.getDeclaredConstructor().newInstance();
                declared(fragB, "setArguments", Bundle.class).invoke(fragInstance, argumentsB);
                Object tx =
                        managerB.getClass().getMethod("beginTransaction").invoke(managerB);
                java.lang.reflect.Method addB =
                        tx.getClass().getMethod("add", Integer.TYPE, fragB, String.class);
                addB.setAccessible(true);
                addB.invoke(
                        tx, Integer.valueOf(android.R.id.content), fragInstance, "voboost");
                java.lang.reflect.Method commitB = tx.getClass().getMethod("commitNow");
                commitB.setAccessible(true);
                commitB.invoke(tx);
                idle();

                // the manager — not the test — holds the
                // restored fragment under our real tag
                Object byTag =
                        managerB
                                .getClass()
                                .getMethod("findFragmentByTag", String.class)
                                .invoke(managerB, "voboost");
                assertNotNull(
                        "the real B FragmentManager holds the identity-restored "
                                + "fragment under our tag",
                        byTag);
                assertSame(
                        "the restored fragment is the one built from "
                                + "the A wire bytes",
                        fragInstance,
                        byTag);

                // restored durable identity + live page
                assertEquals(
                        "settings",
                        declared(panelB, "surfaceForTest").invoke(fragInstance));
                assertEquals(
                        "voboost", declared(panelB, "tabForTest").invoke(fragInstance));
                Object page = declared(panelB, "currentPage").invoke(fragInstance);
                assertNotNull(
                        "the identity-restored B fragment composes a live page "
                                + "from the saved durable identity",
                        page);
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                if (b != null) {
                    try {
                        b.close();
                    } catch (IOException ignore) {
                        // best-effort close of a probe loader
                    }
                }
            }
        } finally {
            mountB.close();
        }
    }

    // ------------------------------------------------------------------
    // P4/P5 — old-callback inertness across the cut
    // ------------------------------------------------------------------

    /**
     * The late-callback harness: one A-identity rerender callback is
     * posted DELAYED (60s of the paused Robolectric clock) on the PAUSED
     * main looper. Robolectric semantics that make this a REAL gate:
     * idle() executes only messages already due at the CURRENT clock,
     * and nothing in the leaf advances the clock; a 60s-delayed post
     * cannot be executed by ANY idle() in the teardown or the B-restore
     * phases. Only releaseQueue() — an explicit idleFor() that advances
     * the clock past the delay — can run it. This is the minimal
     * existing Robolectric seam for "a callback the dying generation
     * scheduled, fired once the new generation is already live",
     * without new production seams and without a background thread
     * race.
     */
    private interface LateCallbackHarness {
        /** Called BEFORE the A teardown: enqueues the A-side callback. */
        void enqueueInA(PanelFragment deadA);

        /** Called AFTER the B restore: lets the queued callback run. */
        void releaseQueue();
    }

    /**
     * P5 — the queued-callback inertness across the cut, with a PROVEN
     * release ordering. The leaf proves the exact sequence
     * "A queues its callback -> A is torn down cold -> B goes live ->
     * the A callback finally fires": the delayed callback is not due
     * during the teardown or the B restore (the clock never advances
     * there), ranA == false is enforced at every phase boundary, and
     * only the explicit releaseQueue() after B's live-publication runs
     * it. The release must be inert: no crash, no resurrection of the
     * dead A page, no recomposition of the B page (asserted by
     * first-child identity inside B's ScrollView, which a recomposition
     * would replace), and B's own rerender still works afterwards (the
     * sensitivity check that the observable actually moves when a live
     * generation composes).
     */
    @Test
    public void p5_callbackQueuedInGenerationAIsInertAfterTheBLiveRelease()
        throws Exception {
        // Order of phases, all on the main (test) thread: build A live ->
        // A ENQUEUES its own delayed rerender callback on the PAUSED main
        // looper (not due for 60s of the paused clock) -> cold teardown
        // of A -> B restored from the wire and live -> release (advance
        // the clock past the delay) -> assertions.
        final RuntimeException[] lateDeath = new RuntimeException[1];
        final boolean[] ranA = new boolean[1];
        LateCallbackHarness harness =
            new LateCallbackHarness() {
                @Override
                public void enqueueInA(final PanelFragment deadA) {
                    // postDelayed on a PAUSED looper: idle() (which
                    // never advances the clock) cannot run this;
                    // only the idleFor() in releaseQueue() can.
                    android.os.Handler handler =
                            new android.os.Handler(android.os.Looper.getMainLooper());
                    handler.postDelayed(
                            new Runnable() {
                                @Override
                                public void run() {
                                    ranA[0] = true;
                                    try {
                                        deadA.rerender();
                                    } catch (RuntimeException e) {
                                        lateDeath[0] = e;
                                    }
                                }
                            },
                            60_000L);
                }

                @Override
                public void releaseQueue() {
                    Shadows.shadowOf(android.os.Looper.getMainLooper())
                            .idleFor(65, java.util.concurrent.TimeUnit.SECONDS);
                }
            };

        // --- generation A: live, then the callback is queued IN A ---
        Registration mountA = publishVoboostMount();
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class);
        MainActivity activity = controller.get();
        HookSetting runtimeA = startHookSetting(activity, boundary);
        controller.setup();
        idle();
        driveOurTab(activity);
        FragmentManager managerA = activity.getSupportFragmentManager();
        final PanelFragment liveA = (PanelFragment) managerA.findFragmentByTag("voboost");
        assertNotNull("generation A holds the production tagged fragment", liveA);
        Object pageA = liveA.currentPage();
        assertNotNull("generation A fragment composes its live page", pageA);

        harness.enqueueInA(liveA);
        // The delayed callback is queued, not run: it is not due at
        // the current paused clock.
        assertFalse("queued callback must not run before the teardown", ranA[0]);

        // --- cold teardown of A (the callback CANNOT be released by
        // any idle() here: idle() executes only already-due messages
        // and the clock never advances during the teardown. ranA ==
        // false is enforced at every phase boundary — this is what
        // makes the ordering claim "A queued -> A torn down ->
        // B live -> A callback fires" PROVEN rather than assumed). ---
        runtimeA.close();
        idle();
        assertFalse("the queued A callback must not run during the A teardown",
                ranA[0]);
        controller.destroy();
        idle();
        assertFalse("the queued A callback must not run after the A destroy",
                ranA[0]);
        assertNull("the production close unbound the old activity",
                fieldOrNull(runtimeA, "activity"));
        mountA.close();
        assertNull("the A page is detached by the cold teardown", liveA.currentPage());
        assertFalse("the queued A callback must not run after the A page detach",
                ranA[0]);

        // --- generation B: restored from the A wire (P3 route) ---
        final Registration mountB = publishVoboostMount();
        ModuleLoader loaderB = null;
        Registration replacementB = null;
        try {
            loaderB = newSliceLoader();
            Class<?> panelB = loaderB.loadClass(FQCN);
            Class<?> activityB = loaderB.loadClass(FQCN_ACTIVITY);
            Class<?> fragB = loaderB.loadClass("androidx.fragment.app.Fragment");

            android.app.Activity activityReal =
                    Robolectric.buildActivity(
                                    activityB.asSubclass(android.app.Activity.class))
                            .setup()
                            .get();
            Object managerB =
                    activityReal
                            .getClass()
                            .getMethod("getSupportFragmentManager")
                            .invoke(activityReal);
            // The identity wire for B comes from the arguments of the SAME
            // A fragment instance whose callback is queued (fresh flatten:
            // the P4 wire was for the already-destroyed pair; here the
            // wire is regenerated before the queue release for THIS A).
            Parcel in = Parcel.obtain();
            in.writeBundle(liveA.getArguments());
            byte[] wireBytes = in.marshall();
            in.recycle();
            in = Parcel.obtain();
            in.unmarshall(wireBytes, 0, wireBytes.length);
            in.setDataPosition(0);
            Bundle argumentsB = in.readBundle(loaderB);
            in.recycle();
            assertNotNull("the identity wire must unmarshal inside B", argumentsB);
            assertEquals("settings", argumentsB.getString("voboost.surface"));
            assertEquals("voboost", argumentsB.getString("voboost.tab"));

            Object fragInstance = panelB.getDeclaredConstructor().newInstance();
            declared(fragB, "setArguments", Bundle.class).invoke(fragInstance, argumentsB);
            Object tx = managerB.getClass().getMethod("beginTransaction").invoke(managerB);
            java.lang.reflect.Method addB =
                    tx.getClass().getMethod("add", Integer.TYPE, fragB, String.class);
            addB.setAccessible(true);
            addB.invoke(tx, Integer.valueOf(android.R.id.content), fragInstance, "voboost");
            java.lang.reflect.Method commitB = tx.getClass().getMethod("commitNow");
            commitB.setAccessible(true);
            commitB.invoke(tx);
            idle();

            Object underTag =
                    managerB
                            .getClass()
                            .getMethod("findFragmentByTag", String.class)
                            .invoke(managerB, "voboost");
            assertSame(fragInstance, underTag);
            Object pageB = declared(panelB, "currentPage").invoke(underTag);
            assertNotNull("generation B composes its own live page", pageB);
            // STILL before the release: the A callback has not run even
            // though B went fully live on the main looper.
            assertFalse(
                    "the queued A callback must not run during the B restore",
                    ranA[0]);

            // The B-side composition observable: compatible rerender keeps
            // both page and content identity; an ownership change recomposes
            // content. The released A callback must affect neither path. (pageB is an
            // android.widget.ScrollView delegated to the parent loader,
            // so the host sees the same class.)
            assertTrue(
                    "the B page must be a host-visible ViewGroup",
                    pageB instanceof android.view.ViewGroup);
            final android.view.ViewGroup pageBGroup =
                    (android.view.ViewGroup) pageB;
            assertNotNull("the B page composes a first child",
                    pageBGroup.getChildAt(0));
            final android.view.View bFirstChildBefore =
                    pageBGroup.getChildAt(0);

            // --- release the queue: the A-queued callback finally RUNS
            // (first time it can: the explicit idleFor() advances the
            // paused clock past the 60s delay, AFTER B's live
            // publication; nothing before this point in the leaf
            // could have executed it). ---
            harness.releaseQueue();

            // (1) the queued callback RAN (proof it was really released)
            assertTrue("the queued A callback must run on release", ranA[0]);
            // (2) it stayed inert: no crash out of the dead fragment
            assertNull("the dead fragment's rerender must not crash", lateDeath[0]);
            // (3) no resurrection of the dead A page: currentPage() on
            // the dead A fragment must still be null after its queued
            // rerender finally fired (the production dead-page guard).
            assertNull(
                    "no resurrection of the dead A page after release",
                    liveA.currentPage());
            // (4) the B page is untouched: the ScrollView object AND its
            // composed first child both survive the released A callback
            // — the child identity is the real recomposition observable,
            // which assertSame(pageB) alone cannot see.
            assertSame(
                    "the B page object survives the released A callback",
                    pageB,
                    declared(loaderB.loadClass(FQCN), "currentPage").invoke(underTag));
            assertSame(
                    "the B page composition is untouched by the A callback",
                    bFirstChildBefore,
                    ((android.view.ViewGroup)
                                    declared(loaderB.loadClass(FQCN), "currentPage")
                                            .invoke(underTag))
                            .getChildAt(0));
            // (5) B's compatible refresh preserves content. A new owned
            // publication must recompose, proving the identity observation
            // would detect an actual replacement rather than passing vacuously.
            declared(loaderB.loadClass(FQCN), "rerender").invoke(underTag);
            idle();
            assertSame("B keeps its content on a compatible refresh", bFirstChildBefore, pageBGroup.getChildAt(0));
            mountB.close();
            replacementB = AgentUi.forOwner("new-owner").show("settings", "voboost")
                    .panel(Panel.of()).publish();
            declared(loaderB.loadClass(FQCN), "rerender").invoke(underTag);
            idle();
            assertSame("B keeps the same ScrollView after the new publication", pageB,
                    declared(loaderB.loadClass(FQCN), "currentPage").invoke(underTag));
            assertNotSame("a changed owner recomposes content: the identity observable is sensitive",
                    bFirstChildBefore, pageBGroup.getChildAt(0));
        } finally {
            if (loaderB != null) {
                try {
                    loaderB.close();
                } catch (IOException ignore) {
                    // best-effort close of a probe loader
                }
            }
            if (replacementB != null) replacementB.close();
            mountB.close();
        }
    }

    /**
     * Once generation B is live from the saved bytes, the captured
     * A-identity fragment — the exact instance whose state crossed the cut
     * — stays INERT: its rerender probe does not resurrect its own dead
     * page and does not touch the B page, while the same probe on the
     * restored B fragment operates normally on the live common bus. One
     * bus, two class identities: the inertness is the generation contract,
     * not class identity by proxy. (A synthetic producer-consumer queue
     * on the paused main looper ARRIVES after B is live and all
     * assertions hold; the queue leg with a callback queued BEFORE the
     * teardown is p5.)
     */
    @Test
    public void p4_theOldGenerationProbeStaysInertOnceGenerationBIsLive()
            throws Exception {

        final GenerationA gen = buildGenerationA();
        final Registration mountB = publishVoboostMount();
        ModuleLoader loaderB = null;
        try {
            // Main thread like P3 (the FragmentManager restore is a
            // main-looper operation; the identity cut stays loader-scoped).
            loaderB = newSliceLoader();
            Class<?> panelB = loaderB.loadClass(FQCN);
            Class<?> activityB = loaderB.loadClass(FQCN_ACTIVITY);
            Class<?> fragB = loaderB.loadClass("androidx.fragment.app.Fragment");

            android.app.Activity activityReal =
                    Robolectric.buildActivity(
                                    activityB.asSubclass(android.app.Activity.class))
                            .setup()
                            .get();
            Object managerB =
                    activityReal
                            .getClass()
                            .getMethod("getSupportFragmentManager")
                            .invoke(activityReal);
            Parcel in = Parcel.obtain();
            in.unmarshall(gen.wire, 0, gen.wire.length);
            in.setDataPosition(0);
            // Arguments wire with the B loader (see P3 and the
            // buildGenerationA boundary note).
            Bundle argumentsB = in.readBundle(loaderB);
            in.recycle();
            assertNotNull(argumentsB);
            assertEquals("settings", argumentsB.getString("voboost.surface"));
            assertEquals("voboost", argumentsB.getString("voboost.tab"));

            Object fragInstance = panelB.getDeclaredConstructor().newInstance();
            declared(fragB, "setArguments", Bundle.class).invoke(fragInstance, argumentsB);
            Object tx = managerB.getClass().getMethod("beginTransaction").invoke(managerB);
            java.lang.reflect.Method addB =
                    tx.getClass().getMethod("add", Integer.TYPE, fragB, String.class);
            addB.setAccessible(true);
            addB.invoke(
                    tx, Integer.valueOf(android.R.id.content), fragInstance, "voboost");
            java.lang.reflect.Method commitB = tx.getClass().getMethod("commitNow");
            commitB.setAccessible(true);
            commitB.invoke(tx);
            idle();

            assertEquals(
                    "settings",
                    declared(panelB, "surfaceForTest").invoke(fragInstance));
            assertEquals(
                    "voboost", declared(panelB, "tabForTest").invoke(fragInstance));
            // the manager holds the restored fragment under our real tag
            Object underTag =
                    managerB
                            .getClass()
                            .getMethod("findFragmentByTag", String.class)
                            .invoke(managerB, "voboost");
            assertSame(fragInstance, underTag);
            Object pageB = declared(panelB, "currentPage").invoke(underTag);
            assertNotNull("generation B composes its own live page", pageB);
            // the B fragment's rerender observable WORKS
            declared(panelB, "rerender").invoke(underTag);
            idle();
            assertSame(
                    "the B rerender keeps the same live page",
                    pageB,
                    declared(panelB, "currentPage").invoke(underTag));
            Object fragmentB = underTag;

            // ---- the inertia leg, parent side where the A object lives:
            // the dead A fragment probes must stay inert.
            // (a) no resurrection of the dead page.
            gen.liveA.rerender();
            idle();
            assertNull(
                    "the dead A fragment's rerender must not resurrect its page",
                    gen.liveA.currentPage());
            // (b) the B page is untouched by the A-side probe.
            assertSame(
                    "the B fragment's page survives the A-side inert probes",
                    pageB,
                    declared(loaderB.loadClass(FQCN), "currentPage").invoke(fragmentB));
            // (c) one common bus across the generations, two identities.
            assertSame(
                    "one common State bus across the generations",
                    ru.voboost.ui.State.get(),
                    loaderB.loadClass("ru.voboost.ui.State").getMethod("get").invoke(null));
            assertNotSame(
                    "the restored B instance is never the A object",
                    gen.liveA,
                    fragmentB);
            assertTrue(
                    "A's class is foreign to B",
                    !loaderB.loadClass(FQCN).isInstance(gen.liveA));
            // (d) the B fragment's OWN rerender still operates after the
            // A-side probes — the live generation is not poisoned by them.
            declared(loaderB.loadClass(FQCN), "rerender").invoke(fragmentB);
            idle();
            assertSame(
                    "the B generation stays fully operational",
                    pageB,
                    declared(loaderB.loadClass(FQCN), "currentPage").invoke(fragmentB));
        } finally {
            if (loaderB != null) {
                try {
                    loaderB.close();
                } catch (IOException ignore) {
                    // best-effort close of a probe loader
                }
            }
            mountB.close();
        }
    }

}
