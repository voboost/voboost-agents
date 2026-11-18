package ru.voboost.test.launcherclient;

import static org.junit.Assert.*;
import android.content.res.Configuration;
import android.os.LocaleList;
import android.widget.TextView;
import java.util.Locale;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public final class ProbeActivityTest {
    @Test
    public void callbackReportsFreshClientResourcesWithoutReplacingInstance() {
        ProbeActivity activity = Robolectric.buildActivity(ProbeActivity.class).setup().get();
        TextView text = (TextView) ((android.view.ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        String before = text.getText().toString();
        String instance = field(before, "instance");
        Configuration changed = new Configuration(activity.getResources().getConfiguration());
        changed.densityDpi = 220;
        changed.setLocales(new LocaleList(Locale.forLanguageTag("ru-RU")));
        activity.getResources().updateConfiguration(changed, activity.getResources().getDisplayMetrics());
        activity.onConfigurationChanged(changed);
        String after = text.getText().toString();
        assertEquals(instance, field(after, "instance"));
        assertEquals("1", field(after, "configChangeCount"));
        assertEquals("configuration", field(after, "event"));
        assertEquals("220", field(after, "densityDpi"));
        assertEquals("220", field(after, "callbackDensityDpi"));
        assertEquals("ru-RU", field(after, "locales"));
        assertEquals("ru-RU", field(after, "callbackLocales"));
        activity.onResume();
        assertEquals(instance, field(text.getText().toString(), "instance"));
        assertEquals("2", field(text.getText().toString(), "resumeCount"));
    }

    private static String field(String report, String key) {
        for (String line : report.split("\n")) {
            if (line.startsWith(key + "=")) return line.substring(key.length() + 1);
        }
        throw new AssertionError("Missing report field: " + key);
    }
}
