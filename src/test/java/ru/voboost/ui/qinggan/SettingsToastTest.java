package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class SettingsToastTest {
    @Test
    void usesOemFactoryAndTargetScreen() throws Exception {
        SettingsToast.show(null, getClass().getClassLoader(), "Change not confirmed", 2);
        assertEquals("Change not confirmed", com.pateo.material.dialog.QGToast.lastText);
        assertEquals(3000L, com.pateo.material.dialog.QGToast.lastDuration);
        assertEquals(2, com.pateo.material.dialog.DelayDialog.lastScreen);
    }
}
