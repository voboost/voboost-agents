package com.qinggan.app.island;

import com.qinggan.app.islandsdk.IslandClient;

import java.util.ArrayList;

/**
 * Retained BaseIslandCenter mIslandClients ownership; bus/view plumbing stays outside this fixture.
 */
public abstract class BaseIslandCenter {
    protected final ArrayList<IslandClient> mIslandClients = new ArrayList<>();
}
