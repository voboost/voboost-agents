package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.ByteBuffer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** JVM capability matrix for the structural Typeface creation adapter. */
class FontCyrillicTypefaceFactoryTest {

    /** Delegates everything except the API-29 fonts.* chain, which it hides. */
    private static final class FontsStrippedLoader extends ClassLoader {
        FontsStrippedLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("android.graphics.fonts.")) {
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }
    }

    /** Hides every android.graphics creation surface. */
    private static final class GraphicsStrippedLoader extends ClassLoader {
        GraphicsStrippedLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals("android.graphics.Typeface$Builder")
                    || name.equals("android.graphics.fonts.Font$Builder")) {
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }
    }

    @Test
    void resolvePrefersTheStructuralApi29ChainOnTheBootClasspath() {
        FontCyrillicTypefaceFactory resolved =
                FontCyrillicTypefaceFactory.resolve(
                        FontCyrillicTypefaceFactory.class.getClassLoader());
        assertEquals("font-builder-api29", resolved.capability());
    }

    @Test
    void structuralCreationOnTheStubBootClasspathFailsClosedWithoutLeakingState() {
        final FontCyrillicTypefaceFactory resolved =
                FontCyrillicTypefaceFactory.resolve(
                        FontCyrillicTypefaceFactory.class.getClassLoader());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                resolved.create(new byte[] {1, 2, 3}, cacheDir());
                            }
                        });
        assertEquals("typeface-creation-failed", rejected.getMessage());
    }

    @Test
    void resolveFallsBackToTheApi28FileDescriptorChainWhenTheFontsApiIsAbsent() {
        FontCyrillicTypefaceFactory resolved =
                FontCyrillicTypefaceFactory.resolve(
                        new FontsStrippedLoader(
                                FontCyrillicTypefaceFactory.class.getClassLoader()));
        assertEquals("fd-builder-api28", resolved.capability());
    }

    @Test
    void fdBackedCreationWritesThroughTheCacheDirAndFailsClosedOnTheStubBuild() {
        final FontCyrillicTypefaceFactory resolved =
                FontCyrillicTypefaceFactory.resolve(
                        new FontsStrippedLoader(
                                FontCyrillicTypefaceFactory.class.getClassLoader()));
        File dir = cacheDir();
        File[] before = dir.listFiles();
        final int beforeCount = before == null ? 0 : before.length;
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                resolved.create(new byte[] {9, 8, 7, 6}, dir);
                            }
                        });
        assertEquals("typeface-creation-failed", rejected.getMessage());
        // The agent-owned cache file must never outlive a failed creation.
        File[] after = dir.listFiles();
        assertEquals(beforeCount, after == null ? 0 : after.length);
    }

    @Test
    void resolveRejectsAHostWithoutAnyCreationCapability() {
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        FontCyrillicTypefaceFactory.resolve(
                                new GraphicsStrippedLoader(
                                        FontCyrillicTypefaceFactory.class.getClassLoader()));
                    }
                });
    }

    @Test
    void testBuilderPairBlowsUpClosedWhenTheProvidedBuildRejectsTheBytes() throws Exception {
        final FontCyrillicTypefaceFactory pair =
                FontCyrillicTypefaceFactory.forTesting(
                        RejectingBuilder.class.getDeclaredConstructor(ByteBuffer.class),
                        RejectingBuilder.class.getDeclaredMethod("build"));
        assertNotNull(pair);
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                pair.create(new byte[] {4}, cacheDir());
                            }
                        });
        assertEquals("typeface-creation-failed", rejected.getMessage());
        assertEquals(
                "builder-rejects",
                rejected.getCause() instanceof java.lang.reflect.InvocationTargetException
                        ? rejected.getCause().getCause().getMessage()
                        : rejected.getCause().getMessage());
        assertTrue(rejected.getCause() != null);
    }

    private static File cacheDir() {
        File dir = new File("build/font-factory-fixtures");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("fixture-cache-dir-unavailable");
        }
        return dir;
    }

    private static final class RejectingBuilder {
        RejectingBuilder(ByteBuffer buffer) {}

        @SuppressWarnings("unused")
        public Object build() {
            throw new IllegalStateException("builder-rejects");
        }
    }
}
