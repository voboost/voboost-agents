package com.pateo.voyah.mediaCard.home.view.mediaTab;

import java.util.List;

import com.pateo.voyah.mediaCard.home.inter.MediaBeanInter;

public abstract class MediaTabAdapterV1 {
    public void fillData(List<MediaBeanInter> rows) {}

    public final class MediaTabHolder {
        private MediaBeanInter mediaBean;

        public void bindView(int position) {}
    }
}
