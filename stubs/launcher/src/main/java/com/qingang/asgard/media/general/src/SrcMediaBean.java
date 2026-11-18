package com.qingang.asgard.media.general.src;

import com.qinggan.media.helper.MediaEnum;

public final class SrcMediaBean {
    private final MediaResEnum mediaResEnum;

    public SrcMediaBean(MediaResEnum mediaResEnum) {
        this.mediaResEnum = mediaResEnum;
    }

    public MediaResEnum getMediaResEnum() {
        return mediaResEnum;
    }

    public MediaEnum getMediaEnum() {
        return mediaResEnum.mediaEnum;
    }
}
