package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class MediaAppsEnumBridgeTest {
    @Test
    void selectsByServiceComponentAndRestoresEveryCapturedDefault() {
        resetFixture();
        MediaAppsEnumBridge bridge = new MediaAppsEnumBridge(FakeMediaEnum.class);
        MediaAppsAppCatalog.Entry entry =
                new MediaAppsAppCatalog.Entry(
                        "org.example.player",
                        "org.example.player/.BrowseService",
                        "org.example.player/.MainActivity",
                        "Player",
                        1L);

        bridge.select(entry);

        assertSame(entry, bridge.selected());
        assertEquals("org.example.player", FakeMediaEnum.WECAR_FLOW.pageName);
        assertEquals("org.example.player", FakeMediaEnum.WECAR_FLOW.servicePageName);
        assertEquals("org.example.player.BrowseService", FakeMediaEnum.WECAR_FLOW.serviceName);
        assertEquals("android.media.AudioManager", FakeMediaEnum.WECAR_FLOW.clientId);

        bridge.restore();

        assertNull(bridge.selected());
        assertEquals("com.tencent.wecarflow", FakeMediaEnum.WECAR_FLOW.pageName);
        assertEquals("com.tencent.wecarflow", FakeMediaEnum.WECAR_FLOW.servicePageName);
        assertEquals("com.tencent.wecarflow.MediaBrowser", FakeMediaEnum.WECAR_FLOW.serviceName);
        assertEquals("wecar-client", FakeMediaEnum.WECAR_FLOW.clientId);
    }

    private static void resetFixture() {
        FakeMediaEnum.WECAR_FLOW.pageName = "com.tencent.wecarflow";
        FakeMediaEnum.WECAR_FLOW.servicePageName = "com.tencent.wecarflow";
        FakeMediaEnum.WECAR_FLOW.serviceName = "com.tencent.wecarflow.MediaBrowser";
        FakeMediaEnum.WECAR_FLOW.clientId = "wecar-client";
    }

    private enum FakeMediaEnum {
        WECAR_FLOW;

        public String pageName;
        public String servicePageName;
        public String serviceName;
        public String clientId;
    }
}
