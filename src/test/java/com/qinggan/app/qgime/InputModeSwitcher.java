package com.qinggan.app.qgime;

/** Test-only mirror of the Qinggan IME switcher probed by the keyboard contracts. */
public class InputModeSwitcher {
    public static final int MODE_SKB_ENGLISH_LOWER = 34668544;
    public static final int MODE_SKB_ENGLISH_UPPER = 35717120;
    public static final int MODE_SKB_ENGLISH_FIRST = 36765696;
    public static final int MODE_HKB_ENGLISH = 33554432;
    public static final int MODE_SKB_SYMBOL1_EN = 33685504;
    public static final int MODE_SKB_SYMBOL2_EN = 33751040;
    public static final int MODE_SKB_NUM = 393216;
    public static final int MODE_SKB_NUMBER = 655360;
    public static final int MODE_SKB_PHONE_NUM = 327680;
    public static final int MODE_SKB_PHONE_SYM = 2424832;
    public static final int MODE_HKB_CHINESE = 16777216;
    public static final int MODE_SKB_CHINESE = 16842752;
    public static final int MODE_SKB_HANDWRITE = 17235968;
    public static final int MODE_SKB_SYMBOL1_CN = 16908288;
    public static final int MODE_SKB_SYMBOL2_CN = 16973824;
    public static final int MODE_SKB_SYMBOL1_HW = 50462720;
    public static final int MODE_SKB_SYMBOL2_HW = 50528256;
    // Remediation 2026-10-04 (R14): the blocked stock modes the common
    // contract binds (STATIC_CONSTANT expected values, DEX-verified fields).
    public static final int MODE_SKB_SMILEY = 17039360;
    public static final int MODE_SKB_IVOKA = 17301504;

    public static final class ToggleStates {}

    private static InputModeSwitcher instance;
    public static volatile boolean requireMainFirstTouch;
    public static volatile Thread firstGetterThread;

    private int mInputMode = MODE_SKB_CHINESE;
    private int mInputIcon;
    private QingganIME imeService;

    public static synchronized InputModeSwitcher getInstance() {
        if (firstGetterThread == null) {
            firstGetterThread = Thread.currentThread();
            if (requireMainFirstTouch && !"fixture-main".equals(firstGetterThread.getName())) {
                throw new ExceptionInInitializerError(
                        "OEM lazy Handler constructed without main Looper");
            }
        }
        return instance;
    }

    public static void install(InputModeSwitcher switcher) {
        instance = switcher;
    }

    public int getInputMode() {
        return mInputMode;
    }

    public void saveInputMode(int mode) {
        this.mInputMode = mode;
    }

    public int switchModeForUserKey(int code, boolean user) {
        this.mInputMode = MODE_SKB_ENGLISH_FIRST;
        return mInputMode;
    }

    public int getTooggleStateForCnCand() {
        return 957;
    }

    public ToggleStates getToggleStates() {
        return new ToggleStates();
    }

    public boolean isQwertyFirstMode() {
        return true;
    }

    QingganIME imeServiceFixture() {
        return imeService;
    }

    void imeServiceFixture(QingganIME service) {
        this.imeService = service;
    }
}
