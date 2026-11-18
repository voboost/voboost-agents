package com.pateo.voyah.mediaCard.bean;

import com.pateo.voyah.mediaCard.home.enums.MediaResEnum;
import com.qinggan.media.helper.MediaEnum;

public final class SrcMediaBean {
    private final MediaResEnum mediaResEnum;

    public SrcMediaBean(MediaResEnum mediaResEnum) {
        this.mediaResEnum = mediaResEnum;
    }

    public MediaEnum getMediaEnum() {
        return mediaResEnum.getMediaEnum();
    }
}
