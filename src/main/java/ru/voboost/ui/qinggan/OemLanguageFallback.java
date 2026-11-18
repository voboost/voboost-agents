package ru.voboost.ui.qinggan;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;

import android.content.Context;
import android.content.res.Configuration;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.i18n.I18nSettingsLocale;

/** Capability-probed unknown-locale repair through the existing EN OEM branch.
 * No raw MCU value, resource ID or provider write is introduced here. */
final class OemLanguageFallback implements AutoCloseable {
    private final HookEngine hooker;
    private final Method update, presenter, signal, service, configuration;
    private final HookHandle[] handles = new HookHandle[3];
    private boolean active;
    private boolean nativeRussianArabic;
    private AgentContext sharedContext;
    private AutoCloseable sharedRegistration;

    OemLanguageFallback(
            HookEngine hooker,
            Method update,
            Method presenter,
            Method signal,
            Method service,
            Method configuration) {
        this.hooker = hooker;
        this.update = update;
        this.presenter = presenter;
        this.signal = signal;
        this.service = service;
        this.configuration = configuration;
    }

    static OemLanguageFallback open(AgentContext context) {
        Context application = context.androidContext();
        if (application == null || !"com.qinggan.app.setting".equals(application.getPackageName()))
            return null;
        try {
            ClassLoader loader = context.targetClassLoader();
            OemLanguageFallback fallback =
                    probe(
                            context,
                            Class.forName(
                                    "com.qinggan.app.setting.utils.LocaleUtils", false, loader),
                            Class.forName(
                                    "com.qinggan.app.setting.module.display.presenter.DisplayPresenter",
                                    false,
                                    loader),
                            Class.forName(
                                    "com.qinggan.app.setting.componement.SettingApp",
                                    false,
                                    loader));
            if (fallback != null) fallback.sharedContext = context;
            return fallback;
        } catch (Exception | LinkageError failure) {
            return unsupported(failure);
        }
    }

    static OemLanguageFallback probe(
            AgentContext context, Class<?> locales, Class<?> display, Class<?> app) {
        try {
            ClassLoader loader = context.targetClassLoader();
            Method update = locales.getDeclaredMethod("updateLanguageFor8155", Locale.class);
            Method presenter = display.getDeclaredMethod("initLangaugeValues");
            Method signal = app.getDeclaredMethod("sendLanguageSignal", String.class);
            if (!Modifier.isPublic(update.getModifiers())
                    || !Modifier.isPublic(presenter.getModifiers())
                    || !Modifier.isPrivate(signal.getModifiers())
                    || !Modifier.isStatic(update.getModifiers())
                    || Modifier.isStatic(presenter.getModifiers())
                    || Modifier.isStatic(signal.getModifiers())
                    || update.getReturnType() != Void.TYPE
                    || presenter.getReturnType() != Void.TYPE
                    || signal.getReturnType() != Void.TYPE) return null;
            Class<?> owner = signal.getDeclaringClass();
            boolean map = false, support = false;
            try {
                java.lang.reflect.Field field = owner.getDeclaredField("languageSignalMap");
                if (!Modifier.isPrivate(field.getModifiers())
                        || !Modifier.isFinal(field.getModifiers())
                        || Modifier.isStatic(field.getModifiers())
                        || field.getType() != java.util.Map.class) return null;
                map = true;
            } catch (NoSuchFieldException absent) {
            }
            try {
                Method method = owner.getDeclaredMethod("supportAPALanguageSignal");
                if (!Modifier.isPrivate(method.getModifiers())
                        || Modifier.isStatic(method.getModifiers())
                        || method.getReturnType() != Boolean.TYPE) return null;
                support = true;
            } catch (NoSuchMethodException absent) {
            }
            if (map != support) return null;
            boolean russian = localeList(locales, "RULocales", "ru");
            boolean arabic = localeList(locales, "ARLocales", "ar");
            if (russian != arabic || map != russian) return null;
            Method service =
                    Class.forName("android.app.ActivityManager", false, loader)
                            .getDeclaredMethod("getService");
            Class<?> manager = Class.forName("android.app.IActivityManager", false, loader);
            Method configuration = manager.getMethod("getConfiguration");
            if (!Modifier.isStatic(service.getModifiers())
                    || service.getReturnType() != manager
                    || Modifier.isStatic(configuration.getModifiers())
                    || configuration.getReturnType() != Configuration.class) return null;
            update.setAccessible(true);
            presenter.setAccessible(true);
            signal.setAccessible(true);
            service.setAccessible(true);
            configuration.setAccessible(true);
            OemLanguageFallback fallback =
                    new OemLanguageFallback(
                            context.hooker(), update, presenter, signal, service, configuration);
            fallback.nativeRussianArabic = russian;
            return fallback;
        } catch (Exception | LinkageError failure) {
            return unsupported(failure);
        }
    }

    private static OemLanguageFallback unsupported(Throwable failure) {
        AgentDiagnostics.error(
                "ui-qinggan",
                "oem-language.fallback",
                "unsupported",
                "exception",
                AgentDiagnostics.failureClass(failure));
        return null;
    }

    private boolean platformEnglish() throws Exception {
        Object manager = service.invoke(null);
        if (manager == null) return false;
        Object value = configuration.invoke(manager);
        if (!(value instanceof Configuration)) return false;
        android.os.LocaleList locales = ((Configuration) value).getLocales();
        return !locales.isEmpty() && "en".equals(locales.get(0).getLanguage());
    }

    private static boolean localeList(Class<?> owner, String name, String language)
            throws Exception {
        java.lang.reflect.Field field;
        try {
            field = owner.getDeclaredField(name);
        } catch (NoSuchFieldException absent) {
            return false;
        }
        if (field.getType() != android.os.LocaleList.class
                || !Modifier.isStatic(field.getModifiers())
                || !Modifier.isFinal(field.getModifiers()))
            throw new IllegalStateException("oem-language-locales-unsupported");
        field.setAccessible(true);
        Object value = field.get(null);
        if (!(value instanceof android.os.LocaleList)
                || ((android.os.LocaleList) value).isEmpty()
                || !language.equals(((android.os.LocaleList) value).get(0).getLanguage()))
            throw new IllegalStateException("oem-language-locales-unsupported");
        return true;
    }

    private boolean known(String language) {
        return (nativeRussianArabic && ("ru".equals(language) || "ar".equals(language)))
                || "en".equals(language)
                || "zh".equals(language)
                || ru.voboost.ui.SystemLanguage.isTranslationAvailable(language);
    }

    synchronized boolean start() {
        if (active) return true;
        if (!cleanupComplete()) return false;
        if (sharedContext != null) {
            try {
                sharedRegistration = I18nSettingsLocale.register(sharedContext, "native", null);
                active = true;
                return true;
            } catch (Exception failure) {
                unsupported(failure);
                return false;
            }
        }
        handles[0] =
                hooker.hook(
                        update,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                synchronized (OemLanguageFallback.this) {
                                    if (!active) return;
                                    Locale requested = param.arg(0);
                                    if (requested != null && !known(requested.getLanguage()))
                                        param.args()[1] = Locale.ENGLISH;
                                }
                            }
                        });
        handles[1] =
                hooker.hook(
                        signal,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                synchronized (OemLanguageFallback.this) {
                                    if (active && !known((String) param.arg(0)))
                                        param.args()[1] = "en";
                                }
                            }
                        });
        handles[2] =
                hooker.hook(
                        presenter,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                synchronized (OemLanguageFallback.this) {
                                    if (!active || known(Locale.getDefault().getLanguage())) return;
                                    try {
                                        // The original setter synchronously selects ENLocales
                                        // before
                                        // LocalePicker delivery. Original presenter then owns its
                                        // English radio, QGSettings=1 and SP=1 writes together.
                                        update.invoke(null, Locale.ENGLISH);
                                        if (platformEnglish()
                                                && "en".equals(Locale.getDefault().getLanguage()))
                                            return;
                                    } catch (Exception failure) {
                                        AgentDiagnostics.error(
                                                "ui-qinggan",
                                                "oem-language.fallback",
                                                "failed",
                                                "exception",
                                                AgentDiagnostics.failureClass(failure));
                                    }
                                    // Do not let the known OEM unknown->Chinese branch write
                                    // a contradictory radio/config pair after failed EN delivery.
                                    param.setResult(null);
                                }
                            }
                        });
        for (HookHandle handle : handles) {
            if (handle == null || !handle.installed()) {
                close();
                return false;
            }
        }
        active = true;
        return true;
    }

    synchronized boolean cleanupComplete() {
        if (sharedRegistration != null) return false;
        for (HookHandle handle : handles) if (handle != null) return false;
        return true;
    }

    @Override
    public void close() {
        synchronized (this) {
            active = false;
        }
        if (sharedRegistration != null) {
            try {
                sharedRegistration.close();
                sharedRegistration = null;
            } catch (Exception failure) {
                unsupported(failure);
            }
        }
        for (int index = handles.length - 1; index >= 0; index--) {
            HookHandle handle = handles[index];
            if (handle != null) {
                try {
                    handle.unhook();
                    if (!handle.installed()) handles[index] = null;
                } catch (RuntimeException failure) {
                    AgentDiagnostics.error(
                            "ui-qinggan",
                            "oem-language.fallback",
                            "cleanup-pending",
                            "exception",
                            AgentDiagnostics.failureClass(failure));
                }
            }
        }
    }
}
