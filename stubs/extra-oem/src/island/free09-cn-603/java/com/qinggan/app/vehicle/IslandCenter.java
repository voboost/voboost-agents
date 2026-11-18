package com.qinggan.app.vehicle;

import com.qinggan.app.island.BaseIslandCenter;
import com.qinggan.app.islandsdk.IslandClient;

/** Retained non-creating singleton accessor used by late agent admission. */
public final class IslandCenter extends BaseIslandCenter {
    private static IslandCenter instance;

    public static IslandCenter getInstance() {
        return instance;
    }

    public static void setClientsForTest(IslandClient... clients) {
        instance = new IslandCenter();
        java.util.Collections.addAll(instance.mIslandClients, clients);
    }

    public static void resetForTest() {
        instance = null;
    }
}
