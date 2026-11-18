package com.qinggan.media.helper;

import android.text.TextUtils;

/*
 * media-enum fixture (chains: media-apps and media-popup-external-apps)
 * of the locked MediaEnum from qgmedia-4bc4c964d939-free-09-chinese-
 * 20260106-6.0.3: the enum identity set (including the WECAR_FLOW/DAB
 * id 15 collision, source line 18-19), getMediaEnumBySt (line 37) and
 * getMediaEnumById (line 46) and isEmpty (line 55) keep VERBATIM bodies.
 * The OEM service/page name constants are boundary-adapted to plain
 * strings (the browser helpers are not part of this chain).
 */
public enum MediaEnum {
    NO(-1, "", -1, "no", "no", "no"),
    BT_MUSIC(0, "bt_browser", 4, "", "com.qinggan.media", ""),
    SYSTEM_BT_MUSIC(11, "bt_browser", -2, "", "com.android.bluetooth", "bt_browser"),
    USB_MUSIC(1, "usb_browser", 3, "com.qinggan.media.usbmusic", "com.qinggan.media", "com.qinggan.media.usbmusic"),
    KW_MUSIC(4, "kw_browser", 3, "com.qinggan.media.kwmusic", "com.qinggan.media", "com.qinggan.media.kwmusic"),
    LOCAL_RADIO(6, "radio_browser", 21, "com.qinggan.media.radio", "com.qinggan.media", "com.qinggan.media.radio"),
    XMLA_MUSIC(5, "xmly_browser", 3, "com.qinggan.media.hmly", "com.qinggan.media", "com.qinggan.media.hmly"),
    RADIO_YUNTING(14, "cloudlisten_browser", 3, "com.qinggan.cloudlisten", "com.qinggan.media", "com.qinggan.cloudlisten"),
    LOCAL_VIDEO(8, "", 3, "com.qinggan.usbvideo", "com.qinggan.media", "com.qinggan.usbvideo"),
    WECAR_FLOW(15, "wecar_browser", 3, "com.qinggan.wecar", "com.qinggan.media", "com.qinggan.wecar"),
    DAB(15, "dab_browser", 3, "com.qinggan.dab", "com.qinggan.media", "com.qinggan.dab");

    public String clientId;
    public int mediaId;
    public String pageName;
    public String serviceName;
    public String servicePageName;
    public int streamType;

    MediaEnum(int i, String str, int i2, String str2, String str3, String str4) {
        this.mediaId = i;
        this.serviceName = str;
        this.streamType = i2;
        this.pageName = str2;
        this.servicePageName = str3;
        this.clientId = str4;
    }

    /** VERBATIM observable (source line 37). */
    public static MediaEnum getMediaEnumBySt(String str) {
        for (MediaEnum mediaEnum : values()) {
            if (TextUtils.equals(str, mediaEnum.toString())) {
                return mediaEnum;
            }
        }
        return NO;
    }

    /** VERBATIM observable (source line 46): the WECAR_FLOW/DAB id-15 pick. */
    public static MediaEnum getMediaEnumById(int i) {
        for (MediaEnum mediaEnum : values()) {
            if (i == mediaEnum.mediaId) {
                return mediaEnum;
            }
        }
        return NO;
    }

    /** VERBATIM observable (source line 55). */
    public static boolean isEmpty(MediaEnum mediaEnum) {
        return NO.equals(mediaEnum) || mediaEnum == null;
    }
}
