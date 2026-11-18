package com.qinggan.app.islandsdk;

import android.content.Context;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/*
 * island fixture (chain: media-popup-external-apps) of the stock
 * islandsdk IslandClient from Island-02ce0b1edae9-free-09-chinese-
 * 20260106-6.0.3: requestAttachIsland/requestDetachIsland are the public
 * hierarchy methods (source lines 36/52) the production agent resolves;
 * the real QGBus/island-server plumbing is a boundary adapter recorded
 * here instead of sent across the process border.
 */
public abstract class IslandClient implements IRequestIslandImpl {

    /** Every attach/detach request this process made, in order. */
    public static final List<String> ISLAND_REQUESTS = new CopyOnWriteArrayList<String>();

    protected Context mContext;

    @Override
    public boolean requestAttachIsland(IslandItem islandItem) {
        ISLAND_REQUESTS.add("attach:" + islandItem.getType());
        return true;
    }

    @Override
    public boolean requestDetachIsland(IslandItem islandItem) {
        ISLAND_REQUESTS.add("detach:" + islandItem.getType());
        return true;
    }

    public void init(Context context) {
        this.mContext = context;
    }

    public Context getContext() {
        return mContext;
    }
}
