package com.qinggan.app.vehiclebase.utils;

import com.qinggan.utils.AppCommonUtils;

/**
 * Test-owned exact A11 OEM shape (cn-720 / ru-rc1): APPUtils.outingSpeed(),
 * verbatim method-extract of APPUtils.java:425 (canonical 7.3.1 project
 * VehicleAir-b7b80ed1ff6b, identical branch in 7.2.0 = cn-720 firmware
 * occurrence, and APPUtils.java:427 in rc1 6d84928465cc).
 * A constant-threshold profile (free09 / ru-rc71) does NOT resolve this
 * class at all — its sources hardcode 40 at the $5 gate.
 */
public final class APPUtils {

    private APPUtils() {}

    /** Verbatim body: 60 km/h on the 56B platform, else 40 km/h. */
    public static int outingSpeed() {
        return AppCommonUtils.is56B() ? 60 : 40;
    }
}
