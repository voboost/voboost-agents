package com.qinggan.app.islandsdk;

/*
 * island fixture (chain: media-popup-external-apps): the stock IslandClient
 * implements this interface; the production agent resolves
 * requestAttachIsland/requestDetachIsland(IslandItem) through the public
 * hierarchy, so the interface pins those shapes verbatim.
 */
public interface IRequestIslandImpl {

    boolean requestAttachIsland(IslandItem islandItem);

    boolean requestDetachIsland(IslandItem islandItem);
}
