package com.qinggan.app.setting.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;

import androidx.fragment.app.Fragment;

import com.pateo.material.widgets.QGRadioGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Pins the exact members consumed by the fail-closed settings agent profile. */
@RunWith(RobolectricTestRunner.class)
public class SettingsRootMenuContractTest {
    @Test
    public void exactNavigationDescriptorsAndModifiersArePresent() throws Exception {
        Method onCreate = MainActivity.class.getDeclaredMethod("onCreate", Bundle.class);
        Method change = MainActivity.class.getMethod("changeOrCreateFragment", String.class);
        Method create = MainActivity.class.getMethod("createFragmentByTag", String.class);
        Method updateTheme = MainActivity.class.getMethod("updateTheme");

        assertTrue(Modifier.isProtected(onCreate.getModifiers()));
        assertEquals(Void.TYPE, change.getReturnType());
        assertEquals(Fragment.class, create.getReturnType());
        assertTrue(Modifier.isPublic(create.getModifiers()));
        assertTrue(!Modifier.isStatic(create.getModifiers()));
        assertEquals(Void.TYPE, updateTheme.getReturnType());
        assertField("radioGroup", QGRadioGroup.class, true);
        assertField("leftMenuScroll", ScrollView.class, true);
        assertField("rightContentView", LinearLayout.class, true);
        for (String name : stockButtonFields()) assertField(name, RadioButton.class, true);
        assertField("MAIN_NAV_IDS", String[].class, false);
        assertField("MAIN_BTNS", List.class, false);
    }

    @Test
    public void exactEightVoiceNavigationPairsMatchTheFactoryRootMenuOrder() throws Exception {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        Field navIdsField = MainActivity.class.getDeclaredField("MAIN_NAV_IDS");
        navIdsField.setAccessible(true);
        String[] navIds = (String[]) navIdsField.get(activity);
        Field buttonsField = MainActivity.class.getDeclaredField("MAIN_BTNS");
        buttonsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<RadioButton> buttons = (List<RadioButton>) buttonsField.get(activity);

        String[] expectedNavIds = {
            "nav_to_WiFi",
            "nav_to_display",
            "nav_to_drive_voice",
            "nav_to_sound_effect",
            "nav_to_remind",
            "nav_to_device",
            "nav_to_menu_privacy_text",
            "nav_to_system"
        };
        assertEquals(expectedNavIds.length, navIds.length);
        assertEquals(expectedNavIds.length, buttons.size());
        String[] fields = stockButtonFields();
        for (int index = 0; index < expectedNavIds.length; index++) {
            assertEquals(expectedNavIds[index], navIds[index]);
            Field buttonField = MainActivity.class.getDeclaredField(fields[index]);
            buttonField.setAccessible(true);
            assertSame(buttonField.get(activity), buttons.get(index));
        }
    }

    private static String[] stockButtonFields() {
        return new String[] {
            "menu_radio_network",
            "menu_radio_display",
            "menu_radio_voice",
            "menu_radio_sound",
            "menu_radio_recommend",
            "menu_radio_vehicle",
            "menu_radio_privacy",
            "menu_radio_system"
        };
    }

    private static void assertField(String name, Class<?> type, boolean isPrivate)
            throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        assertEquals(type, field.getType());
        assertEquals(isPrivate, Modifier.isPrivate(field.getModifiers()));
    }
}
