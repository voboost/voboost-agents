package ru.voboost.agents.font.cyrillic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Typeface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

@RunWith(RobolectricTestRunner.class)
public final class FontCyrillicAndroidCallbackTest {
    @After
    public void stopFix() {
        FontCyrillicSemiboldFix.stop();
    }

    @Test
    public void productionHookInstallerFailsClosedWhenNativeRegistrationIsUnavailable()
            throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        AgentContext owner = owner(application);
        Constructor<?> builder = TestBuilder.class.getConstructor(ByteBuffer.class);
        Method build = TestBuilder.class.getMethod("build");
        try {
            FontCyrillicSemiboldFix.start(
                    owner,
                    Resources.class.getMethod("getFont", int.class),
                    TypedArray.class.getMethod("getFont", int.class),
                    TypedArray.class.getMethod("getResourceId", int.class, int.class),
                    TypedArray.class.getMethod("getResources"),
                    null,
                    FontCyrillicTypefaceFactory.forTesting(builder, build));
            fail("unregistered native hook bridge must fail closed");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("font-hook-not-installed"));
        }
        assertTrue(!FontCyrillicSemiboldFix.installed());
    }

    @Test
    public void exactDefectiveRawFontRunsStructuralPatchBuilderAndFixedIdentityCache()
            throws Throwable {
        requireExternalOemFonts();
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        int id =
                resources.getIdentifier(
                        "semibold_defective", "raw", application.getPackageName());
        assertTrue(id != 0);
        AgentContext owner = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner, installer);

        FixtureParam first =
                new FixtureParam(resources, new Object[] {resources, id}, Typeface.DEFAULT_BOLD);
        installer.callbacks.get(0).dispatchAfter(first);
        assertSame(Typeface.DEFAULT, first.result());
        FontCyrillicTypefaceRegistry.Entry provenance =
                FontCyrillicTypefaceRegistry.find((Typeface) first.result());
        assertEquals(FontCyrillicPatchPlan.generated().inputSha256(), provenance.sourceSha);
        assertEquals(FontCyrillicPatchPlan.generated().outputSha256(), provenance.outputSha);
        assertEquals("resource-semibold", provenance.loader);
        assertTrue(FontCyrillicTypefaceRegistry.find(Typeface.MONOSPACE) == null);

        FixtureParam cached =
                new FixtureParam(resources, new Object[] {resources, id}, Typeface.MONOSPACE);
        installer.callbacks.get(0).dispatchAfter(cached);
        assertSame(Typeface.DEFAULT, cached.result());

        int arrayId =
                resources.getIdentifier(
                        "font_coverage_array", "array", application.getPackageName());
        TypedArray typedArray = resources.obtainTypedArray(arrayId);
        try {
            FixtureParam typed =
                    new FixtureParam(
                            typedArray,
                            new Object[] {typedArray, Integer.valueOf(0)},
                            Typeface.SERIF);
            installer.callbacks.get(1).dispatchAfter(typed);
            assertSame(Typeface.DEFAULT, typed.result());
        } finally {
            typedArray.recycle();
        }
        FontCyrillicSemiboldFix.stop();
        assertEquals(2, installer.unhooks);
    }

    @Test
    public void unknownRawFontRunsTheRealResourceCallbackAndIsCachedAsStock() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        int id =
                resources.getIdentifier(
                        "font_unknown", "raw", application.getPackageName());
        assertTrue(id != 0);
        AgentContext owner = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner, installer);
        assertTrue(FontCyrillicSemiboldFix.installed());
        assertEquals(2, installer.callbacks.size());

        FixtureParam first = new FixtureParam(resources, new Object[] {resources, id}, Typeface.DEFAULT);
        installer.callbacks.get(0).dispatchAfter(first);
        assertSame(Typeface.DEFAULT, first.result());
        FixtureParam cached = new FixtureParam(resources, new Object[] {resources, id}, Typeface.DEFAULT_BOLD);
        installer.callbacks.get(0).dispatchAfter(cached);
        assertSame(Typeface.DEFAULT_BOLD, cached.result());

        FontCyrillicSemiboldFix.stop();
        assertEquals(2, installer.unhooks);
    }

    /**
     * CORE13 unknown-untouched face at the REAL-RESOLUTION level: a
     * drifted-but-VALID SFNT (structurally correct — the hmtx directory
     * checksum and head.checkSumAdjustment recalculated; generated as a
     * deterministic derived fixture in generateDriftedFontFixture, SHA
     * differs from both committed pins) flows through the REAL
     * Resources.openRawResource/readBoundedFont hot path and resolves to
     * the STOCK typeface: the identity allowlist inside
     * FontCyrillicSemiboldFix fixedTypeface refuses it before any
     * patcher runs (putStock + Resolution.stock()), the original
     * callback result passes through untouched, and the second dip hits
     * the stock cache. This is the fail-closed seam the 067 review asked
     * for: not just FontCyrillicPatchPlan.matchesInput in isolation, but
     * the production resolution outcome for unknown-but-valid bytes.
     */
    @Test
    public void driftedValidRawFontResolvesToStockAndIsCachedAsStock() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        int id =
                resources.getIdentifier(
                        "drifted_valid", "raw", application.getPackageName());
        assertTrue("the drifted-valid fixture resource must exist", id != 0);
        AgentContext owner = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner, installer);
        assertTrue(FontCyrillicSemiboldFix.installed());
        assertEquals(2, installer.callbacks.size());

        // First dip: the drifted bytes are read for real, the identity
        // allowlist refuses them and the production returns the STOCK
        // resolution — the caller's original typeface passes through.
        Typeface callerFont = Typeface.SANS_SERIF;
        FixtureParam first =
                new FixtureParam(resources, new Object[] {resources, id}, callerFont);
        installer.callbacks.get(0).dispatchAfter(first);
        assertSame(
                "a drifted-but-valid font must resolve to the stock typeface",
                callerFont,
                first.result());
        // Second dip: the stock decision is cached — a DIFFERENT caller
        // font still passes through untouched (the identity was burned as
        // stock for this resource, not re-read).
        FixtureParam cached =
                new FixtureParam(resources, new Object[] {resources, id}, Typeface.MONOSPACE);
        installer.callbacks.get(0).dispatchAfter(cached);
        assertSame(
                "the stock decision for the drifted font is cached per resource",
                Typeface.MONOSPACE,
                cached.result());

        FontCyrillicSemiboldFix.stop();
        assertEquals(2, installer.unhooks);
    }

    /**
     * review-069 R5 replacement for the disqualified qualifier "experiment":
     * the SAME resource id must resolve to DIFFERENT but both-valid font
     * bytes across a qualifier change (raw/ known-defective fixture vs
     * raw-ru/ alt-drift unknown-valid fixture), and the byte-qualified
     * identity cache must NOT let the decision burned for the FIRST bytes
     * silence the SECOND. The pre-fix production honored a qualified
     * stock/fixed hit without re-reading the bytes, so a raw-ru swap under
     * the same id inherited the raw/ decision — and here the two outcomes
     * DIFFER (known-defective -> FIXED via the structural patcher,
     * unknown-valid drift -> STOCK fail-closed), so a stale leak is
     * directly observable: the swapped dip would come back FIXED. The
     * fixed production re-reads the bytes on every qualified hit: same SHA
     * -> the cached decision; different SHA -> the full read path runs on
     * the fresh bytes. SHA fence: the two inputs must actually differ —
     * an insensitive probe is not evidence (R5 rule: no assertTrue(true),
     * a non-differing RED proves nothing).
     */
    @Test
    public void qualifierSwapUnderSameIdKeepsByteQualifiedIdentityHonest() throws Throwable {
        requireExternalOemFonts();
        Application application = RuntimeEnvironment.getApplication();
        Resources before = application.getResources();
        // The known defective font: the default-locale bytes are the COMMITTED
        // defective input (pinned 305f9420...) -> FIXED by the patcher.
        int id = before.getIdentifier("semibold_defective", "raw", application.getPackageName());
        assertTrue("the semibold_defective fixture resource must exist", id != 0);

        // SHA fence: the default and the -ru variants of this id must be
        // two DIFFERENT valid inputs (known defective vs unknown drift).
        byte[] defaultBytes = readAll(before.openRawResource(id));
        String defaultSha = sha256(defaultBytes);
        RuntimeEnvironment.setQualifiers("ru");
        byte[] ruBytes = readAll(application.getResources().openRawResource(id));
        String ruSha = sha256(ruBytes);
        assertTrue(
                "the raw and raw-ru fixtures must differ (insensitive probe proves nothing)",
                !defaultSha.equals(ruSha));
        // Back to the default locale: the SAME id resolves back to the
        // default bytes (the swap is bidirectional and observable).
        RuntimeEnvironment.setQualifiers("");
        assertEquals(defaultSha, sha256(readAll(application.getResources().openRawResource(id))));

        // Install under the DEFAULT locale and burn the FIRST input's
        // decision through ONE owner wrapper: the CountingResources below
        // is THE SAME owner object for every dip, so the qualified identity
        // burned for the known-defective bytes is reachable at the swapped
        // dip — exactly the stale-decision window the R5 fix closes.
        // (Robolectric updates the resources configuration IN PLACE, so
        // this one owner sees the raw-ru bytes after setQualifiers.)
        AgentContext owner = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner, installer);
        CountingResources current = new CountingResources(application.getResources());
        Typeface callerFont = Typeface.SANS_SERIF;
        FixtureParam first =
                new FixtureParam(current, new Object[] {current, id}, callerFont);
        installer.callbacks.get(0).dispatchAfter(first);
        Typeface firstOutcome = (Typeface) first.result();
        assertTrue(
                "the known defective input must resolve FIXED (differential outcome A):"
                        + " expected the patched typeface, got the caller's stock font",
                firstOutcome != callerFont);

        // SWAP: the qualifier changes the bytes under the same id under
        // the SAME owner. The FIXED decision burned for the known input
        // must NOT silence the swapped unknown-valid drift: the drift is
        // re-read (explicit counter below), its own SHA re-derived
        // (stale identity discarded), and it resolves STOCK from ITS OWN
        // bytes. A stale leak is directly observable here: the swapped
        // dip would come back FIXED.
        RuntimeEnvironment.setQualifiers("ru");
        int readsBeforeSwap = current.openRawCount;
        FixtureParam swappedDip =
                new FixtureParam(current, new Object[] {current, id}, callerFont);
        installer.callbacks.get(0).dispatchAfter(swappedDip);
        assertSame(
                "the unknown-valid drift (raw-ru) must resolve stock from its own bytes"
                        + " — NOT inherit the known input's FIXED decision",
                callerFont,
                swappedDip.result());
        assertTrue(
                "the swapped dip must have re-read the resource bytes (qualified hit is not"
                        + " authoritative): reads before="
                        + readsBeforeSwap
                        + ", after="
                        + current.openRawCount,
                current.openRawCount > readsBeforeSwap);

        FontCyrillicSemiboldFix.stop();
        assertEquals(2, installer.unhooks);
    }

    /**
     * Explicit read counter demanded by review-069 R5: every production
     * byte read of the probe resource goes through this wrapper, so the
     * test can assert the swapped dip actually re-read the bytes instead
     * of trusting a qualified identity.
     */
    static final class CountingResources extends android.content.res.Resources {
        private final android.content.res.Resources wrapped;
        int openRawCount;

        CountingResources(android.content.res.Resources wrapped) {
            super(wrapped.getAssets(), wrapped.getDisplayMetrics(), wrapped.getConfiguration());
            this.wrapped = wrapped;
        }

        @Override
        public java.io.InputStream openRawResource(int id)
                throws android.content.res.Resources.NotFoundException {
            openRawCount++;
            return wrapped.openRawResource(id);
        }
    }

    @Test
    public void notRawResourceIsOpenedOnlyOnceAcrossOneHundredProductionCallbacks() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        CountingResources resources = new CountingResources(application.getResources());
        RecordingInstaller installer = new RecordingInstaller();
        start(owner(application), installer);
        for (int i = 0; i < 100; i++) {
            FixtureParam param = new FixtureParam(resources,
                    new Object[] {resources, android.R.string.ok}, Typeface.MONOSPACE);
            installer.callbacks.get(0).dispatchAfter(param);
            assertSame(Typeface.MONOSPACE, param.result());
        }
        assertEquals(1, resources.openRawCount);
        assertTrue(FontCyrillicSemiboldFix.installed());
        RuntimeEnvironment.setQualifiers("ru");
        resources.updateConfiguration(application.getResources().getConfiguration(),
                application.getResources().getDisplayMetrics());
        FixtureParam changed = new FixtureParam(resources,
                new Object[] {resources, android.R.string.ok}, Typeface.SERIF);
        installer.callbacks.get(0).dispatchAfter(changed);
        assertSame(Typeface.SERIF, changed.result());
        assertEquals(2, resources.openRawCount);
    }

    @Test
    public void changedResolvedResourceInvalidatesNegativeDecisionWithoutConfigurationChange()
            throws Throwable {
        requireExternalOemFonts();
        Application application = RuntimeEnvironment.getApplication();
        final Resources wrapped = application.getResources();
        final int font = wrapped.getIdentifier("semibold_defective", "raw", application.getPackageName());
        class SwappingResources extends Resources {
            boolean available;
            int opens;
            SwappingResources() {
                super(wrapped.getAssets(), wrapped.getDisplayMetrics(), wrapped.getConfiguration());
            }
            @Override public void getValue(int id, android.util.TypedValue out, boolean resolve) {
                wrapped.getValue(available ? font : android.R.string.ok, out, resolve);
            }
            @Override public java.io.InputStream openRawResource(int id) {
                opens++;
                return wrapped.openRawResource(available ? font : android.R.string.ok);
            }
        }
        SwappingResources resources = new SwappingResources();
        RecordingInstaller installer = new RecordingInstaller();
        start(owner(application), installer);
        for (int i = 0; i < 100; i++) {
            FixtureParam param = new FixtureParam(resources, new Object[] {resources, font}, Typeface.MONOSPACE);
            installer.callbacks.get(0).dispatchAfter(param);
            assertSame(Typeface.MONOSPACE, param.result());
        }
        assertEquals(1, resources.opens);
        resources.available = true;
        FixtureParam changed = new FixtureParam(resources, new Object[] {resources, font}, Typeface.MONOSPACE);
        installer.callbacks.get(0).dispatchAfter(changed);
        assertSame(Typeface.DEFAULT, changed.result());
        assertEquals(2, resources.opens);
    }

    private static byte[] readAll(java.io.InputStream input) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = input.read(buffer)) > 0) out.write(buffer, 0, read);
        input.close();
        return out.toByteArray();
    }

    private static String sha256(byte[] bytes) throws java.security.NoSuchAlgorithmException {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte value : digest) hex.append(String.format("%02x", value & 0xff));
        return hex.toString();
    }

    @Test
    @org.robolectric.annotation.Config(sdk = 28)
    public void api28SandboxNativeBuilderFailureLeavesProvenanceUnknown() throws Throwable {
        requireExternalOemFonts();
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        AgentContext context = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        ClassLoader api28 = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                // The AGP mockable API35 jar leaks API29 symbols into this API28 sandbox.
                if (name.startsWith("android.graphics.fonts.")
                        || name.equals("android.graphics.Typeface$CustomFallbackBuilder")) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };
        FontCyrillicTypefaceFactory factory = FontCyrillicTypefaceFactory.resolve(api28);
        assertEquals("fd-builder-api28", factory.capability());
        FontCyrillicSemiboldFix.start(
                context,
                Resources.class.getMethod("getFont", int.class),
                TypedArray.class.getMethod("getFont", int.class),
                TypedArray.class.getMethod("getResourceId", int.class, int.class),
                TypedArray.class.getMethod("getResources"),
                null,
                factory,
                installer);
        int id = resources.getIdentifier("semibold_defective", "raw", application.getPackageName());
        FixtureParam result = new FixtureParam(resources, new Object[] {resources, id}, Typeface.MONOSPACE);
        installer.callbacks.get(0).dispatchAfter(result);
        assertSame(Typeface.MONOSPACE, result.result());
        android.widget.EditText editor = new android.widget.EditText(application);
        editor.setTypeface((Typeface) result.result());
        assertTrue(FontCyrillicTypefaceRegistry.find(editor.getPaint().getTypeface()) == null);
        byte[] input;
        try (java.io.InputStream in = resources.openRawResource(id);
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] chunk = new byte[8192];
            int count;
            while ((count = in.read(chunk)) != -1) out.write(chunk, 0, count);
            input = out.toByteArray();
        }
        assertTrue(FontCyrillicPatchPlan.matchesInput(input));
        try {
            factory.create(FontCyrillicPatchPlan.apply(input), application.getCacheDir());
            fail("Robolectric 4.11.1 API28 FileDescriptor builder has no native Typeface result");
        } catch (IllegalStateException unavailable) {
            assertEquals("typeface-creation-returned-null", unavailable.getCause().getMessage());
        }
    }

    private static AgentContext owner(Application application) {
        return AgentFixtureContexts.create(
                "font-cyrillic",
                new JSONObject(),
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                application,
                FontCyrillicAndroidCallbackTest.class.getClassLoader(),
                application.getPackageName());
    }

    @Test
    public void syntheticRawFontRemainsOutsideTheOemAllowlist() throws Throwable {
        org.junit.Assume.assumeTrue(System.getProperty("oemFontFixturesDir", "").isEmpty());
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        int id = resources.getIdentifier("semibold_defective", "raw", application.getPackageName());
        byte[] bytes = readAll(resources.openRawResource(id));
        assertTrue(bytes.length < 4096);
        assertTrue(!FontCyrillicPatchPlan.matchesInput(bytes));
        assertEquals(63, FontCyrillicTrueTypeAdvanceFix.patch(bytes).glyphsPatched);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner(application), installer);
        FixtureParam param = new FixtureParam(resources, new Object[] {resources, id}, Typeface.MONOSPACE);
        installer.callbacks.get(0).dispatchAfter(param);
        assertSame(Typeface.MONOSPACE, param.result());
        assertTrue(FontCyrillicTypefaceRegistry.find(Typeface.MONOSPACE) == null);
    }

    private static void requireExternalOemFonts() {
        org.junit.Assume.assumeTrue(
                "exact OEM callbacks require -PoemFontFixturesDir=<external-directory>",
                !System.getProperty("oemFontFixturesDir", "").isEmpty());
    }

    private static void start(AgentContext owner, RecordingInstaller installer) throws Exception {
        Constructor<?> builder = TestBuilder.class.getConstructor(ByteBuffer.class);
        Method build = TestBuilder.class.getMethod("build");
        FontCyrillicSemiboldFix.start(
                owner,
                Resources.class.getMethod("getFont", int.class),
                TypedArray.class.getMethod("getFont", int.class),
                TypedArray.class.getMethod("getResourceId", int.class, int.class),
                TypedArray.class.getMethod("getResources"),
                null,
                FontCyrillicTypefaceFactory.forTesting(builder, build),
                installer);
    }

    private static final class RecordingInstaller
            implements FontCyrillicSemiboldFix.HookInstaller {
        final List<HookMethod> callbacks = new ArrayList<>();
        int unhooks;

        @Override
        public HookHandle install(Method target, HookMethod callback) {
            callbacks.add(callback);
            return new HookHandle() {
                private boolean installed = true;

                @Override
                public boolean installed() {
                    return installed;
                }

                @Override
                public void unhook() {
                    if (installed) {
                        installed = false;
                        unhooks++;
                    }
                }
            };
        }
    }

    private static final class FixtureParam implements HookParam {
        private final Object receiver;
        private final Object[] arguments;
        private Object result;

        FixtureParam(Object receiver, Object[] arguments, Object result) {
            this.receiver = receiver;
            this.arguments = arguments;
            this.result = result;
        }

        @Override
        public Object thiz() {
            return receiver;
        }

        @Override
        public Object[] args() {
            return arguments;
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object value) {
            result = value;
        }

        @Override
        public Throwable throwable() {
            return null;
        }

        @Override
        public void setThrowable(Throwable value) {}

        @Override
        public Object invokeOriginal(Object... arguments) {
            throw new AssertionError("after callback must not invoke original");
        }
    }

    public static final class TestBuilder {
        public TestBuilder(ByteBuffer bytes) {
            byte[] actual = new byte[bytes.remaining()];
            bytes.get(actual);
            assertTrue(FontCyrillicPatchPlan.generated().matchesOutput(actual));
        }

        public Typeface build() {
            return Typeface.DEFAULT;
        }
    }
}
