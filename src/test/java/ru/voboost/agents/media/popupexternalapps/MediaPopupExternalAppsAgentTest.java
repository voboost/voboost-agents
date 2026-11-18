package ru.voboost.agents.media.popupexternalapps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link MediaPopupExternalAppsIslandMetadataPolicy}, the Android-free normalization
 * used by {@link MediaPopupExternalAppsAgent}. The IsLandMediaClient hooks,
 * MediaSession access and rendering are exercised on-device.
 */
class MediaPopupExternalAppsAgentTest {

    @Test
    void sanitizeStripsControlCharactersAndTrims() {
        assertEquals(
                "Title", MediaPopupExternalAppsIslandMetadataPolicy.sanitize("\u0000Title\u0007"));
        assertEquals(
                "Artist - Song",
                MediaPopupExternalAppsIslandMetadataPolicy.sanitize(" Artist - Song "));
    }

    @Test
    void sanitizeToleratesNullAndEmpty() {
        assertEquals("", MediaPopupExternalAppsIslandMetadataPolicy.sanitize(null));
        assertEquals("", MediaPopupExternalAppsIslandMetadataPolicy.sanitize(""));
    }

    @Test
    void trackKeyJoinsIdentityFields() {
        assertEquals(
                "com.example|42|Song|Artist",
                MediaPopupExternalAppsIslandMetadataPolicy.trackKey(
                        "com.example", "42", "Song", "Artist"));
    }

    @Test
    void resolvesStockRenderMethodsInheritedFromIslandClient() throws Exception {
        Method method =
                MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                        ChildStockClient.class, "requestAttachIsland", Item.class);

        assertEquals(ParentStockClient.class, method.getDeclaringClass());
    }

    public static final class Item {}

    public static class ParentStockClient {
        public boolean requestAttachIsland(Item item) {
            return true;
        }
    }

    public static final class ChildStockClient extends ParentStockClient {}
}
