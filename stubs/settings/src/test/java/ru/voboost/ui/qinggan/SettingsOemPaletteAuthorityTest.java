package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import com.qinggan.theme.SkinResourceManager;
import java.util.Properties;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Pinned real OEM palette, separate from theme dispatch/geometry tests. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public class SettingsOemPaletteAuthorityTest {
    @After public void reset() { SkinResourceManager.enabled = false; SkinResourceManager.light = false; }
    private static int color(Properties p, String theme, String role) {
        return (int) Long.parseLong(p.getProperty(theme + "." + role), 16);
    }
    @Test public void paletteAndAllSelectorStatesMatchPinnedFirmwareAuthority() throws Exception {
        Properties p = new Properties();
        try (java.io.InputStream stream = getClass().getResourceAsStream("/oem-theme-authority.properties")) {
            assertNotNull(stream);
            p.load(stream);
        }
        Context context = RuntimeEnvironment.getApplication();
        SkinResourceManager.enabled = true;
        for (boolean light : new boolean[] {false, true, false}) {
            SkinResourceManager.light = light;
            String theme = light ? "light" : "dark";
            assertEquals(color(p, theme, "theme_title"), Resource.color(context, "theme_title"));
            assertEquals(color(p, theme, "theme_80_title"), Resource.color(context, "theme_80_title"));
            // Owning factory-reset updateTheme uses scalar getColor, as Voboost does.
            assertEquals(color(p, theme, "button_text"), Resource.color(context, "btn_text_common_selector"));
            Drawable button = Resource.drawable(context, "btn_common_selector");
            for (boolean pressed : new boolean[] {false, true}) {
                for (boolean enabled : new boolean[] {false, true}) {
                    button.setState(pressed
                            ? (enabled ? new int[] {android.R.attr.state_pressed, android.R.attr.state_enabled} : new int[] {android.R.attr.state_pressed})
                            : (enabled ? new int[] {android.R.attr.state_enabled} : new int[] {}));
                    assertEquals(color(p, theme, pressed ? "button_pressed_background" : "button_background"),
                            ((ColorDrawable) button.getCurrent()).getColor());
                }
            }
            assertEquals(color(p, theme, "radio_background"), ((ColorDrawable) Resource.drawable(context, "radio_group_height_70_bg")).getColor());
            ColorStateList radio = Resource.colorStateList(context, "radio_button_text_color_selector");
            assertNotNull(radio);
            for (boolean checked : new boolean[] {false, true}) {
                for (boolean pressed : new boolean[] {false, true}) {
                    int[] state = checked
                            ? (pressed ? new int[] {android.R.attr.state_checked, android.R.attr.state_pressed} : new int[] {android.R.attr.state_checked})
                            : (pressed ? new int[] {android.R.attr.state_pressed} : new int[] {});
                    assertEquals(color(p, theme, checked ? "radio_checked" : "radio_unchecked"), radio.getColorForState(state, 0));
                }
            }
        }
    }
}
