package com.qinggan.app.qgime;

/** Test-only mirror of the IME service retained by the lifecycle contract. */
public class QingganIME {
    private InputModeSwitcher imeSwitcher;
    private SkbContainer skbContainer;

    public void requestHideSelf(int flags) {}

    public void responseSoftKeyEvent(SoftKey softKey) {}

    public void resetToIdleState(boolean reset) {}

    InputModeSwitcher imeSwitcherFixture() {
        return imeSwitcher;
    }

    void imeSwitcherFixture(InputModeSwitcher switcher) {
        this.imeSwitcher = switcher;
    }
}
