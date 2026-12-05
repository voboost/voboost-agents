package com.pateo.voyah.mediaLand.isLand.view;

import android.content.Context;
import android.widget.ImageView;
import android.widget.TextView;

import com.qinggan.app.islandsdk.IslandClient;
import com.qinggan.app.islandsdk.IslandItem;
import com.qinggan.media.helper.MediaEnum;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/*
 * media-popup fixture (chain: media-popup-external-apps) of the locked
 * IsLandMediaClient from Island-02ce0b1edae9-free-09-chinese-20260106-
 * 6.0.3: init(Context) (source line 133, the OEM original always runs),
 * the OEM-package reqIsLand (line 182) and the public onLandShow
 * (line 268) / hideView (line 383) keep their exact shapes; the OEM
 * media-info listener and the 3000 ms Handler cadence are boundary
 * adapters recorded synchronously (no real views or bus on the JVM lane).
 */
public class IsLandMediaClient extends IslandClient {

    /** Captures reqIsLand invocations with the source enum identity. */
    public static final List<String> REQ_ISLAND_CALLS = new CopyOnWriteArrayList<String>();

    /** Captures onLandShow invocations (the stock popup show path). */
    public static final List<String> ON_LAND_SHOW_CALLS = new CopyOnWriteArrayList<String>();

    /** Captures hideView invocations (the stock popup hide path). */
    public static final List<String> HIDE_CALLS = new CopyOnWriteArrayList<String>();

    /** Boundary record of the stock 3000 ms attach/detach cadence. */
    public static final List<String> ISLAND_LIFECYCLE_LINE = new CopyOnWriteArrayList<String>();

    private IslandItem islandItem;
    private ImageView mediaIcon;
    private TextView mediaName;
    private TextView mediaSinger;
    private MediaEnum curMediaEnum;
    private IslandItem currentIslandItem;

    private void updateUI(com.qinggan.media.helper.base.bean.QinMediaInfo info) {
        mediaName.setText("stock");
        mediaIcon.setImageResource(
                mContext.getResources()
                        .getIdentifier("medialand_icon", "drawable", mContext.getPackageName()));
    }

    public IslandItem getCurrentIslandItem(String clientId) {
        return currentIslandItem;
    }

    @Override
    public boolean requestAttachIsland(IslandItem item) {
        boolean accepted = super.requestAttachIsland(item);
        if (accepted) currentIslandItem = item;
        return accepted;
    }

    public boolean isIslandItemAttach(IslandItem item) {
        return currentIslandItem == item;
    }

    @Override
    public boolean requestDetachIsland(IslandItem item) {
        boolean accepted = super.requestDetachIsland(item);
        if (accepted && currentIslandItem == item) currentIslandItem = null;
        return accepted;
    }

    /** VERBATIM shape (source line 133): public init, OEM body priority. */
    public void init(Context context) {
        super.init(context);
        IslandItem islandItem = new IslandItem();
        this.islandItem = islandItem;
        islandItem.setHeight(70);
        islandItem.setWidth(480);
        islandItem.setType("MEDIA");
        this.mediaIcon = new ImageView(context);
        this.mediaName = new TextView(context);
        this.mediaSinger = new TextView(context);
    }

    /**
     * VERBATIM shape (source line 182): OEM-package source show. The stock dedupe (same enum, equal
     * info) is preserved as the observable gate; the QinMediaInfo equality probe is a boundary
     * adapter tied to the recorded info identity.
     */
    void reqIsLand(MediaEnum mediaEnum, Object qinMediaInfo) {
        REQ_ISLAND_CALLS.add(String.valueOf(mediaEnum));
        if (qinMediaInfo == null || MediaEnum.isEmpty(mediaEnum)) return;
        if (mediaEnum == this.curMediaEnum && qinMediaInfo == lastInfo) {
            return;
        }
        this.curMediaEnum = mediaEnum;
        this.lastInfo = qinMediaInfo;
        onLandShow(qinMediaInfo);
    }

    private Object lastInfo;

    /** VERBATIM shape (source line 268): public stock popup show. */
    public void onLandShow(Object qinMediaInfo) {
        ON_LAND_SHOW_CALLS.add(String.valueOf(curMediaEnum));
        ISLAND_LIFECYCLE_LINE.add("attach");
    }

    /** VERBATIM shape (source line 383): public stock popup hide. */
    public void hideView() {
        HIDE_CALLS.add("hide");
        ISLAND_LIFECYCLE_LINE.add("detach");
    }

    /** Stock-internal accessors the chain asserts against. */
    public TextView getMediaName() {
        return mediaName;
    }

    public TextView getMediaSinger() {
        return mediaSinger;
    }

    public ImageView getMediaIcon() {
        return mediaIcon;
    }

    public IslandItem getIslandItem() {
        return islandItem;
    }

    /** Fixes the stock source enum the next reqIsLand will compare to. */
    public void setCurMediaEnum(MediaEnum curMediaEnum) {
        this.curMediaEnum = curMediaEnum;
    }
}
