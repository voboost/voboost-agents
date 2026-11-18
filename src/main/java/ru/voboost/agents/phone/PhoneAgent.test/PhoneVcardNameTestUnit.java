package ru.voboost.agents.phone;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PhoneVcardNameTestUnit {
    @Test
    void resolvesA11ProducerAndReadsStructuredComponents() throws Exception {
        PhoneVcardName converter = PhoneVcardName.resolve(getClass().getClassLoader());
        com.android.vcard.VCardEntry.NameData name = new com.android.vcard.VCardEntry.NameData();
        name.given = "Иван";
        name.family = "Иванов";
        assertEquals("Иван Иванов", converter.format(new com.android.vcard.VCardEntry(name)));
        name.formatted = "Авторское имя";
        assertNull(converter.format(new com.android.vcard.VCardEntry(name)));
        assertNull(converter.format(null));
    }

    @Test
    void joinsStructuredNonAsciiNamesWithoutGuessing() {
        assertEquals(
                "Иван Иванович Иванов",
                PhoneVcardName.components(
                        new String[] {null, null, "Иван", "Иванович", "Иванов", null}));
        assertEquals(
                "Dr Test van der Test Jr",
                PhoneVcardName.components(
                        new String[] {"", "Dr", "Test", "", "van der Test", "Jr"}));
    }

    @Test
    void preservesExplicitFormattedNameAndCjkPolicy() {
        assertNull(
                PhoneVcardName.components(new String[] {"FirstLast", "", "First", "", "Last", ""}));
        assertNull(PhoneVcardName.components(new String[] {null, null, "名", null, "家", null}));
        assertNull(PhoneVcardName.components(new String[] {null, null, null, null, null, null}));
    }
}
