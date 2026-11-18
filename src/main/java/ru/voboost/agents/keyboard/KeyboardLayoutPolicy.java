package ru.voboost.agents.keyboard;

/** Pure guards for replacing only the OEM QWERTY keyboard and its matching cache entry. */
public final class KeyboardLayoutPolicy {
    private KeyboardLayoutPolicy() {}

    public static boolean isQwerty(
            Integer requestedXmlId, Integer qwertyXmlId, Integer optionalNoVoiceXmlId) {
        if (requestedXmlId == null) return false;
        return requestedXmlId.equals(qwertyXmlId) || requestedXmlId.equals(optionalNoVoiceXmlId);
    }

    public static boolean isMatchingRussianCache(
            Integer cacheId, Integer xmlId, int requestedXmlId) {
        return cacheId != null
                && cacheId.intValue() == KeyboardConstants.KEYBOARD_CACHE_ID
                && xmlId != null
                && xmlId.intValue() == requestedXmlId;
    }
}
