package com.qinggan.media.helper;

/** Minimal mutable OEM enum fixture for media-app bridge tests. */
public enum MediaEnum {
    NO("", "", "", ""),
    WECAR_FLOW(
            "com.tencent.wecarflow",
            "com.tencent.wecarflow",
            "com.tencent.wecarflow.MediaBrowserService",
            "wecar"),
    KW_MUSIC("kw", "kw", "kw.Service", "kw"),
    XMLA_MUSIC("xmly", "xmly", "xmly.Service", "xmly"),
    RADIO_YUNTING("yunting", "yunting", "yunting.Service", "yunting"),
    BT_MUSIC("bluetooth", "bluetooth", "bluetooth.Service", "bluetooth"),
    USB_MUSIC("usb", "usb", "usb.Service", "usb"),
    LOCAL_RADIO("radio", "radio", "radio.Service", "radio"),
    DAB("dab", "dab", "dab.Service", "dab"),
    RDS("rds", "rds", "rds.Service", "rds"),
    WANGYI_CLOUD("netease", "netease", "netease.Service", "netease"),
    CLOUD_DESK("cloud", "cloud", "cloud.Service", "cloud");

    public String pageName;
    public String servicePageName;
    public String serviceName;
    public String clientId;

    MediaEnum(String pageName, String servicePageName, String serviceName, String clientId) {
        this.pageName = pageName;
        this.servicePageName = servicePageName;
        this.serviceName = serviceName;
        this.clientId = clientId;
    }
}
