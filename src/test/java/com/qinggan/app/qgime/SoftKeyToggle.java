package com.qinggan.app.qgime;

/** Test-only mirror of the OEM language-switch/shift toggle key. */
public class SoftKeyToggle extends SoftKey {
    public static final class ToggleState {
        int mKeyCode;
        String mKeyLabel;
        android.graphics.drawable.Drawable mKeyIcon;
        android.graphics.drawable.Drawable mKeyIconPopup;
        SoftKeyType mKeyType;
        ToggleState mNextState;

        public ToggleState createFixture(int keyCode) {
            ToggleState state = new ToggleState();
            state.mKeyCode = keyCode;
            return state;
        }

        public void setStateId(int id) {}

        public void setStateFlags(boolean repeat, boolean balloon) {}
    }

    private ToggleState mToggleState;

    public ToggleState createToggleState() {
        return new ToggleState();
    }

    public ToggleState getToggleState() {
        return mToggleState;
    }

    public boolean setToggleStates(ToggleState states) {
        this.mToggleState = states;
        return true;
    }

    public String getKeyLabel() {
        return mToggleState == null ? null : mToggleState.mKeyLabel;
    }
}
