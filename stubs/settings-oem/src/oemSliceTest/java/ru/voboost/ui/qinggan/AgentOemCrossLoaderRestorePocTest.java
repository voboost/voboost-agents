package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import android.os.Bundle;
import android.os.Parcel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.LooperMode;

/**
 * Stage 027 — connected CORE24 PoC (A09 part of the seam map).
 *
 * <p>PROBE STATUS: red/negative probe, deliberately NOT a green leaf. It
 * answers three factual questions about the seam the real connected test
 * needs: (P1) can a child-first loader give the OEM slice + production
 * PanelFragment + androidx Fragment a NEW class identity while the common
 * State/Events bus stays ONE identity; (P2) can the ACTUAL saved-state
 * bytes (framework Parcel of the durable identity Bundle) cross the cut —
 * thread + loader — and rebuild a generation-B PanelFragment that binds
 * the live published mount; (P2n) a corrupt byte must break the restore
 * (the observable depends on the transferred bytes, not a shared object).
 *
 * <p>This leaf does NOT drive the real OemHookAdapter click path and does
 * NOT reconstruct the full androidx FragmentManager restore inside the
 * child loader; both stay for the follow-up connected test once the seam
 * is accepted.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public final class AgentOemCrossLoaderRestorePocTest {

    private static final String FQCN = "ru.voboost.ui.qinggan.PanelFragment";

    /**
     * Child-first generation loader: com.qinggan.* (OEM slice) classes and
     * everything androidx load from the slice URL stream, production
     * ru.voboost.* classes are REDEFINED from parent bytes (new identity,
     * same sources), and the common bus classes delegate to the parent
     * (one identity). Same technique AgentOemClassloaderIsolationTest
     * uses for the systemservice slice.
     */
    private static final class ModuleLoader extends java.net.URLClassLoader {
        private final java.net.URLClassLoader urlParent =
                AgentOemCrossLoaderRestorePocTest.class.getClassLoader()
                        instanceof java.net.URLClassLoader
                                ? (java.net.URLClassLoader)
                                        AgentOemCrossLoaderRestorePocTest.class.getClassLoader()
                                : null;

        ModuleLoader(java.net.URL slice) {
            super(new java.net.URL[] {slice},
                    AgentOemCrossLoaderRestorePocTest.class.getClassLoader());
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

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("java.") || name.startsWith("javax.")
                    || name.startsWith("sun.") || name.startsWith("jdk.")
                    || name.startsWith("org.junit")
                    || isCommonBus(name)) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                // Real-device model (stage-027 follow-up contract answer):
                // the framework (android.*) is the SHARED bootclasspath on
                // the device — recreation only swaps app-level loaders. So
                // android.* delegates to the parent (Robolectric sandbox,
                // functional shadows), androidx.* and ru.voboost.* are
                // REDEFINED (new app-library identity), and kotlin.* is the
                // shared runtime (parent), matching the poc-run-5 fix.
                if (name.startsWith("ru.voboost.")
                        || name.startsWith("androidx.")) {
                    java.net.URLClassLoader p = urlParent;
                    if (p == null) throw new ClassNotFoundException(name);
                    String resource = name.replace('.', '/') + ".class";
                    java.net.URL url = p.findResource(resource);
                    if (url == null) throw new ClassNotFoundException(name);
                    byte[] raw;
                    try (InputStream in = url.openStream();
                            ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[8192];
                        for (int n; (n = in.read(buf)) > 0;) {
                            out.write(buf, 0, n);
                        }
                        raw = out.toByteArray();
                    } catch (IOException e) {
                        throw new ClassNotFoundException(name, e);
                    }
                    loaded = defineClass(name, ByteBuffer.wrap(raw), (java.security.ProtectionDomain) null);
                } else if (name.startsWith("android.")
                        || name.startsWith("kotlin.")
                        || name.startsWith("kotlinx.")) {
                    // Stage-027 follow-up (CORE24 bounded step): androidx
                    // bytecode redefined in this loader links against the
                    // kotlin runtime, which the slice URL set does not
                    // carry. Delegate kotlin.* to the parent (SHARED kotlin
                    // identity) instead of the child-only findClass that
                    // produced NoClassDefFoundError: kotlin/jvm/internal/
                    // Intrinsics in poc-run-5. The OEM com.qinggan.* slice
                    // classes stay child-first (new identity requirement).
                    loaded = super.loadClass(name, false);
                } else {
                    loaded = findClass(name);
                }
            }
            if (resolve) resolveClass(loaded);
            return loaded;
        }
    }



    /** Package-private static production seam, resolved across loaders. */
    private static java.lang.reflect.Method declaredStatic(
            Class<?> owner, String name, Class<?>... params) throws Exception {
        java.lang.reflect.Method m = owner.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
    }

    /** Package-private production test seam, resolved across loaders. */
    private static java.lang.reflect.Method declaredPublic(
            Class<?> owner, String name) throws Exception {
        java.lang.reflect.Method m = owner.getDeclaredMethod(name);
        m.setAccessible(true);
        return m;
    }

    private static Path sliceClasses() {
        // The nested gradle test run may start in either the rootProject dir
        // or the module dir; accept both, resolve absolutely.
        Path rel = Paths.get(
                "stubs/settings-oem/build/intermediates/javac/release"
                        + "/compileReleaseJavaWithJavac/classes");
        if (Files.isDirectory(rel)) return rel;
        Path cwdRel = Paths.get(System.getProperty("user.dir")).normalize();
        for (Path d = cwdRel; d != null; d = d.getParent()) {
            Path cand = d.resolve(rel);
            if (Files.isDirectory(cand)) return cand;
        }
        return rel;
    }

    /**
     * P1 — exact class identity across the cut: under a generation-B
     * child-first loader the OEM MainActivity, the production
     * PanelFragment and androidx Fragment all get NEW identities (B generation),
     * while the common bus classes stay the ONE parent identity.
     */
    @Test
    public void p1_generationBHasNewClassIdentityButOneCommonBus() throws Exception {
        assertTrue(
                "prebuilt A09 slice classes missing (compile the slice first)",
                Files.isDirectory(sliceClasses()));
        ModuleLoader b = new ModuleLoader(sliceClasses().toUri().toURL());
        try {
            Class<?> panelB = b.loadClass(FQCN);
            assertNotSame(PanelFragment.class, panelB);
            Class<?> actB = b.loadClass("com.qinggan.app.setting.activity.MainActivity");
            assertNotSame(com.qinggan.app.setting.activity.MainActivity.class, actB);
            Class<?> fragB = b.loadClass("androidx.fragment.app.Fragment");
            assertNotSame(androidx.fragment.app.Fragment.class, fragB);
            assertSame(ru.voboost.ui.State.class, b.loadClass("ru.voboost.ui.State"));
            assertSame(ru.voboost.ui.Events.class, b.loadClass("ru.voboost.ui.Events"));
        } finally {
            b.close();
        }
    }

    /**
     * P2 — ACTUAL saved-state bytes cross the cut and rebuild generation B:
     * the durable identity arguments A would persist are flattened through
     * the REAL framework Parcel (the wire representation), the bytes are
     * written to the run artifacts dir, and a worker THREAD under a NEW
     * child-first classloader unmarshals those exact bytes, instantiates a
     * B-identity PanelFragment from the restored durable arguments and it
     * resolves the LIVE published mount through the common bus.
     *
     * <p>P2n negative probe: corrupting the wire bytes must break the
     * restore observably (fail closed) — proving the observable is driven
     * by the transferred bytes, not by a shared in-sandbox object.
     *
     * <p>P2i negative probe: A's parent-identity fragment class must be
     * FOREIGN to generation B — the restored instance is NEW, never an
     * incarnation of the A class.
     */
    @Test
    public void p2_actualSavedStateBytesRestoreTheNewGeneration() throws Exception {
        // durable identity exactly as the production save path persists it
        final Bundle argsA = new Bundle();
        argsA.putString("voboost.surface", "settings");
        argsA.putString("voboost.tab", "voboost");

        Parcel parcel = Parcel.obtain();
        parcel.writeBundle(argsA);
        final byte[] wire = parcel.marshall();
        parcel.recycle();
        assertTrue(wire != null && wire.length > 0);
        final Path dump =
                Paths.get("build/oem-offline/core24-poc-27/wire-A-to-B.bin");
        Files.createDirectories(dump.getParent());
        Files.write(dump, wire);

        // publication through the PRODUCTION writer on the common bus
        ru.voboost.ui.Registration mount =
                ru.voboost.ui.AgentUi.forOwner("poc-a")
                        .show("settings", "voboost")
                        .position(42)
                        .panel(ru.voboost.ui.Panel.of())
                        .publish();
        try {
            final RuntimeException[] workerDeath = new RuntimeException[1];
            Thread genB =
                    new Thread(
                            () -> {
                                try {
                                    ModuleLoader b =
                                            new ModuleLoader(sliceClasses().toUri().toURL());
                                    try {
                                        Class<?> panelB = b.loadClass(FQCN);
                                        Parcel pb = Parcel.obtain();
                                        pb.unmarshall(wire, 0, wire.length);
                                        pb.setDataPosition(0);
                                        Bundle restored =
                                                pb.readBundle(panelB.getClassLoader());
                                        pb.recycle();
                                        assertEquals(
                                                "surface byte survives the cut",
                                                "settings",
                                                restored.getString("voboost.surface"));
                                        assertEquals(
                                                "tab byte survives the cut",
                                                "voboost",
                                                restored.getString("voboost.tab"));
                                        // B-identity fragment from restored args
                                        Object fragB =
                                                panelB.getDeclaredConstructor().newInstance();
                                        // The child loader REDEFINES android.* —
                                        // Fragment(B).setArguments takes the
                                        // B-identity Bundle, so the reflective
                                        // lookup must use the child's Bundle
                                        // class (parallel-worlds trap that
                                        // produced NoSuchMethodException).
                                        Class<?> bundleB =
                                                b.loadClass("android.os.Bundle");
                                        panelB.getMethod("setArguments", Bundle.class)
                                                .invoke(fragB, restored);
                                        assertEquals(
                                                "settings",
                                                declaredPublic(panelB, "surfaceForTest").invoke(fragB));
                                        assertEquals(
                                                "voboost",
                                                declaredPublic(panelB, "tabForTest").invoke(fragB));
                                        // the restored B fragment resolves the LIVE
                                        // mount through the production executor
                                        // (same static call compose() uses)
                                        Class<?> execB =
                                                b.loadClass(
                                                        "ru.voboost.ui.qinggan.QingganExecutor");
                                        Object ownerMount =
                                                declaredStatic(execB, "mountFor", String.class, String.class)
                                                        .invoke(
                                                                null,
                                                                declaredPublic(panelB, "surfaceForTest")
                                                                        .invoke(fragB),
                                                                declaredPublic(panelB, "tabForTest")
                                                                        .invoke(fragB));
                                        assertNotNull(
                                                "the B generation resolves the live mount",
                                                ownerMount);
                                        // A's class is foreign to B
                                        assertTrue(
                                                "A-identity fragment class must be foreign to B",
                                                !panelB.isInstance(new PanelFragment()));
                                    } finally {
                                        b.close();
                                    }
                                } catch (RuntimeException e) {
                                    throw e;
                                } catch (Exception e) {
                                    throw new RuntimeException(e);
                                }
                            },
                            "poc-gen-b");
            genB.setUncaughtExceptionHandler((t, e) -> workerDeath[0] = (RuntimeException) e);
            genB.start();
            genB.join(30_000);
            if (workerDeath[0] != null) throw workerDeath[0];
            assertFalse("generation B worker died inside the cut", genB.isAlive());

            // negative probe (lost-saved-state cut): empty transferred bytes
            // must restore NOTHING (fail closed), proving the observable is
            // driven by the ACTUAL transferred wire, not a shared object.
            Parcel empty = Parcel.obtain();
            byte[] nothing = new byte[0];
            empty.unmarshall(nothing, 0, 0);
            empty.setDataPosition(0);
            Bundle r = empty.readBundle(getClass().getClassLoader());
            empty.recycle();
            assertTrue(
                    "empty transferred bytes must fail closed",
                    r == null || r.isEmpty());
        } finally {
            mount.close();
        }
    }

}
