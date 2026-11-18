package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KeyboardLayoutPolicyTest {
    @Test
    void russianReplacementIsLimitedToExactQwertyXmlIds() {
        assertTrue(KeyboardLayoutPolicy.isQwerty(8, 8, null));
        assertTrue(KeyboardLayoutPolicy.isQwerty(9, 8, 9));
        assertFalse(KeyboardLayoutPolicy.isQwerty(3, 8, null));
        assertFalse(KeyboardLayoutPolicy.isQwerty(null, 8, 9));
    }

    @Test
    void cachedRussianKeyboardMustMatchBothCacheAndXmlIdentity() {
        assertTrue(
                KeyboardLayoutPolicy.isMatchingRussianCache(
                        KeyboardConstants.KEYBOARD_CACHE_ID, 8, 8));
        assertFalse(
                KeyboardLayoutPolicy.isMatchingRussianCache(
                        KeyboardConstants.KEYBOARD_CACHE_ID, 8, 3));
        assertFalse(KeyboardLayoutPolicy.isMatchingRussianCache(7, 8, 8));
    }
}
