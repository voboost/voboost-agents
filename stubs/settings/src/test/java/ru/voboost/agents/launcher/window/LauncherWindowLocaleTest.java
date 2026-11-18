package ru.voboost.agents.launcher.window;

import static org.junit.Assert.*;

import java.util.Locale;

import android.os.LocaleList;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public class LauncherWindowLocaleTest {
    @Test public void russianOverrideRequiresEnabledAgentAndPrimaryRussianSystemLocale() {
        LocaleList current = new LocaleList(Locale.JAPANESE);
        for (boolean enabled : new boolean[] {false, true}) {
            for (Locale primary : new Locale[] {Locale.forLanguageTag("ru-RU"), Locale.ENGLISH, Locale.CHINESE}) {
                LocaleList system = new LocaleList(primary);
                LauncherWindowAgent.LocaleChange change = LauncherWindowAgent.localeChange(enabled, system, current, null);
                boolean expected = enabled && "ru".equals(primary.getLanguage());
                assertEquals(expected ? system : current, change.locales);
                assertEquals(expected, change.owner != null);
            }
        }
        assertSame(current, LauncherWindowAgent.localeChange(true,
                new LocaleList(Locale.ENGLISH, Locale.forLanguageTag("ru-RU")), current, null).locales);
        assertSame(current, LauncherWindowAgent.localeChange(true, null, current, null).locales);
        assertSame(current, LauncherWindowAgent.localeChange(true, LocaleList.getEmptyLocaleList(), current, null).locales);
    }

    @Test public void disableAndLocaleChangeRestoreOnlyStillOwnedOverrideAcrossReenable() {
        LocaleList original = LocaleList.getEmptyLocaleList();
        LocaleList russian = new LocaleList(Locale.forLanguageTag("ru-RU"));
        LocaleList english = new LocaleList(Locale.ENGLISH);
        LauncherWindowAgent.LocaleChange active = LauncherWindowAgent.localeChange(true, russian, original, null);
        LauncherWindowAgent.LocaleChange disabled = LauncherWindowAgent.localeChange(false, russian, active.locales, active.owner);
        assertEquals(original, disabled.locales);
        assertNull(disabled.owner);
        assertEquals(original, LauncherWindowAgent.localeChange(true, english, active.locales, active.owner).locales);
        LauncherWindowAgent.LocaleChange foreign = LauncherWindowAgent.localeChange(false, russian, english, active.owner);
        assertEquals(english, foreign.locales);
        assertNull(foreign.owner);
        LauncherWindowAgent.LocaleChange reenabled = LauncherWindowAgent.localeChange(true, russian, foreign.locales, foreign.owner);
        assertEquals(russian, reenabled.locales);
        assertEquals(english, reenabled.owner.original);
        assertNull(LauncherWindowAgent.localeChange(true, russian, russian, null).owner);
    }
}
