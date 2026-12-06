package com.qinggan.app.qgime;

/**
 * Slice frame for the retained A09 CN 6.0.3 InputModeSwitcher mode state
 * (stage 031; stage 061 = report-059 step 059a): the mode constants, the
 * mode read/write surface the production keyboard-ru/keyboard-en hook chain
 * observes, and the stage-061 origin-ABI members the production selector
 * MATCH probes require before any public lifecycle positive:
 * {@link #getInstance()} (Holder idiom), {@link #getToggleStates()},
 * {@link #getTooggleStateForCnCand()}, {@link #isQwertyFirstMode()} and the
 * origin fields {@code mInputMode}/{@code mInputIcon}/{@code mToggleStateCnCand}
 * (raw oracle: the stage-061 dexdump-d-InputModeSwitcher-a09.txt, not
 * retained in this repository).
 *
 * <p>The English-mode predicates mirror the origin semantics
 * (isEnglishWithSkb/isEnglishUpperCaseWithSkb) for the dispatch frame.</p>
 */
public class InputModeSwitcher {

    // Mode constants carried verbatim from the origin (InputModeSwitcher).
    public static final int MODE_HKB_CHINESE = 16777216;
    public static final int MODE_HKB_ENGLISH = 33554432;
    public static final int MODE_SKB_CHINESE = 16842752;
    public static final int MODE_SKB_ENGLISH_FIRST = 36765696;
    public static final int MODE_SKB_ENGLISH_LOWER = 34668544;
    public static final int MODE_SKB_ENGLISH_UPPER = 35717120;
    public static final int MODE_SKB_HANDWRITE = 17235968;
    public static final int MODE_SKB_SYMBOL1_CN = 16908288;
    public static final int MODE_SKB_SYMBOL1_EN = 33685504;
    public static final int MODE_SKB_SYMBOL2_CN = 16973824;
    public static final int MODE_SKB_SYMBOL2_EN = 33751040;
    public static final int MODE_SKB_NUM = 393216;
    public static final int MODE_SKB_NUMBER = 655360;
    public static final int MODE_SKB_PHONE_NUM = 327680;
    public static final int MODE_SKB_PHONE_SYM = 2424832;
    // Stage-062/063: the HW-SYMBOL mode constants the common contract binds
    // (STATIC_CONSTANT expected values) — DEX-verified static fields.
    public static final int MODE_SKB_SYMBOL1_HW = 50462720;
    public static final int MODE_SKB_SYMBOL2_HW = 50528256;
    // Remediation 2026-10-04 (R14): the stock SMILEY/IVOKA mode constants the
    // common contract binds — DEX-verified static fields (retained
    // switchModeForUserKey 131bbc const 17039360 reaches the SMILEY branch at
    // 0076; getSkbLayout MASK_SKB_LAYOUT_SMILEY -> skb_smiley; IVOka is
    // verified through getSkbLayout MASK_SKB_LAYOUT_IVOKA and — per the
    // round-2 review — is ABSENT from the switchModeForUserKey -2 branch
    // 003f..00b2, so -2 leaves the mode untouched).
    public static final int MODE_SKB_SMILEY = 17039360;
    public static final int MODE_SKB_IVOKA = 17301504;
    public static final int MODE_UNSET = 0;

    /**
     * Exact origin ABI field (A09 DEX, artifacts-task-045
     * dex-InputModeSwitcher-fields-static.txt): InputModeSwitcher.onlyPassword:Z,
     * flags 0x0009 PUBLIC STATIC, initial false. Carried verbatim as the
     * declared ABI surface.
     */
    public static boolean onlyPassword = false;

    /**
     * Origin-ABI instance field {@code mInputMode:I}, access 0x0002 PRIVATE
     * (A09 DEX field@0a77; stage-061 oracle). The slice's initial value
     * (MODE_SKB_CHINESE) is the declared test adaptation of the origin ctor
     * reading the persisted CN input method.
     */
    private int mInputMode = MODE_SKB_CHINESE;

    /**
     * Origin-ABI instance field {@code mInputIcon:I}, access 0x0000
     * (package-private; A09 DEX, stage-061 oracle). DECLARED UNWIRED: the
     * branch-limited {@link #switchModeForUserKey} translation still returns
     * the observed post-save mode instead of the origin mInputIcon side
     * effect — the field exists so the origin ABI resolves, not to claim the
     * icon pipeline is carried.
     */
    int mInputIcon;

    /**
     * Origin-ABI toggle-state fields (A09 DEX field@0a8d/0a80, stage-061
     * oracle): the live {@link ToggleStates} object created with the
     * switcher and the CN-candidate toggle state id.
     */
    private final ToggleStates mToggleStates = new ToggleStates(this);
    private int mToggleStateCnCand;

    /**
     * Origin-ABI field {@code mImeService:Lcom/qinggan/app/qgime/QingganIME;}
     * (A09 DEX field@0b56, PRIVATE; the lifecycle contract binds it with
     * namePolicy ignore + requireUnique). The wiring (which service owns the
     * switcher) is stage-059d lifecycle work — the field exists so the
     * origin ABI resolves; it stays null on the slice singleton.
     */
    private QingganIME mImeService;

    // Origin ctor access is PRIVATE (0x0002); the slice widens it to
    // PROTECTED purely so the stage-046 test-owned ProbeSwitcher fixture can
    // subclass (declared additive deviation — no public constructor exists,
    // getInstance remains the production acquisition surface).
    protected InputModeSwitcher() {}

    /**
     * Branch-limited DEX translation of the origin static getter
     * {@code getInstance:()Lcom/qinggan/app/qgime/InputModeSwitcher;}
     * (DEX 131590, 5 insns: Holder.access$000) with the origin Holder
     * idiom (DEX 131308: Holder.&lt;clinit&gt; constructs the single
     * instance; artifacts-task-061/dexdump-d-InputModeSwitcher-Holder-a09.txt).
     * Declared deviation: the origin javac emitted a synthetic
     * {@code $1} bridge for the private ctor; nestmate compilation reaches
     * the private ctor directly — the observable (one lazily-created
     * instance) is identical.
     */
    public static InputModeSwitcher getInstance() {
        return Holder.instance;
    }

    private static final class Holder {
        private static final InputModeSwitcher instance = new InputModeSwitcher();
    }

    /** Origin read shape: the current mode observable (field mInputMode). */
    public int getInputMode() {
        return mInputMode;
    }

    /**
     * Branch-limited DEX translation of the origin member
     * {@code InputModeSwitcher.getSkbLayout:()I} (DEX 1315f4, remediation
     * 2026-10-04 R15): mask {@code mInputMode} with {@code 0xF0000} (DEX const
     * 983040) and carry exactly the QWERTY mask (0x10000 → {@code skb_qwerty};
     * retained DEX 13174e..131762) plus the mask-0 → 0 return (DEX 131690);
     * every other layout mask (symbol/num/phone/handwrite/smiley/ivoka/plate)
     * fails CLOSED — those layout pipelines are declared omissions.
     */
    public int getSkbLayout() {
        int layout = mInputMode & 0xF0000;
        if (layout == 0x10000) {
            return R.xml.skb_qwerty;
        }
        if (layout == 0) {
            return 0;
        }
        throw new UnsupportedOperationException(
                "oem-skm-entry-unsupported: getSkbLayout mask " + layout
                + " branch not carried by the branch-limited translation");
    }

    public void saveInputMode(int mode) {
        this.mInputMode = mode;
    }

    /**
     * Branch-limited DEX translation of the origin member
     * {@code isQwertyFirstMode:()Z} (DEX 131510, line 580, 10 insns):
     * {@code return mInputMode == MODE_SKB_ENGLISH_FIRST (36765696)}.
     */
    public boolean isQwertyFirstMode() {
        return mInputMode == MODE_SKB_ENGLISH_FIRST;
    }

    /**
     * Branch-limited DEX translation of the origin member
     * {@code getToggleStates:()Lcom/qinggan/app/qgime/InputModeSwitcher$ToggleStates;}
     * (DEX 1315ac, line 576, 3 insns): {@code return mToggleStates}.
     */
    public ToggleStates getToggleStates() {
        return mToggleStates;
    }

    /**
     * Branch-limited DEX translation of the origin member
     * {@code getTooggleStateForCnCand:()I} (DEX 131764, line 1024, 3 insns —
     * the doubled "oo" is the ORIGIN spelling): {@code return
     * mToggleStateCnCand}.
     */
    public int getTooggleStateForCnCand() {
        return mToggleStateCnCand;
    }

    /** Origin predicate shape: an English soft-keyboard mode is active. */
    public boolean isEnglishWithSkb() {
        return mInputMode == MODE_SKB_ENGLISH_LOWER
                || mInputMode == MODE_SKB_ENGLISH_UPPER
                || mInputMode == MODE_SKB_ENGLISH_FIRST;
    }

    /** Origin predicate shape: the English soft keyboard is in upper case. */
    public boolean isEnglishUpperCaseWithSkb() {
        return mInputMode == MODE_SKB_ENGLISH_UPPER;
    }

    /**
     * Branch-limited DEX translation of the origin member
     * {@code com.qinggan.app.qgime.InputModeSwitcher.switchModeForUserKey:(IZ)I}
     * (DEX 131b6c; the stage-045 raw dump is not retained in this repository).
     *
     * <p><b>NOT the full origin body.</b> Only the two review-verifiable
     * {@code onlyPassword == false && userKey == -2} branches are carried:
     * <ul>
     *   <li>MODE_SKB_CHINESE (16842752) start: requested
     *       MODE_SKB_ENGLISH_LOWER (34668544) — origin 0041-0044;</li>
     *   <li>MODE_SKB_SYMBOL1_CN (16908288) start: requested
     *       MODE_SKB_CHINESE (16842752) — origin 004d-0057.</li>
     * </ul>
     * A true {@link #onlyPassword} origin flag also fails CLOSED (before
     * any save dispatch, mode untouched) — the OEM password branch is
     * deliberately unsupported by this branch-limited translation.
     * Every other key/mode/flags input fails CLOSED with
     * {@link UnsupportedOperationException}; no success stubs exist for
     * unsupported branches (-7/-10, longPress, unknown start modes).
     *
     * <p><b>OMITTED ORIGIN SIDE EFFECTS (declared, not reproduced):</b>
     * saveLastCnInputMode (DEX 13267c; Settings persistence not carried by
     * the slice), prepareToggleStates(true) (never touches the mode field),
     * the {@code mInputIcon} assignment of the full saveInputMode body
     * (the field itself now exists — stage 061 — but the icon pipeline is
     * NOT carried), origin Log tracing, the ~17039360/50462720 HW-SYMBOL
     * branches and the MODE_UNSET bailouts. The origin returns
     * {@code mInputIcon}; this entry returns the post-save observed mode
     * instead — a declared deviation, never an origin-equivalent return
     * claim.
     *
     * <p>The internal save dispatches through the test-only
     * {@link InputModeSaveHookAdapter} boundary — hooked production callback
     * when an exact registration matches, the stock save otherwise. This
     * member raises ONLY the entry FQCN/signature/connectivity of the mode
     * observable — NOT the full OEM method, NOT CORE11/12, NOT a public
     * lifecycle positive.
     */
    public int switchModeForUserKey(int userKey, boolean longPress) {
        if (onlyPassword) {
            // Declared boundary of the branch-limited translation: the OEM
            // password branch is NOT carried, so a true origin flag fails
            // CLOSED here — before any native-save dispatch, mode untouched.
            // This is the adapter's stated bound, not a claim that the
            // origin password branch itself always throws.
            throw new UnsupportedOperationException(
                    "oem-skm-entry-unsupported: onlyPassword==true branch not "
                    + "carried by the branch-limited translation");
        }
        if (longPress) {
            throw new UnsupportedOperationException(
                    "oem-skm-entry-unsupported: longPress branch not carried "
                    + "by the branch-limited translation");
        }
        // Stage-064/069: the production switchModeForUserKey hook (LSPlant on
        // the device) intercepts the call BEFORE the OEM body runs, so the
        // dispatch must precede the unsupported-userKey fail-closed bound
        // (an armed production callback short-circuits the voice branch the
        // branch-limited translation does not carry). Without an armed
        // callback the stock fail-closed bounds below run unchanged.
        SwitchModeForUserKeyHookAdapter.Outcome hooked =
                SwitchModeForUserKeyHookAdapter.interceptDispatch(this, userKey, longPress);
        if (hooked.throwable != null) {
            throw new IllegalStateException(
                    "oem-skm-hook-dispatch-failed", hooked.throwable);
        }
        if (hooked.consumed && hooked.resultTouched) {
            Object r = hooked.result;
            return r instanceof Integer ? ((Integer) r).intValue() : getInputMode();
        }
        if (userKey != -2) {
            throw new UnsupportedOperationException(
                    "oem-skm-entry-unsupported: userKey " + userKey
                    + " branch not carried by the branch-limited translation");
        }
        int current = getInputMode();
        final int requested;
        if (current == MODE_SKB_CHINESE) {
            requested = MODE_SKB_ENGLISH_LOWER;
        } else if (current == MODE_SKB_SYMBOL1_CN) {
            requested = MODE_SKB_CHINESE;
        } else if (current == MODE_SKB_SMILEY) {
            // Remediation 2026-10-04 (R14): retained origin branch
            // switchModeForUserKey 0076-0079 (raw dump artifacts-task-045):
            // the language key on the stock Smiley mode requests
            // MODE_SKB_CHINESE — the same dispatch the R14 hot-start
            // normalization relies on. IVOKA and the remaining start modes
            // stay declared omissions.
            requested = MODE_SKB_CHINESE;
        } else {
            throw new UnsupportedOperationException(
                    "oem-skm-entry-unsupported: start mode " + current
                    + " branch not carried by the branch-limited translation");
        }
        // Origin 01f6/01fd: requested != mInputMode && requested != 0 ->
        // saveInputMode(requested), here through the enumerated native-save
        // boundary (hooked production callback, or the stock save).
        InputModeSaveHookAdapter.saveThroughBoundary(this, requested);
        // Declared deviation: origin returns mInputIcon (an omitted side
        // effect); the observable post-save mode is returned instead.
        return getInputMode();
    }

    /**
     * Branch-limited DEX translation of the origin inner class
     * {@code InputModeSwitcher$ToggleStates} (A09 DEX, stage-061 oracle
     * dexdump-d-InputModeSwitcher-ToggleStates-a09.txt): exactly the six
     * origin instance fields with their access flags (mKeyStates [I PUBLIC,
     * mKeyStatesNum I PUBLIC, mQwerty Z default-access, mQwertyUpperCase Z
     * default-access, mRowIdToEnable I PUBLIC, this$0 synthetic final —
     * carried implicitly by the Java inner class). Members the production
     * contracts bind are the FIELDS only; no behavior is claimed.
     */
    // Non-static inner: the origin carries the synthetic this/bin/bash outer
    // reference (stage-061 ToggleStates oracle, field #5 FINAL SYNTHETIC).
    final class ToggleStates {
        public int[] mKeyStates;
        public int mKeyStatesNum;
        boolean mQwerty;
        boolean mQwertyUpperCase;
        public int mRowIdToEnable;

        ToggleStates(InputModeSwitcher outer) {
            // The origin inner instance carries its outer via the synthetic
            // this$0 field; Java nests carry it implicitly.
        }
    }
}
