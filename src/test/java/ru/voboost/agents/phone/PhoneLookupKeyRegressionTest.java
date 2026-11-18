package ru.voboost.agents.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Regression tests for {@link PhoneLookup#key(String)}: presentation-only ASCII parentheses
 * and all Unicode whitespace (including NBSP U+00A0) must be stripped from the comparison
 * key, while +86/bare86 behavior, displayed/dialed numbers and non-separator characters
 * (letters, dial extensions) stay untouched.
 */
class PhoneLookupKeyRegressionTest {
    @Test
    void canonicalizesFullParenthesizedAndNbspSevenNumbers() {
        assertEquals("79123456789", PhoneLookup.key("+7 (912) 345-67-89"));
        assertEquals("79123456789", PhoneLookup.key("+7\u00A0912\u00A0345\u00A067\u00A089"));
        assertEquals("79123456789", PhoneLookup.key("+7\u00A0(912)\u00A0345-67-89"));
        assertEquals("79123456789", PhoneLookup.key("+79123456789"));
        assertEquals("79123456789", PhoneLookup.key("79123456789"));
        assertEquals(
                PhoneLookup.key("+79123456789"),
                PhoneLookup.key("+7 (912) 345-67-89"),
                "full Russian layout must equal canonical +7 layout");
        assertEquals(
                PhoneLookup.key("79123456789"),
                PhoneLookup.key("+7\u00A0912\u00A0345\u00A067\u00A089"),
                "NBSP layout must equal bare layout");
        assertEquals(
                PhoneLookup.key("79123456789"),
                PhoneLookup.key("+7 (912) 345-67-89"),
                "parenthesized layout must equal bare layout");
        assertEquals("12345", PhoneLookup.key("1\u00A0(2)\t3\u20284\u30005"));
    }

    @Test
    void distinctNumbersStayDistinctAndExtensionsAreNotMerged() {
        assertEquals("79123456789", PhoneLookup.key("+7 (912) 345-67-89"));
        assertEquals("79123456780", PhoneLookup.key("+7 (912) 345-67-80"));
        assertFalse(
                PhoneLookup.key("+7 (912) 345-67-89")
                        .equals(PhoneLookup.key("+7 (912) 345-67-80")));
        // Dial extensions and arbitrary letters must not be normalized into the same key.
        assertFalse(PhoneLookup.key("123;456").equals(PhoneLookup.key("123")));
        assertFalse(PhoneLookup.key("123p45").equals(PhoneLookup.key("123")));
        assertFalse(PhoneLookup.key("1-2-3").equals(PhoneLookup.key("123;456")));
        assertTrue(PhoneLookup.key("ab1").contains("ab"));
        assertEquals("ab1", PhoneLookup.key("ab1"));
    }

    @Test
    void preservesEightySixPrefixBehavior() {
        assertEquals("1234", PhoneLookup.key("+86 123-4"));
        assertEquals("1234", PhoneLookup.key("+861234"));
        assertEquals("00123", PhoneLookup.key("+86 001-23"));
        assertEquals("00123", PhoneLookup.key("+86\u00A0(001)\u00A023"));
        assertEquals("861234", PhoneLookup.key("861234"));
        assertEquals("700123", PhoneLookup.key("+7 001-23"));
        // "+86" with nothing after keeps the '+'-stripped form, as before.
        assertEquals("86", PhoneLookup.key("+86"));
    }

    @Test
    void handlesNullAndEmptyAndWhitespaceOnlyKeys() {
        assertEquals("", PhoneLookup.key(null));
        assertEquals("", PhoneLookup.key(""));
        assertEquals("", PhoneLookup.key(" "));
        assertEquals("", PhoneLookup.key("\u00A0"));
        assertEquals("", PhoneLookup.key(" ()- "));
        assertEquals("", PhoneLookup.key("+"));
        assertEquals("7", PhoneLookup.key("+7"));
        assertEquals("7", PhoneLookup.key("+ 7"));
    }
}
