package com.qinggan.app.launcher.utils;

import com.qinggan.app.launcher.bean.AppBean;

/** NXP semantic factory; unknown and container tokens deliberately return null. */
public final class AppUtils {
    private AppUtils() {}

    public static AppBean generateApp(String subtype, int screenId) {
        if (subtype == null || subtype.startsWith("folder:")) return null;
        AppBean bean = new AppBean(1000 + screenId, 2000 + screenId, null);
        bean.setSubType(subtype);
        return bean;
    }
}
