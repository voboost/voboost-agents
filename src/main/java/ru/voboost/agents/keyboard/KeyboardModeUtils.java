package ru.voboost.agents.keyboard;

import ru.voboost.agents.AgentDiagnostics;

/**
 * Shared IME helpers used by both keyboard agents: the exact
 * {@code SkbPool.resetCachedSkb} trigger and the English-mode test for
 * {@code saveInputMode}. Keeping these
 * out of the agent classes avoids duplication between {@link KeyboardRuAgent}
 * (the full Russian layout) and {@link KeyboardEnAgent} (the EN-lock
 * subset).
 */
public final class KeyboardModeUtils {
    private KeyboardModeUtils() {}

    /** Exact, fail-closed cache reset used by lifecycle start and stop. */
    public static void resetCachedSkbRequired(
            KeyboardOemContract.EnglishProfile profile, String agentId) {
        try {
            Object instance = profile.invoke("pool-get-instance", null);
            if (instance == null) throw new IllegalStateException("keyboard-pool-not-ready");
            profile.invoke("pool-reset-cache", instance);
            AgentDiagnostics.debug(agentId, "keyboard-cache.reset", "complete");
        } catch (Throwable failure) {
            throw cleanupFailure(failure);
        }
    }

    /** Validate the exact cache reset target and singleton before any hook side effect. */
    public static void requireCacheResetContract(KeyboardOemContract.EnglishProfile profile) {
        try {
            java.lang.reflect.Method getInstance = profile.method("pool-get-instance");
            java.lang.reflect.Method reset = profile.method("pool-reset-cache");
            if (!java.lang.reflect.Modifier.isStatic(getInstance.getModifiers())
                    || getInstance.getParameterTypes().length != 0
                    || reset.getParameterTypes().length != 0
                    || reset.getReturnType() != Void.TYPE) {
                throw new IllegalStateException("keyboard-cache-contract-mismatch");
            }
            if (profile.invoke("pool-get-instance", null) == null) {
                throw new IllegalStateException("keyboard-pool-not-ready");
            }
        } catch (Throwable failure) {
            throw cleanupFailure(failure);
        }
    }

    private static RuntimeException cleanupFailure(Throwable failure) {
        if (failure instanceof RuntimeException) return (RuntimeException) failure;
        return new IllegalStateException("keyboard-cache-reset-failed", failure);
    }

    /**
     * True iff the given mode equals one of the six English modes. Pure once
     * the mode constants are resolved.
     *
     * @param mode         the mode value being tested (may be null).
     * @param englishModes the six English-mode constants in priority order:
     *                     lower, upper, first, hkb, symbol1, symbol2.
     */
    public static boolean isEnglishMode(Object mode, Object[] englishModes) {
        if (mode == null || englishModes == null) return false;
        if (!(mode instanceof Integer)) return false;
        int value = (Integer) mode;
        for (Object englishMode : englishModes) {
            if (englishMode instanceof Integer && ((Integer) englishMode) == value) return true;
        }
        return false;
    }

    /** True when all six exact OEM English-mode constants were resolved as integers. */
    public static boolean hasCompleteEnglishModes(Object[] englishModes) {
        return hasCompleteModes(englishModes, 6);
    }

    /** Resolve English modes exclusively from handles compiled from the signed contract. */
    public static Object[] resolveEnglishModes(KeyboardOemContract.EnglishProfile profile) {
        return new Object[] {
            profile.staticValue("mode-english-lower"),
            profile.staticValue("mode-english-upper"),
            profile.staticValue("mode-english-first"),
            profile.staticValue("mode-hkb-english"),
            profile.staticValue("mode-symbol1-en"),
            profile.staticValue("mode-symbol2-en")
        };
    }

    /** True iff the mode is one of the four language-neutral numeric / phone layouts. */
    public static boolean isLanguageNeutralMode(Object mode, Object[] languageNeutralModes) {
        return containsInteger(mode, languageNeutralModes);
    }

    /** True iff the mode is an exact Chinese text, symbol, or handwriting layout. */
    public static boolean isChineseLanguageMode(Object mode, Object[] chineseLanguageModes) {
        return containsInteger(mode, chineseLanguageModes);
    }

    /** True when all four exact language-neutral OEM constants were resolved. */
    public static boolean hasCompleteLanguageNeutralModes(Object[] languageNeutralModes) {
        return hasCompleteModes(languageNeutralModes, 4);
    }

    /** True when all seven exact Chinese language-mode OEM constants were resolved. */
    public static boolean hasCompleteChineseLanguageModes(Object[] chineseLanguageModes) {
        return hasCompleteModes(chineseLanguageModes, 7);
    }

    /** Resolve numeric and phone modes whose language must remain unchanged by the agents. */
    public static Object[] resolveLanguageNeutralModes(KeyboardOemContract.EnglishProfile profile) {
        return new Object[] {
            profile.staticValue("mode-num"),
            profile.staticValue("mode-number"),
            profile.staticValue("mode-phone-num"),
            profile.staticValue("mode-phone-symbol")
        };
    }

    /** Resolve exact Chinese text, symbol, and handwriting modes from the OEM switcher. */
    public static Object[] resolveChineseLanguageModes(KeyboardOemContract.EnglishProfile profile) {
        return new Object[] {
            profile.staticValue("mode-hkb-chinese"),
            profile.staticValue("mode-chinese"),
            profile.staticValue("mode-handwrite"),
            profile.staticValue("mode-symbol1-cn"),
            profile.staticValue("mode-symbol2-cn"),
            profile.staticValue("mode-symbol1-hw"),
            profile.staticValue("mode-symbol2-hw")
        };
    }

    /**
     * True iff the mode is one of the stock entertainment modes the agents
     * block explicitly (remediation 2026-10-04 R14). Leaving MODE_SKB_SMILEY
     * preserved let a hot start restore a mode whose {@code getSkbLayout}
     * resolves to {@code skb_smiley}, so the language key flipped the internal
     * layout to RU while the stock guard kept serving the stock Smiley object
     * and the Russian keyboard never built. The modes are now coerced to
     * English-first exactly like the Chinese language modes, matching the
     * working reference script that converts every non-English saved mode.
     * The numeric / phone language-neutral modes stay allowed.
     */
    public static boolean isBlockedStockMode(Object mode, Object[] blockedStockModes) {
        return containsInteger(mode, blockedStockModes);
    }

    /** True when both exact blocked stock-mode OEM constants were resolved. */
    public static boolean hasCompleteBlockedStockModes(Object[] blockedStockModes) {
        return hasCompleteModes(blockedStockModes, 2);
    }

    /** Resolve the exact stock modes the agents block: Smiley and IVOka. */
    public static Object[] resolveBlockedStockModes(KeyboardOemContract.EnglishProfile profile) {
        return new Object[] {profile.staticValue("mode-smiley"), profile.staticValue("mode-ivoka")};
    }

    private static boolean containsInteger(Object mode, Object[] modes) {
        if (!(mode instanceof Integer) || modes == null) return false;
        int value = ((Integer) mode).intValue();
        for (Object candidate : modes) {
            if (candidate instanceof Integer && ((Integer) candidate).intValue() == value) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCompleteModes(Object[] modes, int expectedCount) {
        if (modes == null || modes.length != expectedCount) return false;
        for (Object mode : modes) {
            if (!(mode instanceof Integer)) return false;
        }
        return true;
    }
}
