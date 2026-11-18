package com.qinggan.app.qgime;

import android.graphics.drawable.Drawable;
/**
 * Stage-062 (059b) DEX-verified {@code com.qinggan.app.qgime.SoftKeyToggle}
 * (artifacts-task-062/dexdump-d-SoftKeyToggle-a09.txt): a SoftKey with a
 * toggle-state chain. Member surface per the contracts and the DEX:
 * createToggleState/getToggleState/setToggleStates/getKeyLabel. State-chain
 * advance semantics are carried minimally: the toggled label/code come from
 * the CURRENT state; the chain walk itself is not claimed.
 */
public class SoftKeyToggle extends SoftKey {

    /**
     * DEX-verified {@code SoftKeyToggle$ToggleState}: the public fields
     * mKeyCode/mKeyIcon/mKeyIconPopup/mKeyLabel/mKeyType/mNextState and
     * setStateFlags(ZZ)/setStateId(I) (artifacts-task-062/
     * dexdump-d-SoftKeyToggle-ToggleState-a09.txt).
     */
    public class ToggleState {
        public int mKeyCode;
        public Drawable mKeyIcon;
        public Drawable mKeyIconPopup;
        public String mKeyLabel;
        public SoftKeyType mKeyType;
        public ToggleState mNextState;
        private boolean mEnabled;
        private int mStateId;

        public void setStateFlags(boolean enabled, boolean disableOtherToggleStates) {
            this.mEnabled = enabled;
        }

        public void setStateId(int stateId) {
            this.mStateId = stateId;
        }

        public int getStateId() {
            return mStateId;
        }

        public boolean isEnabled() {
            return mEnabled;
        }
    }

    private ToggleState mToggleState;
    private int mToggleStateId;

    public SoftKeyToggle() {}

    public SoftKeyToggle(SoftKey other) {
        super(other);
    }

    /** Toggle-aware copy: the state chain is carried, not just the base. */
    SoftKeyToggle(SoftKeyToggle other) {
        super(other);
        if (other.mToggleState != null) {
            SoftKeyToggle.ToggleState tail = null;
            for (SoftKeyToggle.ToggleState st = other.mToggleState; st != null; st = st.mNextState) {
                SoftKeyToggle.ToggleState copy = this.new ToggleState();
                copy.mKeyCode = st.mKeyCode;
                copy.mKeyLabel = st.mKeyLabel;
                copy.mKeyIcon = st.mKeyIcon;
                copy.mKeyIconPopup = st.mKeyIconPopup;
                copy.mKeyType = st.mKeyType;
                if (tail == null) {
                    this.mToggleState = copy;
                } else {
                    tail.mNextState = copy;
                }
                tail = copy;
            }
        }
    }

    public ToggleState createToggleState() {
        ToggleState state = new ToggleState();
        if (mToggleState == null) {
            mToggleState = state;
        } else {
            ToggleState tail = mToggleState;
            while (tail.mNextState != null) {
                tail = tail.mNextState;
            }
            tail.mNextState = state;
        }
        return state;
    }

    public ToggleState getToggleState() {
        return mToggleState;
    }

    public boolean setToggleStates(ToggleState state) {
        this.mToggleState = state;
        return true;
    }

    @Override
    public String getKeyLabel() {
        if (mToggleState != null && mToggleState.mKeyLabel != null) {
            return mToggleState.mKeyLabel;
        }
        return super.getKeyLabel();
    }

    @Override
    public int getKeyCode() {
        if (mToggleState != null) {
            return mToggleState.mKeyCode;
        }
        return super.getKeyCode();
    }
}
