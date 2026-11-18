package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.widget.Button;
import com.qinggan.theme.SkinResourceManager;
import java.lang.reflect.Field;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Lang;

/** State preservation and recursive skin rebinding through the production Settings button. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public final class SettingsSelectorThemeTest {
    private Field instance;
    private Object previous;
    private Skin skin;
    private com.qinggan.QGMskin.manager.loader.QGMSkinManager qgm;
    private android.content.Context previousContext;
    private android.content.res.Resources previousResources;
    private String previousPackage;
    private boolean previousDefault;

    public static final class Skin extends SkinResourceManager {
        boolean light;

        @Override
        public int getColor(int id) {
            return light ? 0xff2d3442 : 0xffffffff;
        }

        @Override
        public ColorStateList convertToColorStateList(Resources resources, int id) {
            ColorStateList original = resources.getColorStateList(id);
            if (!light) return original;
            return new ColorStateList(
                    new int[][] {{android.R.attr.state_pressed}, {}},
                    new int[] {0x802d3442, 0xff2d3442});
        }
    }

    @Before
    public void installSkin() throws Exception {
        instance = SkinResourceManager.class.getDeclaredField("instance");
        instance.setAccessible(true);
        previous = instance.get(null);
        qgm = com.qinggan.QGMskin.manager.loader.QGMSkinManager.getInstance();
        previousContext = qgm.context;
        previousResources = qgm.mResources;
        previousPackage = qgm.skinPackageName;
        previousDefault = qgm.defaultSkin;
        qgm.context = RuntimeEnvironment.getApplication();
        qgm.defaultSkin = true;
        qgm.mResources = null;
        skin = new Skin();
        instance.set(null, skin);
    }

    @After
    public void restoreSkin() throws Exception {
        instance.set(null, previous);
        qgm.context = previousContext;
        qgm.mResources = previousResources;
        qgm.skinPackageName = previousPackage;
        qgm.defaultSkin = previousDefault;
    }

    @Test
    public void colorTypedSelectorRetainsPressedState() {
        ColorStateList states = Resource.colorStateList(
                RuntimeEnvironment.getApplication(), "btn_text_common_selector");
        assertTrue(states.isStateful());
        assertEquals(0x80ffffff,
                states.getColorForState(new int[] {android.R.attr.state_pressed}, 0));
        assertEquals(0xffffffff, states.getDefaultColor());
    }

    @Test
    public void composedButtonRetainsPressedState() {
        Button button = button();
        assertTrue(button.getTextColors().isStateful());
        button.setPressed(true);
        assertEquals(0x80ffffff, button.getCurrentTextColor());
        button.setPressed(false);
        assertEquals(0xffffffff, button.getCurrentTextColor());
    }

    @Test
    public void recursiveThemePassRebindsSelectorOnExistingButton() {
        Button button = button();
        android.widget.LinearLayout root =
                new android.widget.LinearLayout(RuntimeEnvironment.getApplication());
        root.addView(button);
        setLight(true);
        Theme.apply(root);
        assertEquals(0xff2d3442, button.getCurrentTextColor());
        button.setPressed(true);
        assertEquals(0xff2d3442, button.getCurrentTextColor());
        setLight(false);
        Theme.apply(root);
        assertEquals(0x80ffffff, button.getCurrentTextColor());
        button.setPressed(false);
        assertEquals(0xffffffff, button.getCurrentTextColor());
    }

    @Test
    public void radioSelectorKeepsCheckedUncheckedAndDisabledStates() {
        android.widget.RadioButton option =
                new android.widget.RadioButton(RuntimeEnvironment.getApplication());
        Theme.skinTextStates(option, "radio_button_text_color_selector");
        option.setChecked(true);
        assertEquals(0xffffffff, option.getCurrentTextColor());
        option.setChecked(false);
        assertEquals(0xffcacaca, option.getCurrentTextColor());
        option.setEnabled(false);
        assertEquals(0xffcacaca, option.getCurrentTextColor());
        option.setChecked(true);
        assertEquals(0xffffffff, option.getCurrentTextColor());
        option.setEnabled(true);
        assertEquals(0xffffffff, option.getCurrentTextColor());
    }

    @Test
    public void colorOnlyLightAliasKeepsEffectiveColorAndDisabledState() {
        setLight(true);
        android.content.Context context = RuntimeEnvironment.getApplication();
        int id = Resource.id(context, "color", "btn_text_common_selector");
        assertEquals(0, qgm.mResources.getIdentifier(
                "btn_text_common_selector", "drawable", context.getPackageName()));
        ColorStateList expected = qgm.convertToColorStateList(id);
        assertEquals(0xff2d3442, expected.getDefaultColor());
        assertEquals(0xffb6bcc4, expected.getColorForState(new int[] {}, 0));
        Button button = button();
        assertEquals(skin.getColor(id), button.getCurrentTextColor());
        button.setEnabled(false);
        assertEquals(0xffb6bcc4, button.getCurrentTextColor());
        button.setEnabled(true);
        assertEquals(0xff2d3442, button.getCurrentTextColor());
        setLight(false);
        Theme.apply(button);
        assertEquals(0xffffffff, button.getCurrentTextColor());
    }

    private void setLight(boolean light) {
        skin.light = light;
        qgm.defaultSkin = !light;
        if (!light) {
            qgm.mResources = null;
            return;
        }
        final Resources original = RuntimeEnvironment.getApplication().getResources();
        final String packageName = RuntimeEnvironment.getApplication().getPackageName();
        qgm.skinPackageName = packageName;
        qgm.mResources = new Resources(
                original.getAssets(), original.getDisplayMetrics(), original.getConfiguration()) {
            @Override
            public int getIdentifier(String name, String type, String packageName) {
                if ("btn_text_common_selector".equals(name)) {
                    return "color".equals(type)
                            ? original.getIdentifier("fixture_light_button_states", "color", packageName)
                            : 0;
                }
                return original.getIdentifier(name, type, packageName);
            }
        };
    }

    private static Button button() {
        return (Button) ru.voboost.ui.qinggan.Button.compose(
                RuntimeEnvironment.getApplication(), "en", "settings",
                ButtonSpec.of("uninstall", Lang.of("en", "Uninstall Voboost")));
    }
}
