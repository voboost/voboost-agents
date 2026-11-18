package com.qinggan.app.launcher.bean;

/** NXP app-bean seam mirroring the OEM type used by the nxp-v1 launcher contract. */
public class AppBean {
    public static final int TYPE_APP = 1;

    private final int icon;
    private final int nameRes;
    private final String packageName;
    private final int type;
    private String subType;

    public AppBean(int icon, int nameRes, String packageName) {
        this.icon = icon;
        this.nameRes = nameRes;
        this.packageName = packageName;
        this.type = TYPE_APP;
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

    public String getSubType() {
        return subType;
    }

    public void setSubType(String subType) {
        this.subType = subType;
    }
}
