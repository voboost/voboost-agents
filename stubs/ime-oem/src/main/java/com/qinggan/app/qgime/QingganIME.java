package com.qinggan.app.qgime;

import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.text.TextUtils;
import android.view.Display;
import android.view.View;

/**
 * Stage-063 (report-059 step 059c) MINIMAL face of the origin
 * {@code com.qinggan.app.qgime.QingganIME} (PUBLIC, extends
 * InputMethodService — A09 DEX, artifacts-task-052/
 * dexdump-d-QingganIME-primary.txt). Carried: the class + the five
 * selector/binding members (onCreate, requestHideSelf, resetToIdleState,
 * responseSoftKeyEvent, getCurrentDisplayId) and the mSkbContainer/mImeState
 * fields. The full origin service (414-insns responseSoftKeyEvent dispatch,
 * candidate/composing windows, decoding pipeline, themes) is NOT carried —
 * every omitted branch is a declared boundary below.
 */
public class QingganIME extends InputMethodService {

    /** Origin inner state holder (declared minimal: STATE_IDLE only). */
    static final class ImeState {
        static final ImeState STATE_IDLE = new ImeState("STATE_IDLE");
        final String name;

        private ImeState(String name) {
            this.name = name;
        }
    }

    // Origin fields (DEX field@0b6b mSkbContainer, field@0b63 mImeState,
    // and the switcher-retention field the lifecycle contract binds with
    // namePolicy ignore + required private + unique): both stage-059
    // bindings require PRIVATE non-static fields, so the access flags are
    // origin-faithful.
    private SkbContainer mSkbContainer;
    private InputModeSwitcher mInputModeSwitcher;
    private ImeState mImeState;

    /**
     * Origin onCreate exists (A09 DEX, public); the slice carries
     * super.onCreate() plus the state initialization observable only — the
     * decoding/candidate/theme pipeline of the origin body is a declared
     * omission.
     */
    @Override
    public void onCreate() {
        super.onCreate();
        mImeState = ImeState.STATE_IDLE;
    }

    /**
     * Branch-limited DEX translation of the origin
     * {@code getCurrentDisplayId:()I} (DEX 13974c region; raw dump
     * artifacts-task-062/dexdump-d-QingganIME... see also the stage-052
     * comparison): the live path returns
     * {@code mSkbContainer.getDisplay().getDisplayId()} when both the
     * container and its display are attached; otherwise the identity
     * fallback {@code TextUtils.equals(IME_SECOND_NAME, applicationId)
     * ? 1 : 0} — for this primary-identity slice the comparison is false,
     * so the fallback is 0 (the second build's semantics live in
     * {@link SecondImeIdentity}). No real Display attachment is claimed.
     */
    public int getCurrentDisplayId() {
        SkbContainer skbContainer = this.mSkbContainer;
        if (skbContainer == null || skbContainer.getDisplay() == null) {
            return TextUtils.equals(SecondImeIdentity.IME_SECOND_NAME,
                    SecondImeIdentity.PRIMARY_APPLICATION_ID) ? 1 : 0;
        }
        Display display = skbContainer.getDisplay();
        return display.getDisplayId();
    }

    /**
     * Branch-limited DEX translation of the origin
     * {@code requestHideSelf:(I)V} (DEX 13afc8, 37 insns): the Environment
     * debug log and the dismissCandidateWindow call are declared omissions;
     * the null-guarded container popup dismissal and the framework super
     * call are carried.
     */
    @Override
    public void requestHideSelf(int flags) {
        if (mSkbContainer != null && mSkbContainer.isShown()) {
            mSkbContainer.dismissPopups();
        }
        super.requestHideSelf(flags);
    }

    /**
     * Branch-limited DEX translation of the origin PRIVATE
     * {@code resetToIdleState:(Z)V} (DEX 13b0d4, 34 insns): the
     * STATE_IDLE transition is carried; the DecodingInfo/ComposingView/
     * commitResultText/candidate-window parts of the origin body are
     * declared omissions (those collaborators are not part of the slice).
     */
    private void resetToIdleState(boolean resetComposingText) {
        if (mImeState == ImeState.STATE_IDLE) {
            return;
        }
        mImeState = ImeState.STATE_IDLE;
    }

    /**
     * Branch-limited DEX translation of the origin
     * {@code responseSoftKeyEvent:(Lcom/qinggan/app/qgime/SoftKey;)V}
     * (DEX 13b128, 414 insns). Carried: the null-key guard (0004..0006,
     * verbatim) and — remediation 2026-10-04 (R15) — the user-def-key
     * language dispatch branch (008d..00a9): read the input mode, hand the
     * key to the switcher, refresh icon and idle state, and update the
     * container only when the mode actually changed. The production hook
     * consult ({@link ImeResponseSoftKeyHookAdapter}) sits in front exactly
     * like LSPlant on the device. Every other key-dispatch branch
     * (Ivoka window, isKeyCodeKey/processFunctionKeys, isUniStrKey commit,
     * the sticky-skb tail and the qwerty-first letter range) is a declared
     * omission and fails CLOSED instead of silently degrading.
     *
     * <p>Declared deviations inside the carried branch: the origin
     * {@code updateIcon(icon)} private render seam (0099..009c) is not
     * carried — the icon observable lives on the switcher's origin
     * {@code mInputIcon} field the production hook writes — and the origin
     * {@code getCurrentInputConnection} null-guard (0056..005c) sits outside
     * the carried branch (the Ivoka/uniStr commits it protects are
     * omissions).</p>
     */
    public void responseSoftKeyEvent(SoftKey softKey) {
        ImeResponseSoftKeyHookAdapter.Outcome hooked =
                ImeResponseSoftKeyHookAdapter.interceptDispatch(this, softKey);
        if (hooked.throwable != null) {
            throw new IllegalStateException(
                    "oem-ime-hook-dispatch-failed", hooked.throwable);
        }
        if (hooked.dispatched) {
            return;
        }
        responseSoftKeyEventStock(softKey);
    }

    void responseSoftKeyEventStock(SoftKey softKey) {
        if (softKey == null) {
            return;
        }
        if (!softKey.isUserDefKey()) {
            throw new UnsupportedOperationException(
                    "oem-ime-entry-unsupported: responseSoftKeyEvent dispatch not "
                            + "carried by the 059c minimal face");
        }
        if (mInputModeSwitcher == null || mSkbContainer == null) {
            throw new UnsupportedOperationException(
                    "oem-ime-entry-unsupported: keyboard surfaces not attached — the "
                            + "declared test wiring (attachKeyboardSurfaces) is required");
        }
        int beforeMode = mInputModeSwitcher.getInputMode();
        mInputModeSwitcher.switchModeForUserKey(softKey.getKeyCode(), false);
        resetToIdleState(false);
        int afterMode = mInputModeSwitcher.getInputMode();
        if (beforeMode != afterMode) {
            mSkbContainer.updateInputMode();
        }
    }

    /**
     * Declared test wiring for the slice: the origin onCreate resolves the
     * keyboard surfaces against the real service environment; the slice takes
     * them explicitly so the R15 dispatch transfer can run on the host.
     */
    public void attachKeyboardSurfaces(
            InputModeSwitcher switcher, SkbContainer container) {
        this.mInputModeSwitcher = switcher;
        this.mSkbContainer = container;
    }

    @Override
    public View onCreateInputView() {
        // Declared: the origin builds the real keyboard view hierarchy; the
        // slice returns no view (never claimed).
        return null;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
    }
}
