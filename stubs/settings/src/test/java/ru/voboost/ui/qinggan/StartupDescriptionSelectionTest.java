package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.ui.Lang;
import ru.voboost.ui.RadioSpec;
import ru.voboost.agents.settings.SettingsMenuPolicy;

@RunWith(RobolectricTestRunner.class)
public class StartupDescriptionSelectionTest {
    @Test
    public void realRadioSelectionUpdatesOnlyItsSelectedModeExplanationInEveryLanguage() {
        for (String locale : new String[] {"en", "ru", "zh"}) {
            RadioSpec spec = RadioSpec.of("startup").title(Lang.of("en", "Startup", "ru", "Запуск", "zh", "启动方式"));
            for (String mode : new String[] {"none", "hidden", "interface"}) {
                spec.option(mode, Lang.of("en", mode));
                spec.optionDescription(mode, Lang.of("en", SettingsMenuPolicy.startupDescription(mode, "en"),
                        "ru", SettingsMenuPolicy.startupDescription(mode, "ru"), "zh", SettingsMenuPolicy.startupDescription(mode, "zh")));
            }
            spec.selected("interface");
            LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), locale, "settings", spec);
            RadioGroup group = (RadioGroup) row.getChildAt(1);
            TextView description = (TextView) row.getChildAt(2);
            assertEquals(SettingsMenuPolicy.startupDescription("interface", locale), description.getText().toString());
            group.check(1);
            assertEquals("none", spec.selected());
            assertEquals(SettingsMenuPolicy.startupDescription("none", locale), description.getText().toString());
            group.check(2);
            assertEquals("hidden", spec.selected());
            assertEquals(SettingsMenuPolicy.startupDescription("hidden", locale), description.getText().toString());
            group.check(3);
            assertEquals("interface", spec.selected());
            assertEquals(SettingsMenuPolicy.startupDescription("interface", locale), description.getText().toString());
        }
    }
}
