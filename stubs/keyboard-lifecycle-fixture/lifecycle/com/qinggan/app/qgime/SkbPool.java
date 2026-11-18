package com.qinggan.app.qgime;

import android.content.Context;

import java.util.Vector;

/**
 * Source-derived slice of the retained A09 CN 6.0.3 (voyah-free-09-chinese
 * 20260106-6.0.3, APK SHA-256 b4ed93c09a9ad42d8630e9628b8ce970a81376bfdb7ab6ede26d82bd513d0a2f,
 * DEX SHA-256 e7ef2b90bf3530083ed9e39c5a7977c2ca00c2dd2d95544c9b81ec4bda4e0c02)
 * com.qinggan.app.qgime.SkbPool: lazy singleton + the two cached-keyboard
 * vectors + resetCachedSkb (clear-not-replace). Origin bodies verbatim
 * from the decompile and confirmed by the raw DEX instruction sections of
 * stage 042 (four-methods-dex-sections.txt): getInstance 14 insns @13d958
 * (sget mInstance / if-nez / new-instance / private <init> / sput / return),
 * resetCachedSkb 11 insns @13dad8 (Vector.clear on both caches), <init> 18
 * insns @13daa4 (Object.<init> + two new Vector raw Ljava/util/Vector;).
 *
 * <p>Stage 062 (059b) adds the DEX-verified
 * {@code getSkbTemplate(I, Context)} (DEX 13d994, 48 insns: linear
 * mSkbTemplates scan by getSkbTemplateId, miss + ctx != null ->
 * new XmlKeyboardLoader(ctx).loadSkbTemplate(id) -> add) and
 * {@code getSoftKeyboard(IIII, Context)} (DEX 13da04, 70 insns: linear
 * mSoftKeyboards scan by getCacheId(), hit -> setNewlyLoadedFlag(false),
 * miss -> new XmlKeyboardLoader(ctx).loadKeyboard(id, w, h) -> add).
 * The generic-type adaptation of stage 043 is superseded: the vectors now
 * carry the real sliced SkbTemplate/SoftKeyboard classes.</p>
 *
 * <p>The only other adaptation remains the generic type declaration of the
 * vectors; behavior of the retained bodies is unchanged. The
 * getSoftKeyboard cache-miss tail beyond loadKeyboard's return mirrors the
 * getSkbTemplate miss tail (add to cache, return).</p>
 */
public class SkbPool {

    private static SkbPool mInstance;

    private Vector<SkbTemplate> mSkbTemplates = new Vector<>();
    private Vector<SoftKeyboard> mSoftKeyboards = new Vector<>();

    private SkbPool() {
    }

    public static SkbPool getInstance() {
        if (mInstance == null) {
            mInstance = new SkbPool();
        }
        return mInstance;
    }

    public void resetCachedSkb() {
        this.mSoftKeyboards.clear();
        this.mSkbTemplates.clear();
    }

    /**
     * DEX 13d994: scan the template cache by id; on a miss with a context,
     * load through a fresh XmlKeyboardLoader and cache the template.
     */
    public SkbTemplate getSkbTemplate(int skbTemplateId, Context context) {
        for (int i = 0; i < mSkbTemplates.size(); i++) {
            SkbTemplate template = mSkbTemplates.get(i);
            if (template.getSkbTemplateId() == skbTemplateId) {
                return template;
            }
        }
        if (context != null) {
            XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
            SkbTemplate template = loader.loadSkbTemplate(skbTemplateId);
            if (template != null) {
                mSkbTemplates.add(template);
                return template;
            }
        }
        return null;
    }

    /**
     * DEX 13da04: scan the keyboard cache by cacheId; a hit resets the
     * newly-loaded flag to false before returning; on a miss with a
     * context, load through a fresh XmlKeyboardLoader and cache.
     */
    public SoftKeyboard getSoftKeyboard(int cacheId, int skbXmlId, int width,
            int height, Context context) {
        // Stage-064/069: the production getSoftKeyboard hook (LSPlant on the
        // device) dispatches here on the host. A short-circuited callback
        // owns the call; otherwise the branch-limited stock body below runs.
        SoftKeyPoolHookAdapter.Outcome hooked = SoftKeyPoolHookAdapter
                .interceptDispatch(this, cacheId, skbXmlId, width, height, context);
        if (hooked.throwable != null) {
            throw new IllegalStateException("oem-skb-pool-hook-dispatch-failed",
                    hooked.throwable);
        }
        if (hooked.consumed && hooked.resultTouched) {
            return hooked.result instanceof SoftKeyboard
                    ? (SoftKeyboard) hooked.result : null;
        }
        for (int i = 0; i < mSoftKeyboards.size(); i++) {
            SoftKeyboard keyboard = mSoftKeyboards.get(i);
            if (keyboard.getCacheId() == cacheId) {
                keyboard.setNewlyLoadedFlag(false);
                return keyboard;
            }
        }
        SoftKeyboard keyboard = null;
        if (context != null) {
            XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
            keyboard = loader.loadKeyboard(skbXmlId, width, height);
            if (keyboard != null) {
                keyboard.setCacheId(cacheId);
                mSoftKeyboards.add(keyboard);
            }
        }
        return keyboard;
    }
}
