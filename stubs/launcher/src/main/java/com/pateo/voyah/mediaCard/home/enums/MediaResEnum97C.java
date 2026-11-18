package com.pateo.voyah.mediaCard.home.enums;

import com.pateo.voyah.mediaCard.home.inter.MediaBeanInter;
import com.qinggan.media.helper.MediaEnum;

public enum MediaResEnum97C implements MediaBeanInter {
    WE_CAR(MediaEnum.WECAR_FLOW),
    BT_MUSIC(MediaEnum.BT_MUSIC),
    USB_MUSIC(MediaEnum.USB_MUSIC),
    LOCAL_RADIO(MediaEnum.LOCAL_RADIO);

    private final MediaEnum mediaEnum;

    MediaResEnum97C(MediaEnum mediaEnum) {
        this.mediaEnum = mediaEnum;
    }

    @Override
    public int getIconId() {
        return 1;
    }

    @Override
    public MediaEnum getMediaEnum() {
        return mediaEnum;
    }

    @Override
    public int getNameId() {
        return 1;
    }
}
