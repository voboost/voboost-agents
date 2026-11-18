package com.qinggan.theme;

import java.util.ArrayList;
import java.util.List;

/**
 * review-1530 G4 lifecycle fixture application: the ime-oem DECLARED SHELL
 * shape (static getInstance acquisition) EXTENDED with the service registry
 * the production lifecycle resolution scans (the List-typed instance field
 * holding the live IME service). Compiled only into the isolated
 * keyboardLifecycleFixture classloader; never ships in a DEX.
 */
public class SkinQGApplication {
    public final List<Object> services = new ArrayList<>();

    private static SkinQGApplication sInstance;

    private SkinQGApplication() {}

    public static SkinQGApplication getInstance() {
        if (sInstance == null) {
            sInstance = new SkinQGApplication();
        }
        return sInstance;
    }

    static void resetForTest() {
        if (sInstance != null) {
            sInstance.services.clear();
            sInstance = null;
        }
    }
}
