package com.qinggan.launcher.base.bean;

import java.util.List;

/** Observable OEM app-bean contract used by launcher projection tests. */
public class AppBean {
    public static final int TYPE_APP = 1;

    private final int icon;
    private final int nameRes;
    private final String packageName;
    private final int type;
    private List<Object> mAppBeans;
    private String subType;

    public AppBean(int icon, int nameRes, String packageName) {
        this.icon = icon;
        this.nameRes = nameRes;
        this.packageName = packageName;
        this.type = TYPE_APP;
    }

    public AppBean(int type, String subType, List<Object> children) {
        this.icon = 1000;
        this.nameRes = android.R.string.ok;
        this.packageName = null;
        this.type = type;
        this.subType = subType;
        this.mAppBeans = children;
    }

    public int getIcon() {
        return icon;
    }

    public int getNameRes() {
        return nameRes;
    }

    public String getPackageName() {
        return packageName;
    }

    public int getType() {
        return type;
    }

    public List<Object> getAppBeans() {
        return mAppBeans;
    }

    public String getSubType() {
        return subType;
    }

    public void setSubType(String subType) {
        this.subType = subType;
    }
}
