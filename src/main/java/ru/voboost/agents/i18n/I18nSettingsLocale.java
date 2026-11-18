package ru.voboost.agents.i18n;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** One process-local owner for the exact OEM Settings language entry methods. */
public final class I18nSettingsLocale {
    public interface RussianPresenter {
        void before(Object presenter) throws Exception;

        void after(Object presenter) throws Exception;
    }

    /** Bounded OEM method and platform boundary used by the hook owner. */
    interface Platform {
        Method controller();

        Method presenter();

        Method signal();

        boolean nativeRussianArabic();

        Locale actual() throws Exception;

        void update(Locale[] locales) throws Exception;

        void project(Object presenter, String language) throws Exception;
    }

    private static State state;

    private I18nSettingsLocale() {}

    public static synchronized AutoCloseable register(
            AgentContext context, String language, RussianPresenter presenter) throws Exception {
        if (context == null) throw new IllegalArgumentException("i18n-language-context-required");
        Platform platform =
                state == null || state.owners.isEmpty()
                        ? new AndroidPlatform(context)
                        : state.platform;
        return register(
                language, presenter, context.targetClassLoader(), context.hooker(), platform);
    }

    static synchronized AutoCloseable register(
            String language,
            RussianPresenter presenter,
            ClassLoader loader,
            HookEngine hooker,
            Platform platform)
            throws Exception {
        if (!("ru".equals(language) || "en".equals(language) || "native".equals(language))
                || loader == null
                || hooker == null
                || platform == null)
            throw new IllegalArgumentException("i18n-language-owner-invalid");
        if (state != null && state.owners.isEmpty()) {
            state.close();
            state = null;
        }
        if (state == null) {
            State candidate = new State(loader, platform);
            state = candidate;
            try {
                candidate.install(hooker);
            } catch (Throwable failure) {
                try {
                    candidate.close();
                    state = null;
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw new IllegalStateException("i18n-language-hook-install-failed", failure);
            }
        }
        final State owner = state;
        if (owner.loader != loader || owner.owners.containsKey(language))
            throw new IllegalStateException("i18n-language-owner-conflict");
        final Registration registration = new Registration(language, presenter);
        owner.owners.put(language, registration);
        return new AutoCloseable() {
            public void close() {
                synchronized (I18nSettingsLocale.class) {
                    if (owner.owners.get(registration.language) == registration)
                        owner.owners.remove(registration.language);
                    else if (!owner.owners.isEmpty()) return;
                    if (owner.owners.isEmpty()) {
                        owner.close();
                        if (state == owner) state = null;
                    }
                }
            }
        };
    }

    public static Locale[] requested(Locale selected, boolean russian, boolean english) {
        if (selected == null || (!russian && !english)) return null;
        String language = selected.getLanguage();
        if ("zh".equals(language) || "en".equals(language)) return null;
        if ("ru".equals(language) && russian) return new Locale[] {selected, Locale.ENGLISH};
        return new Locale[] {Locale.ENGLISH};
    }

    public static Configuration systemConfiguration(ClassLoader loader) throws Exception {
        Method service =
                Class.forName("android.app.ActivityManager", false, loader)
                        .getDeclaredMethod("getService");
        Method read =
                Class.forName("android.app.IActivityManager", false, loader)
                        .getMethod("getConfiguration");
        if (read.getReturnType() != Configuration.class)
            throw new IllegalStateException("i18n-system-readback-contract");
        service.setAccessible(true);
        Object manager = service.invoke(null);
        if (manager == null) throw new IllegalStateException("i18n-system-readback-unavailable");
        Object value = read.invoke(manager);
        if (!(value instanceof Configuration))
            throw new IllegalStateException("i18n-system-readback-unavailable");
        Configuration result = new Configuration((Configuration) value);
        if (result.getLocales() == null || result.getLocales().isEmpty())
            throw new IllegalStateException("i18n-system-locales-empty");
        return result;
    }

    private static final class Registration {
        final String language;
        final RussianPresenter presenter;

        Registration(String language, RussianPresenter presenter) {
            this.language = language;
            this.presenter = presenter;
        }
    }

    private static final class State {
        final ClassLoader loader;
        final Platform platform;
        final Map<String, Registration> owners = new LinkedHashMap<String, Registration>();
        final HookHandle[] hooks = new HookHandle[3];

        State(ClassLoader loader, Platform platform) {
            this.loader = loader;
            this.platform = platform;
        }

        void install(HookEngine hooker) {
            hooks[0] =
                    hooker.hook(
                            platform.controller(),
                            new HookMethod() {
                                protected void before(HookParam param) throws Throwable {
                                    synchronized (I18nSettingsLocale.class) {
                                        if (owners.isEmpty()) return;
                                        Locale value = param.arg(0);
                                        if (value != null
                                                && platform.nativeRussianArabic()
                                                && !owners.containsKey("ru")
                                                && ("ru".equals(value.getLanguage())
                                                        || "ar".equals(value.getLanguage())))
                                            return;
                                        Locale[] selected =
                                                requested(value, owners.containsKey("ru"), true);
                                        if (selected == null) return;
                                        platform.update(selected);
                                        param.setResult(null);
                                    }
                                }
                            });
            requireHook(hooks[0]);
            hooks[1] =
                    hooker.hook(
                            platform.signal(),
                            new HookMethod() {
                                protected void before(HookParam param) {
                                    synchronized (I18nSettingsLocale.class) {
                                        if (owners.isEmpty()) return;
                                        String language = param.arg(0);
                                        if ("en".equals(language)
                                                || "zh".equals(language)
                                                || platform.nativeRussianArabic()
                                                        && ("ru".equals(language)
                                                                || "ar".equals(language))) return;
                                        param.args()[1] = "en";
                                    }
                                }
                            });
            requireHook(hooks[1]);
            hooks[2] =
                    hooker.hook(
                            platform.presenter(),
                            new HookMethod() {
                                protected void before(HookParam param) throws Throwable {
                                    synchronized (I18nSettingsLocale.class) {
                                        if (owners.isEmpty()) return;
                                        Locale actual = platform.actual();
                                        Registration russian = owners.get("ru");
                                        if ("ru".equals(actual.getLanguage()) && russian != null) {
                                            if (russian.presenter != null)
                                                russian.presenter.before(param.thiz());
                                            param.setResult(null);
                                            return;
                                        }
                                        if ("en".equals(actual.getLanguage())
                                                || "zh".equals(actual.getLanguage())) {
                                            if (!actual.getLanguage()
                                                    .equals(Locale.getDefault().getLanguage())) {
                                                platform.project(
                                                        param.thiz(), actual.getLanguage());
                                                param.setResult(null);
                                            }
                                            return;
                                        }
                                        if (platform.nativeRussianArabic()
                                                && ("ru".equals(actual.getLanguage())
                                                        || "ar".equals(actual.getLanguage())))
                                            return;
                                        platform.update(new Locale[] {Locale.ENGLISH});
                                        platform.project(param.thiz(), "en");
                                        param.setResult(null);
                                    }
                                }

                                protected void after(HookParam param) throws Throwable {
                                    synchronized (I18nSettingsLocale.class) {
                                        Registration russian = owners.get("ru");
                                        if (russian != null && russian.presenter != null)
                                            russian.presenter.after(param.thiz());
                                    }
                                }
                            });
            requireHook(hooks[2]);
        }

        void close() {
            RuntimeException failure = null;
            for (int i = hooks.length - 1; i >= 0; i--) {
                HookHandle handle = hooks[i];
                if (handle == null) continue;
                try {
                    handle.unhook();
                    if (handle.installed())
                        throw new IllegalStateException("i18n-language-hook-release-incomplete");
                    hooks[i] = null;
                } catch (RuntimeException problem) {
                    if (failure == null) failure = problem;
                    else failure.addSuppressed(problem);
                }
            }
            if (failure != null) throw failure;
        }

        static void requireHook(HookHandle handle) {
            if (handle == null || !handle.installed())
                throw new IllegalStateException("i18n-language-hook-unavailable");
        }
    }

    private static final class AndroidPlatform implements Platform {
        final ClassLoader loader;
        final Method update, initialize, signal, platformUpdate, put, preferences;
        final Field display;
        final String key;
        final int englishRadio, chineseRadio;
        final boolean nativeRussianArabic;

        AndroidPlatform(AgentContext context) throws Exception {
            loader = context.targetClassLoader();
            if (!"com.qinggan.app.setting".equals(context.androidContext().getPackageName()))
                throw new IllegalStateException("i18n-settings-owner-required");
            Class<?> locales =
                    Class.forName("com.qinggan.app.setting.utils.LocaleUtils", false, loader);
            Class<?> type =
                    Class.forName(
                            "com.qinggan.app.setting.module.display.presenter.DisplayPresenter",
                            false,
                            loader);
            Class<?> app =
                    Class.forName("com.qinggan.app.setting.componement.SettingApp", false, loader);
            update = locales.getDeclaredMethod("updateLanguageFor8155", Locale.class);
            initialize = type.getDeclaredMethod("initLangaugeValues");
            signal = app.getDeclaredMethod("sendLanguageSignal", String.class);
            platformUpdate =
                    Class.forName("com.android.internal.app.LocalePicker", false, loader)
                            .getDeclaredMethod("updateLocales", LocaleList.class);
            put =
                    type.getDeclaredMethod(
                            "qGSettingsPutInt", String.class, String.class, Integer.TYPE);
            display = type.getDeclaredField("iDisplayView");
            display.getType().getMethod("setLanguageGroupChecked", Integer.TYPE);
            preferences =
                    Class.forName("com.qinggan.app.setting.utils.SPUtils", false, loader)
                            .getDeclaredMethod("getWifiPreferences");
            Object value =
                    Class.forName("com.qinggan.provider.SettingsConst$System", false, loader)
                            .getField("SYSTEM_LANGUAGE_SETTING")
                            .get(null);
            if (!Modifier.isStatic(update.getModifiers())
                    || update.getReturnType() != Void.TYPE
                    || Modifier.isStatic(initialize.getModifiers())
                    || initialize.getReturnType() != Void.TYPE
                    || Modifier.isStatic(signal.getModifiers())
                    || signal.getReturnType() != Void.TYPE
                    || put.getReturnType() != Void.TYPE
                    || !(value instanceof String))
                throw new IllegalStateException("i18n-settings-language-contract");
            key = (String) value;
            englishRadio =
                    context.androidContext()
                            .getResources()
                            .getIdentifier(
                                    "display_language_radio_english",
                                    "id",
                                    context.androidContext().getPackageName());
            chineseRadio =
                    context.androidContext()
                            .getResources()
                            .getIdentifier(
                                    "display_language_radio_chinese",
                                    "id",
                                    context.androidContext().getPackageName());
            if (englishRadio == 0 || chineseRadio == 0)
                throw new IllegalStateException("i18n-settings-language-control-missing");
            boolean russian = hasLocaleList(locales, "RULocales", "ru"),
                    arabic = hasLocaleList(locales, "ARLocales", "ar");
            if (russian != arabic)
                throw new IllegalStateException("i18n-native-language-list-contract");
            nativeRussianArabic = russian;
            update.setAccessible(true);
            initialize.setAccessible(true);
            signal.setAccessible(true);
            platformUpdate.setAccessible(true);
            put.setAccessible(true);
            display.setAccessible(true);
            preferences.setAccessible(true);
            systemConfiguration(loader);
        }

        public Method controller() {
            return update;
        }

        public Method presenter() {
            return initialize;
        }

        public Method signal() {
            return signal;
        }

        public boolean nativeRussianArabic() {
            return nativeRussianArabic;
        }

        public Locale actual() throws Exception {
            return systemConfiguration(loader).getLocales().get(0);
        }

        public void update(Locale[] locales) throws Exception {
            LocaleList desired = new LocaleList(locales);
            platformUpdate.invoke(null, desired);
            if (!desired.equals(systemConfiguration(loader).getLocales()))
                throw new IllegalStateException("i18n-system-language-not-observed");
        }

        public void project(Object target, String language) throws Exception {
            int selected = "zh".equals(language) ? 0 : 1;
            put.invoke(target, key, "System", selected);
            Object prefs = preferences.invoke(null);
            if (!(prefs instanceof SharedPreferences))
                throw new IllegalStateException("i18n-preferences-unavailable");
            ((SharedPreferences) prefs).edit().putInt(key, selected).apply();
            Object view = display.get(target);
            if (view != null)
                display.getType()
                        .getMethod("setLanguageGroupChecked", Integer.TYPE)
                        .invoke(view, selected == 1 ? englishRadio : chineseRadio);
        }

        static boolean hasLocaleList(Class<?> owner, String name, String language)
                throws Exception {
            Field field;
            try {
                field = owner.getDeclaredField(name);
            } catch (NoSuchFieldException absent) {
                return false;
            }
            if (!Modifier.isStatic(field.getModifiers())
                    || !Modifier.isFinal(field.getModifiers())
                    || field.getType() != LocaleList.class)
                throw new IllegalStateException("i18n-native-language-list-contract");
            field.setAccessible(true);
            LocaleList value = (LocaleList) field.get(null);
            if (value == null || value.isEmpty() || !language.equals(value.get(0).getLanguage()))
                throw new IllegalStateException("i18n-native-language-list-value");
            return true;
        }
    }
}
