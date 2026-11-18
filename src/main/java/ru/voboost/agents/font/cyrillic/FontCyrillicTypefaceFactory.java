package ru.voboost.agents.font.cyrillic;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

import android.graphics.Typeface;

/**
 * Structural Typeface creation adapter (F1). The historical
 * {@code Typeface.Builder(ByteBuffer)} constructor does not exist on this
 * framework, so creation is selected by capability, never by renaming one
 * binding:
 *
 * <ul>
 *   <li>API29+: {@code Font.Builder(direct ByteBuffer) -> FontFamily.Builder
 *       -> Typeface.CustomFallbackBuilder}. This is a different public API
 *       chain and requires a direct buffer ({@code ByteBuffer.wrap} is not
 *       direct), with the buffer retained until {@code build()} returns.
 *   <li>API28: {@code Typeface.Builder(FileDescriptor)} backed by an
 *       agent-owned private cache file that is deleted after the build.
 * </ul>
 *
 * <p>An unknown combination is rejected instead of approximated; the
 * defective-TTF checks live upstream in the semibold fix and normal/unknown
 * fonts never reach this factory.
 */
final class FontCyrillicTypefaceFactory {

    private static final String FONT_BUILDER = "android.graphics.fonts.Font$Builder";
    private static final String FONT_FAMILY_BUILDER = "android.graphics.fonts.FontFamily$Builder";
    private static final String CUSTOM_FALLBACK = "android.graphics.Typeface$CustomFallbackBuilder";
    private static final String TYPEFACE_BUILDER = "android.graphics.Typeface$Builder";

    private final String capability;
    private final Constructor<?> fontBuilderCtor;
    private final Method fontBuild;
    private final Constructor<?> fontFamilyCtor;
    private final Method fontFamilyBuild;
    private final Constructor<?> fallbackCtor;
    private final Method fallbackBuild;
    private final Constructor<?> fdBuilderCtor;
    private final Method fdBuild;

    private FontCyrillicTypefaceFactory(
            String capability,
            Constructor<?> fontBuilderCtor,
            Method fontBuild,
            Constructor<?> fontFamilyCtor,
            Method fontFamilyBuild,
            Constructor<?> fallbackCtor,
            Method fallbackBuild,
            Constructor<?> fdBuilderCtor,
            Method fdBuild) {
        this.capability = capability;
        this.fontBuilderCtor = fontBuilderCtor;
        this.fontBuild = fontBuild;
        this.fontFamilyCtor = fontFamilyCtor;
        this.fontFamilyBuild = fontFamilyBuild;
        this.fallbackCtor = fallbackCtor;
        this.fallbackBuild = fallbackBuild;
        this.fdBuilderCtor = fdBuilderCtor;
        this.fdBuild = fdBuild;
    }

    String capability() {
        return capability;
    }

    /** Resolves the strongest supported structural creation capability. */
    static FontCyrillicTypefaceFactory resolve(ClassLoader loader) {
        FontCyrillicTypefaceFactory structural = structural(loader);
        if (structural != null) return structural;
        FontCyrillicTypefaceFactory fd = fdBacked(loader);
        if (fd != null) return fd;
        throw new IllegalStateException("typeface-creation-capability-unavailable");
    }

    private static FontCyrillicTypefaceFactory structural(ClassLoader loader) {
        try {
            Class<?> fontBuilder = Class.forName(FONT_BUILDER, false, loader);
            Class<?> fontFamily = Class.forName(FONT_FAMILY_BUILDER, false, loader);
            Class<?> fallback = Class.forName(CUSTOM_FALLBACK, false, loader);
            Constructor<?> fb = fontBuilder.getConstructor(ByteBuffer.class);
            Method fBuild = fontBuilder.getMethod("build");
            Constructor<?> famCtor =
                    fontFamily.getConstructor(
                            fontBuilder.getClassLoader().loadClass("android.graphics.fonts.Font"));
            Method famBuild = fontFamily.getMethod("build");
            Class<?> fontClass = famCtor.getParameterTypes()[0];
            Constructor<?> cf =
                    fallback.getConstructor(
                            fontFamily
                                    .getClassLoader()
                                    .loadClass("android.graphics.fonts.FontFamily"));
            Method cfBuild = fallback.getMethod("build");
            if (!Typeface.class.isAssignableFrom(cfBuild.getReturnType())) return null;
            return new FontCyrillicTypefaceFactory(
                    "font-builder-api29", fb, fBuild, famCtor, famBuild, cf, cfBuild, null, null);
        } catch (Throwable unresolved) {
            return null;
        }
    }

    private static FontCyrillicTypefaceFactory fdBacked(ClassLoader loader) {
        try {
            Class<?> builder = Class.forName(TYPEFACE_BUILDER, false, loader);
            Constructor<?> ctor = builder.getConstructor(java.io.FileDescriptor.class);
            Method build = builder.getMethod("build");
            if (!Typeface.class.isAssignableFrom(build.getReturnType())) return null;
            return new FontCyrillicTypefaceFactory(
                    "fd-builder-api28", null, null, null, null, null, null, ctor, build);
        } catch (Throwable unresolved) {
            return null;
        }
    }

    /** Test seam: a factory bound to an explicitly provided builder pair. */
    static FontCyrillicTypefaceFactory forTesting(Constructor<?> ctor, Method build) {
        return new FontCyrillicTypefaceFactory(
                "test-builder", ctor, build, null, null, null, null, null, null);
    }

    /** Creates the fixed Typeface from the patched TTF bytes. */
    Typeface create(byte[] patched, File cacheDir) {
        if ("font-builder-api29".equals(capability)) {
            return createStructural(patched);
        }
        if ("fd-builder-api28".equals(capability)) {
            return createFdBacked(patched, cacheDir);
        }
        // test-builder and any unknown combination
        try {
            Object builder = fontBuilderCtor.newInstance(ByteBuffer.wrap(patched));
            return (Typeface) fontBuild.invoke(builder);
        } catch (Throwable failure) {
            throw new IllegalStateException("typeface-creation-failed", failure);
        }
    }

    private Typeface createStructural(byte[] patched) {
        ByteBuffer direct = ByteBuffer.allocateDirect(patched.length);
        direct.put(patched);
        direct.flip();
        try {
            Object font = fontBuild.invoke(fontBuilderCtor.newInstance(direct));
            Object family = fontFamilyBuild.invoke(fontFamilyCtor.newInstance(font));
            Object fallback = fallbackCtor.newInstance(family);
            Object typeface = fallbackBuild.invoke(fallback);
            if (typeface == null) {
                throw new IllegalStateException("typeface-creation-returned-null");
            }
            return (Typeface) typeface;
        } catch (Throwable failure) {
            throw new IllegalStateException("typeface-creation-failed", failure);
        }
    }

    private Typeface createFdBacked(byte[] patched, File cacheDir) {
        File backing = null;
        try {
            File dir = cacheDir != null ? cacheDir : new File(System.getProperty("java.io.tmpdir"));
            backing = File.createTempFile("voboost-font-", ".ttf", dir);
            try (FileOutputStream out = new FileOutputStream(backing)) {
                out.write(patched);
                out.getFD().sync();
            }
            Typeface created;
            try (FileInputStream in = new FileInputStream(backing)) {
                Object builder = fdBuilderCtor.newInstance(in.getFD());
                created = (Typeface) fdBuild.invoke(builder);
            }
            if (created == null) {
                throw new IllegalStateException("typeface-creation-returned-null");
            }
            return created;
        } catch (Throwable failure) {
            throw new IllegalStateException("typeface-creation-failed", failure);
        } finally {
            if (backing != null && !backing.delete()) {
                backing.deleteOnExit();
            }
        }
    }
}
