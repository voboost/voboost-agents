package com.qinggan.launcher.base.utils;

import com.qinggan.launcher.base.bean.AppBean;

/** Semantic OEM factory; unknown and container tokens deliberately return null. */
public final class AppUtils {
    public static int readyMusicResource;

    /** Opt-in actual render resources; null retains the order-only fake-ID fixture. */
    public static int[] renderingStockResources;

    private AppUtils() {}

    public static AppBean generateApp(String subtype, int screenId) {
        if (subtype == null || subtype.startsWith("folder:")) return null;
        if ("ServiceFolder".equals(subtype)) {
            java.util.List<Object> children = new java.util.ArrayList<>();
            children.add("native-child-screen-" + screenId);
            return new AppBean(2, subtype, children);
        }
        if ("stock.music".equals(subtype)) {
            if (readyMusicResource == 0) return null;
            AppBean music =
                    new AppBean(readyMusicResource, android.R.string.ok, "com.qinggan.app.music");
            music.setSubType(subtype);
            return music;
        }
        int icon = 1000 + screenId;
        if (renderingStockResources != null && subtype.startsWith("stock."))
            icon =
                    renderingStockResources[
                            Math.floorMod(subtype.hashCode(), renderingStockResources.length)];
        AppBean bean = new AppBean(icon, 2000 + screenId, null);
        bean.setSubType(subtype);
        return bean;
    }
}
