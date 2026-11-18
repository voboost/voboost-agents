package com.qinggan.app.qgime;

/**
 * Stage-053 test-owned identity carrier for the A09 second IME
 * (QGIME-second-signed, package com.qinggan.app.qgime.second, full APK
 * SHA-256 cd7c1dd6ae6fa9c28b1dbab674968e3b959c89a10270363c698d63ad37cdfaa6),
 * reused from stage 056 for the A11 CN and A11 RU generations: the identity
 * strings below and the fallback mechanism were re-verified on the A11
 * binaries (stages 054/055/056; the A11 primary/second dex pairs differ in
 * exactly the same three points, and the A11 CN primary's
 * EnglishInputProcessor is semantically identical to the A09 one).
 *
 * NOT an origin class: this FQCN does not exist in any of the origin DEX
 * generations. It is a declared test adaptation point in the same sense as
 * {@link ImeHookAdapter} — a carrier for DEX-evidenced constants and the
 * ONLY code difference between the primary and second APK builds, per the
 * stage-052/054 airtight normalized {@code dexdump -d} diffs over all
 * classes (stubs/oem-evidence/ime/task-052/dexdump-d-normalized.diff,
 * stubs/oem-evidence/ime/task-054/dexdump-d-normalized.diff,
 * artifacts-task-055/dexdump-d-normalized-{rc71,rc1}.diff): the two
 * BuildConfig string constants below and the QingganIME.getCurrentDisplayId
 * fallback branch. Everything else — all classes, all members, all
 * resources, all skb layouts — is byte-identical (CRC32) within each
 * retained APK pair.
 *
 * Manifest facts (binary aapt2 xmltree, both APKs): sharedUserId
 * android.uid.system; no android:process anywhere, so each package runs in
 * its own process named after the package (two processes, one system UID);
 * minSdk 26, targetSdk 28.
 */
public final class SecondImeIdentity {

    /** BuildConfig.APPLICATION_ID of the primary build (dex string@72cf). */
    public static final String PRIMARY_APPLICATION_ID = "com.qinggan.app.qgime";

    /** BuildConfig.APPLICATION_ID of the second build (second dex). */
    public static final String SECOND_APPLICATION_ID = "com.qinggan.app.qgime.second";

    /**
     * SceenLiftConstants.IME_SECOND_NAME — the IDENTIFYING constant of the
     * second build, present with the same value in BOTH DEX pools; the
     * identity discriminator is the comparison against each build's own
     * APPLICATION_ID, not this constant.
     */
    public static final String IME_SECOND_NAME = "com.qinggan.app.qgime.second";

    /** BuildConfig.BUILD_TYPE of the primary build. */
    public static final String PRIMARY_BUILD_TYPE = "release";

    /** BuildConfig.BUILD_TYPE of the second build (its own build-type name). */
    public static final String SECOND_BUILD_TYPE = "second";

    private SecondImeIdentity() {}

    /**
     * Branch-limited translation of the only code difference between the two
     * A09 APKs: the QingganIME.getCurrentDisplayId:()I fallback branch
     * (source lines 3689/3690/3692),
     * {@code TextUtils.equals(IME_SECOND_NAME, applicationId) ? 1 : 0}.
     * Primary dex compiles it as two DIFFERENT string constants
     * (string@72d1 "com.qinggan.app.qgime.second" vs string@72cf
     * "com.qinggan.app.qgime") -> false -> display id 0; the second dex's
     * constants are equal, dx dedupes them into
     * {@code invoke-static {v0, v0}} -> true -> display id 1 (which is also
     * why that dex method shrinks 35 -> 33 code units and 3 -> 2 registers).
     *
     * The LIVE path ({@code mSkbContainer.getDisplay().getDisplayId()}) is
     * NOT carried by this slice and stays unproven — this carrier owns the
     * fallback branch only.
     */
    public static int fallbackDisplayId(String applicationId) {
        return android.text.TextUtils.equals(IME_SECOND_NAME, applicationId) ? 1 : 0;
    }
}
