package com.qinggan.theme;

import java.util.ArrayList;
import java.util.List;

/** Test-only mirror of the OEM skin application hosting live IME services. */
public class SkinQGApplication {
    private static SkinQGApplication instance;

    private final java.util.List<QingganServiceHolder> services =
            new ArrayList<QingganServiceHolder>();

    public static SkinQGApplication getInstance() {
        return instance;
    }

    public static void install(SkinQGApplication application) {
        instance = application;
    }

    public List<QingganServiceHolder> servicesFixture() {
        return services;
    }

    /** A list-typed field so the lifecycle selector walk finds the service. */
    public static final class QingganServiceHolder {
        public final List<com.qinggan.app.qgime.QingganIME> imes =
                new ArrayList<com.qinggan.app.qgime.QingganIME>();

        public List<com.qinggan.app.qgime.QingganIME> imesFixture() {
            return imes;
        }
    }
}
