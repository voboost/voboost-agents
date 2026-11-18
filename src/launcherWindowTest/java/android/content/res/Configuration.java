package android.content.res;

import java.util.Locale;

import android.app.WindowConfiguration;
import android.os.LocaleList;

public class Configuration {
    public static final int ORIENTATION_LANDSCAPE = 2;
    public int densityDpi, orientation, screenWidthDp, screenHeightDp, smallestScreenWidthDp;
    public final WindowConfiguration windowConfiguration = new WindowConfiguration();
    private LocaleList locales = new LocaleList(Locale.ENGLISH);

    public Configuration() {}

    public Configuration(Configuration c) {
        densityDpi = c.densityDpi;
        orientation = c.orientation;
        screenWidthDp = c.screenWidthDp;
        screenHeightDp = c.screenHeightDp;
        smallestScreenWidthDp = c.smallestScreenWidthDp;
        locales = c.locales;
        windowConfiguration.setBounds(c.windowConfiguration.getBounds());
        windowConfiguration.setAppBounds(c.windowConfiguration.getAppBounds());
    }

    public LocaleList getLocales() {
        return locales;
    }

    public void setLocale(Locale l) {
        locales = new LocaleList(l);
    }

    public void setLocales(LocaleList l) {
        locales = l;
    }

    public boolean equals(Configuration c) {
        return equals((Object) c);
    }

    public boolean equals(Object o) {
        if (!(o instanceof Configuration)) return false;
        Configuration c = (Configuration) o;
        return densityDpi == c.densityDpi
                && orientation == c.orientation
                && screenWidthDp == c.screenWidthDp
                && screenHeightDp == c.screenHeightDp
                && smallestScreenWidthDp == c.smallestScreenWidthDp
                && locales.equals(c.locales)
                && windowConfiguration.getBounds().equals(c.windowConfiguration.getBounds())
                && java.util.Objects.equals(
                        windowConfiguration.getAppBounds(), c.windowConfiguration.getAppBounds());
    }

    public int hashCode() {
        return densityDpi;
    }
}
