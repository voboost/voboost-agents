package ru.voboost.agents.i18n.ru;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.app.Activity;
import android.app.Application;
import android.content.res.Configuration;
import android.view.View;

/** Closed resource-only lifecycle signatures; probing them does not refresh arbitrary cached UI. */
final class I18nRuOwnerCapabilities {
    private I18nRuOwnerCapabilities() {}

    static void verify(String owner, I18nRuAgent.OwnerClasses classes) throws Exception {
        if ("com.qinggan.app.settingnewwork".equals(owner)) {
            activity(classes.type("com.qinggan.app.settingnetwork.NetworkCompactBTActivity"));
            activity(classes.type("com.qinggan.app.settingnetwork.NetworkCompactWifiActivity"));
            Class<?> input = classes.type("com.qinggan.setting.netlib.widget.InputView");
            if (!View.class.isAssignableFrom(input)) reject();
            instanceVoid(input.getDeclaredMethod("onConfigurationChanged", Configuration.class));
            instanceVoid(
                    classes.type("com.qinggan.setting.netlib.widget.WifiNetworkPasswordInputView")
                            .getMethod("onConfigurationChanged"));
        } else if ("com.qinggan.bluetoothphone".equals(owner)) {
            activity(classes.type("com.qinggan.bluetoothphone.activity.MainActivity"));
            activity(classes.type("com.qinggan.bluetoothphone.activity.SearchActivity"));
            Class<?> main = classes.type("com.qinggan.bluetoothphone.PhoneMainView");
            if (!View.class.isAssignableFrom(main)) reject();
            instanceVoid(main.getMethod("onConfigurationChanged"));
            instanceVoid(
                    classes.type("com.qinggan.bluetoothphone.view.PhoneSyncConfirmDialog")
                            .getMethod("onConfigurationChanged"));
        } else if ("com.qinggan.systemui".equals(owner)) {
            Class<?> application = classes.type("com.qinggan.systemui.SystemUIApplication");
            if (!Application.class.isAssignableFrom(application)) reject();
            instanceVoid(application.getMethod("onConfigurationChanged", Configuration.class));
            instanceVoid(
                    classes.type("com.qinggan.systemui.statusbar.SystemBars")
                            .getDeclaredMethod("onConfigurationChanged", Configuration.class));
            I18nRuSystemUiLocale.probe(
                    classes.type("com.qinggan.systemui.statusbar.views.StatusBarTextColor"));
            I18nRuSystemUiPm25.probe(
                    classes.type("com.qinggan.systemui.statusbar.views.StatusBarView"));
        } else if ("com.qinggan.media".equals(owner)) {
            if (!Application.class.isAssignableFrom(
                    classes.type("com.qinggan.media.MediaApplication"))) reject();
            // The retained A9 inherits Activity's callback; A11 additionally refreshes its adapter.
            activity(classes.type("com.qingang.asgard.media.general.src.SrcMediaActivity"));
            instanceVoid(
                    classes.type("com.qinggan.app.mediaCentre.widget.MediaInfoHelper")
                            .getMethod("onConfigurationChanged"));
        } else {
            throw new IllegalStateException("i18n-resource-only-owner-unsupported");
        }
    }

    private static void activity(Class<?> type) throws Exception {
        if (!Activity.class.isAssignableFrom(type)) reject();
        instanceVoid(type.getMethod("onConfigurationChanged", Configuration.class));
    }

    private static void instanceVoid(Method method) {
        if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != Void.TYPE)
            reject();
    }

    private static void reject() {
        throw new IllegalStateException("i18n-resource-only-callback-unsupported");
    }
}
