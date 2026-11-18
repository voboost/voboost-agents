package com.qinggan.theme;

/**
 * Stage-062 (059b) DECLARED SHELL for {@code com.qinggan.theme.SkinQGApplication}
 * — the selector MATCH probe requires the class + static getInstance() only
 * (per the stage-059 match-face decomposition). The skin pipeline is NOT
 * carried.
 */
public class SkinQGApplication {
    private static SkinQGApplication sInstance;

    private SkinQGApplication() {}

    public static SkinQGApplication getInstance() {
        if (sInstance == null) {
            sInstance = new SkinQGApplication();
        }
        return sInstance;
    }
}
