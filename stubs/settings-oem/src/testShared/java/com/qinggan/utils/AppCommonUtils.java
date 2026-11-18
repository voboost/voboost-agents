package com.qinggan.utils;

/**
 * Test-owned fixture stand-in for the OEM AppCommonUtils vehicle-type
 * statics (IsH56B read in a static initializer on the real app, see
 * AppCommonUtils.java:196 of the 7.3.1 decompile). The offline test JVM
 * never runs that initializer, so the fixture exposes a scriptable
 * value; APPUtils.outingSpeed() and the 56b toast branch of the
 * extracted $5 members read it exactly as the OEM sources do.
 */
public final class AppCommonUtils {

    private static volatile boolean is56B = false;

    private AppCommonUtils() {}

    /** Fixture script entry (test-only; not an OEM member). */
    public static void scriptSetIs56B(boolean value) {
        is56B = value;
    }

    /** OEM member shape (public static final boolean is56B()). */
    public static boolean is56B() {
        return is56B;
    }
}
