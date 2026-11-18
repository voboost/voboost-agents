package com.qinggan.app.qgime;

/** Test-only mirror of the OEM English input processor. */
public class EnglishInputProcessor {
    private int mLastKeyCode;

    public boolean processKey(
            android.view.inputmethod.InputConnection connection,
            android.view.KeyEvent event,
            boolean repeat,
            boolean balloon) {
        return true;
    }

    int lastKeyCodeFixture() {
        return mLastKeyCode;
    }
}
