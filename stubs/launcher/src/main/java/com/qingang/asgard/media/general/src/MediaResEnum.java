package com.qingang.asgard.media.general.src;

import com.qinggan.media.helper.MediaEnum;

public enum MediaResEnum {
    WECAR_MEDIA(MediaEnum.WECAR_FLOW),
    BT_MUSIC(MediaEnum.BT_MUSIC),
    USB_MUSIC1(MediaEnum.USB_MUSIC),
    LOCAL_RADIO(MediaEnum.LOCAL_RADIO),
    RSD(MediaEnum.RDS);

    public final MediaEnum mediaEnum;

    MediaResEnum(MediaEnum mediaEnum) {
        this.mediaEnum = mediaEnum;
    }
}
