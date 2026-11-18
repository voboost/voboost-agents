package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;
import ru.voboost.agents.AgentFixtureContractExecutor;

/**
 * review-1530 G4: LIFECYCLE-mode switcher resolution is host-provable — it
 * carries no mandatory JNI. A verbatim ime-oem slice copy WITHOUT the
 * static getInstance on InputModeSwitcher (the LIFECYCLE ABI marker;
 * compiled into the isolated keyboardLifecycleFixture source set) is
 * loaded into its own URLClassLoader; the production selector must choose
 * LIFECYCLE and the production {@code resolveInputModeSwitcher} must
 * return the live instance switcher through the real private-field read
 * and the real unique-service selection.
 *
 * <p>Fixture instantiation goes through Unsafe.allocateInstance: the
 * slice QingganIME extends the OEM InputMethodService whose android.jar
 * REFERENCE constructors throw Stub! on the host JVM; the resolution
 * under test reads fields off the live instance and must not depend on
 * any constructor side effect (the same allocation boundary every
 * Robolectric slice harness already uses).</p>
 *
 * <p>Negative paths each prove one failure: no service in the registry, a
 * null switcher field, two distinct services, and the COMMON-shaped slice
 * (the ime-oem classes WITH getInstance) that must NOT select LIFECYCLE —
 * the negative selection control. No real OEM members are changed for
 * coverage; the fixture never ships in any DEX.</p>
 */
class KeyboardLifecycleSwitcherResolutionTest {

    private static ClassLoader lifecycleLoader;
    private static ClassLoader commonLoader;
    private static AgentFixtureContractExecutor lifecycleExecutor;
    private static AgentFixtureContractExecutor commonExecutor;

    @BeforeAll
    static void loadFixtureSlices() throws Exception {
        // review-1948 H2: the compiled class dirs arrive from Gradle as
        // system properties (task-output dependencies of :test), so a clean
        // build compiles both producers before this class loads and the test
        // no longer guesses the layout.
        lifecycleLoader = sliceLoader(fixtureDir("keyboardLifecycleFixture.classes"));
        commonLoader = sliceLoader(fixtureDir("keyboardCommonSlice.classes"));
        lifecycleExecutor =
                new AgentFixtureContractExecutor("com.qinggan.app.qgime", lifecycleLoader);
        commonExecutor = new AgentFixtureContractExecutor("com.qinggan.app.qgime", commonLoader);
    }

    /**
     * Resolves one producer's output dir from the Gradle-injected system
     * property (see the root build.gradle.kts review-1948 H2 wiring). The
     * property is always set under ./gradlew :test; a bare `java -jar` harness
     * run without Gradle fails fast here instead of silently picking up a
     * stale pre-built directory.
     */
    private static File fixtureDir(String propertySuffix) {
        String path = System.getProperty("voboost.test." + propertySuffix);
        assertTrue(
                path != null && !path.isEmpty(),
                "the fixture classes dir must be injected by Gradle"
                        + " (system property voboost.test."
                        + propertySuffix
                        + "); run ./gradlew :test");
        File dir = new File(path);
        assertTrue(
                dir.isDirectory(),
                "the fixture classes must be compiled by the declared producer task first: "
                        + path);
        return dir;
    }

    /**
     * Parent-last loader over one fixture slice: com.qinggan classes
     * resolve inside the slice; everything else delegates to the test
     * loader — the same isolation idiom as the forced-ev OEM slice.
     */
    private static ClassLoader sliceLoader(File dir) throws Exception {
        return new URLClassLoader(
                new URL[] {dir.toURI().toURL()},
                KeyboardLifecycleSwitcherResolutionTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve)
                    throws ClassNotFoundException {
                if (name.startsWith("com.qinggan.")) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) loaded = findClass(name);
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };
    }

    // ------------------------------------------------------------------
    // Production-driven positives and negatives
    // ------------------------------------------------------------------

    @Test
    void theProductionSelectorPicksLifecycleAndResolvesTheLiveInstanceSwitcher() throws Exception {
        resetApplication();
        Object switcher = newInputModeSwitcher();
        Object ime = newQingganIme(switcher);
        registry().add(ime);

        AgentContractSelection selection = selectLifecycle();
        assertTrue(
                selection.isSelected(),
                "LIFECYCLE must be selected: " + selection.status() + ":" + selection.reason());
        assertEquals(KeyboardContractRuntime.LIFECYCLE, selection.selectedId());
        KeyboardContractRuntime.Selected selected =
                KeyboardContractRuntime.selected(selection.bind(lifecycleExecutor));
        assertSame(
                switcher,
                KeyboardContractRuntime.resolveInputModeSwitcher(selected),
                "the production lifecycle resolution must return the live instance switcher");
        selected.close();
    }

    @Test
    void noServiceInRegistryIsNotReady() throws Exception {
        resetApplication();
        KeyboardContractRuntime.Selected selected = selectedOnLifecycle();
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class, resolution(selected));
    }

    @Test
    void aNullSwitcherFieldIsNotReady() throws Exception {
        resetApplication();
        Object ime = newQingganIme(null);
        registry().add(ime);
        KeyboardContractRuntime.Selected selected = selectedOnLifecycle();
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class, resolution(selected));
    }

    @Test
    void twoDistinctServicesAreRejectedAsAmbiguous() throws Exception {
        resetApplication();
        registry().add(newQingganIme(newInputModeSwitcher()));
        registry().add(newQingganIme(newInputModeSwitcher()));
        KeyboardContractRuntime.Selected selected = selectedOnLifecycle();
        assertThrows(IllegalStateException.class, resolution(selected));
    }

    @Test
    void duplicateReferencesOfOneServiceStillResolveUniquely() throws Exception {
        resetApplication();
        Object ime = newQingganIme(newInputModeSwitcher());
        List<Object> liveRegistry = registry();
        liveRegistry.add(ime);
        liveRegistry.add(ime);
        KeyboardContractRuntime.Selected selected = selectedOnLifecycle();
        Class<?> imeClass = lifecycleLoader.loadClass("com.qinggan.app.qgime.QingganIME");
        Field field = imeClass.getDeclaredField("mInputModeSwitcher");
        field.setAccessible(true);
        assertSame(field.get(ime), KeyboardContractRuntime.resolveInputModeSwitcher(selected));
    }

    @Test
    void aCommonShapedSliceNeverSelectsLifecycle() {
        AgentContractSelection selection =
                new AgentContractSelector()
                        .select(
                                KeyboardContractRuntime.FEATURE,
                                commonExecutor,
                                KeyboardContracts.catalog());
        assertFalse(
                selection.isSelected()
                        && KeyboardContractRuntime.LIFECYCLE.equals(selection.selectedId()),
                "a slice WITH getInstance must not satisfy the LIFECYCLE predicate: selected="
                        + selection.selectedId());
    }

    // ------------------------------------------------------------------
    // Fixture accessors (all through the isolated slice loader)
    // ------------------------------------------------------------------

    private static Executable resolution(final KeyboardContractRuntime.Selected selected) {
        return new Executable() {
            @Override
            public void execute() throws Throwable {
                KeyboardContractRuntime.resolveInputModeSwitcher(selected);
            }
        };
    }

    private static AgentContractSelection selectLifecycle() {
        return new AgentContractSelector()
                .select(
                        KeyboardContractRuntime.FEATURE,
                        lifecycleExecutor,
                        KeyboardContracts.catalog());
    }

    private static KeyboardContractRuntime.Selected selectedOnLifecycle() {
        AgentContractSelection selection = selectLifecycle();
        assertTrue(
                selection.isSelected(),
                "the fixture must select LIFECYCLE first: "
                        + selection.status()
                        + ":"
                        + selection.reason());
        return KeyboardContractRuntime.selected(selection.bind(lifecycleExecutor));
    }

    private static Object newInputModeSwitcher() throws Exception {
        Class<?> type = lifecycleLoader.loadClass("com.qinggan.app.qgime.InputModeSwitcher");
        Constructor<?> ctor = type.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    /**
     * The slice QingganIME extends the OEM InputMethodService whose
     * android.jar reference constructor throws Stub! on the host: allocate
     * the live instance without any constructor and seed the PRIVATE
     * switcher-retention field directly — resolution reads fields, never
     * constructor side effects.
     */
    private static Object newQingganIme(Object switcher) throws Exception {
        Class<?> imeType = lifecycleLoader.loadClass("com.qinggan.app.qgime.QingganIME");
        Object ime = allocate(imeType);
        Field field = imeType.getDeclaredField("mInputModeSwitcher");
        field.setAccessible(true);
        field.set(ime, switcher);
        return ime;
    }

    private static Object allocate(Class<?> type) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field single = unsafeType.getDeclaredField("theUnsafe");
        single.setAccessible(true);
        Object unsafe = single.get(null);
        return unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type);
    }

    private static Object skinApplication() throws Exception {
        Class<?> type = lifecycleLoader.loadClass("com.qinggan.theme.SkinQGApplication");
        Method getter = type.getDeclaredMethod("getInstance");
        getter.setAccessible(true);
        return getter.invoke(null);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> registry() throws Exception {
        Object app = skinApplication();
        Field field = app.getClass().getDeclaredField("services");
        field.setAccessible(true);
        return (List<Object>) field.get(app);
    }

    /** Fixture state is a static singleton: every test starts fresh. */
    private static void resetApplication() throws Exception {
        Class<?> type = lifecycleLoader.loadClass("com.qinggan.theme.SkinQGApplication");
        Object liveRegistry = registry();
        if (liveRegistry != null) ((Collection<?>) liveRegistry).clear();
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())
                    && !field.getType().isPrimitive()
                    && type.isAssignableFrom(field.getType())) {
                field.setAccessible(true);
                field.set(null, null);
            }
        }
    }
}
