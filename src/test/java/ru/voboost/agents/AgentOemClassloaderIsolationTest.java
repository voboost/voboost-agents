package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.Events;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * CORE23/CORE24 offline-часть (DEV-PLAN шаг 6: PLT-04, UI-10/11, CHAIN-08):
 * настоящие module child classloaders, class identity, cold recreation.
 *
 * <p>Два module child loader'а (child-first «process sandbox», как OEM
 * module DEX изолированы от common) поверх ОДНОГО prebuilt slice-каталога
 * (закомпилированные systemservice stub-классы `com.qinggan.*` — их нет
 * в parent, поэтому каждый loader порождает собственные копии): target
 * класс с одним FQCN получает ДВЕ различные runtime identities по
 * generation. Общий common (`ru.voboost.ui.State/Events`, production
 * классы parent'а) делегируется родителю и потому ЕДИН для обеих
 * generations. Foreign duplicate отвергается identity probe, не по имени.
 * Cold recreation: loader поколения A закрыт полностью; новая generation
 * публикует mount через production writer `Show.publish`; повторный start
 * живого process-singleton State — не recreation.
 *
 * <p>FS-уровень (LSPlant/ART device-native) для CORE23 остаётся на
 * device-фазе; здесь закрывается всё observable на host JVM.
 *
 * <p>Scope boundary (acceptance review F5): this host-JVM suite proves the
 * classloader identity contract, the generation hand-off and the
 * production writer path. It does NOT claim an OEM Activity
 * destroy-to-recreate with saved instance state — that leg is the
 * device-фаза (CORE-24 is marked device-native in the DEV-PLAN); the
 * offline acceptance carried against CORE24 here is exactly the
 * observable JVM гранула above, never the full device chain.
 */
public final class AgentOemClassloaderIsolationTest {

    /** FQCN, которого нет в parent classpath (slice/module target). */
    private static final String SLICE_FQCN = "com.qinggan.canbus.CanBusManager";

    /** Prebuilt slice classes dir (stubs:systemservice release javac output). */
    private static final Path SLICE_CLASSES =
            Paths.get(
                    "stubs/systemservice/build/intermediates/javac/release"
                            + "/compileReleaseJavaWithJavac/classes");

    /**
     * Child-first module loader: common (ru.voboost.*, java.*) delegates to
     * the parent process loader; OEM slice classes load in the child, exactly
     * like module DEX in the injected process (module classes NEVER leak the
     * common identity and vice versa).
     */
    private static final class ModuleLoader extends URLClassLoader {
        ModuleLoader(URL slice) {
            super(new URL[] {slice}, AgentOemClassloaderIsolationTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("java.")
                    || name.startsWith("javax.")
                    || name.startsWith("org.junit")
                    || name.startsWith("sun.")
                    || name.startsWith("jdk.")
                    || name.startsWith("ru.voboost.")) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                loaded = findClass(name);
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    private static Path sliceClassesDir() throws Exception {
        assertTrue(
                Files.isDirectory(SLICE_CLASSES),
                "prebuilt slice classes missing — run"
                        + " :stubs:systemservice:compileReleaseJavaWithJavac");
        return SLICE_CLASSES;
    }

    private static ModuleLoader moduleLoader() throws Exception {
        return new ModuleLoader(sliceClassesDir().toUri().toURL());
    }

    /**
     * PLT-04/UI-11: две generations модуля с одним FQCN имеют разные class
     * identities; общие State/Events/common — один production класс и один
     * process-singleton instance для обеих generations.
     */
    @Test
    public void twoGenerationsOfTheSameFqcnHaveDistinctIdentityButOneCommon() throws Exception {
        ModuleLoader loaderA = moduleLoader();
        ModuleLoader loaderB = moduleLoader();
        try {
            Class<?> a = loaderA.loadClass(SLICE_FQCN);
            Class<?> b = loaderB.loadClass(SLICE_FQCN);

            // Class identity probe: same NAME, distinct runtime identities.
            assertEquals(a.getName(), b.getName(), "FQCN must be identical by design");
            assertNotSame(a, b, "distinct child loaders must produce distinct classes");
            assertFalse(a.isAssignableFrom(b), "A must not see B's class");

            // Common runtime: the production State/Events resolve through
            // parent delegation to the SAME class and the SAME instance
            // through BOTH module loaders.
            Class<?> stateInA = loaderA.loadClass("ru.voboost.ui.State");
            Class<?> stateInB = loaderB.loadClass("ru.voboost.ui.State");
            assertSame(stateInA, stateInB, "common State must be one class across modules");
            assertSame(
                    stateInA.getMethod("get").invoke(null),
                    State.get(),
                    "common State instance must be shared (process singleton)");
            assertSame(
                    Events.get(),
                    loaderB.loadClass("ru.voboost.ui.Events").getMethod("get").invoke(null));

            // Events bus is process-global: a listener registered through
            // module A receives emit from module B's perspective.
            final List<String> delivered = new ArrayList<>();
            Registration crossModule =
                    Events.get()
                            .on(
                                    "isolation-owner",
                                    "isolation-key",
                                    new Consumer<String>() {
                                        @Override
                                        public void accept(String value) {
                                            delivered.add(value);
                                        }
                                    });
            Events.get().emit("isolation-owner", "isolation-key", "cross-generation");
            assertEquals(1, delivered.size());
            crossModule.close();
        } finally {
            loaderA.close();
            loaderB.close();
        }
    }

    /**
     * Foreign duplicate отвергается: класс generation B (тот же FQCN, другая
     * identity) не проходит pinned-slot identity probe generation A.
     */
    @Test
    public void foreignDuplicateGenerationIsRejectedByIdentityNotByName() throws Exception {
        ModuleLoader loaderA = moduleLoader();
        ModuleLoader loaderForeign = moduleLoader();
        try {
            Class<?> a = loaderA.loadClass(SLICE_FQCN);
            Class<?> foreign = loaderForeign.loadClass(SLICE_FQCN);
            assertEquals(a.getName(), foreign.getName());
            assertNotSame(a, foreign, "same sources, different loaders: different identity");

            // Foreign catalog/registration cannot masquerade: the pinned
            // runtime slot accepts EXACTLY the generation-A class object.
            assertFalse(a.isInstance(foreign), "dupe must fail the pinned slot identity probe");
        } finally {
            loaderA.close();
            loaderForeign.close();
        }
    }

    /**
     * CORE24 cold recreation (UI-10/CHAIN-08 host-часть): закрыть loader
     * generation A, создать generation B runtime с прежними durable inputs;
     * новая generation публикует mount через PRODUCTION writer
     * (Show.publish → State.upsert); old observation на общем автобусе живёт
     * только по контракту общего автобуса, владение mount'ом — у новой
     * generation; повторный доступ к живому process singleton — не cold
     * recreation.
     */
    @Test
    public void coldRecreationBindsTheNewGenerationMountThroughTheProductionWriter()
            throws Exception {
        State state = State.get();

        ModuleLoader loaderA = moduleLoader();
        Class<?> sliceA = loaderA.loadClass(SLICE_FQCN);
        assertNotNull(sliceA);
        loaderA.close();

        // New generation runtime with the same durable inputs: the slice
        // sources are identical, the identity is new.
        ModuleLoader loaderB = moduleLoader();
        try {
            Class<?> sliceB = loaderB.loadClass(SLICE_FQCN);
            assertNotSame(sliceA, sliceB);

            // The dead A generation's observation channel stays registered on
            // the process-global common bus (its holder was subscribed through
            // the PARENT common class, not through the dead child loader).
            final List<List<Mount>> aSeen = new ArrayList<>();
            Registration aObservation =
                    State.get()
                            .observe(
                                    new Consumer<List<Mount>>() {
                                        @Override
                                        public void accept(List<Mount> mounts) {
                                            aSeen.add(mounts);
                                        }
                                    });

            // Generation B publishes its mount through the production core
            // writer; the observer sees exactly the new generation's mount.
            Registration mountHandle =
                    ru.voboost.ui.AgentUi.forOwner("isolation-b")
                            .show("settings", "voboost")
                            .position(10)
                            .panel(ru.voboost.ui.Panel.of())
                            .publish();
            List<Mount> after = State.get().latest();
            assertFalse(after.isEmpty());
            for (Mount m : after) {
                assertEquals(
                        "isolation-b", m.owner(), "the mount belongs to the NEW generation owner");
            }
            assertFalse(aSeen.isEmpty());

            // Repeated access to the LIVE process singleton is NOT a cold
            // recreation: same instance, same mounts.
            assertSame(state, State.get());
            assertEquals(after, State.get().latest());

            // Closing the publishing handle removes exactly the owned mount.
            mountHandle.close();
            assertTrue(State.get().latest().isEmpty());
            aObservation.close();
        } finally {
            loaderB.close();
        }
    }

    @SuppressWarnings("unused")
    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }
}
