package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.Test;

class MediaAppsSelectionPolicyTest {
    private static final MediaAppsAppCatalog.Entry LOCAL =
            new MediaAppsAppCatalog.Entry(
                    "com.example.local", "LocalService", "LocalLaunch", "Local", 1L);
    private static final MediaAppsAppCatalog.Entry SHARED =
            new MediaAppsAppCatalog.Entry(
                    "com.example.shared", "SharedService", "SharedLaunch", "Shared", 1L);

    @Test
    void exactSharedPackageWinsFromCurrentGeneration() {
        MediaAppsAppCatalog current =
                MediaAppsAppCatalog.create(3, Arrays.asList(LOCAL, SHARED), Locale.ROOT);

        MediaAppsAppCatalog.Entry selected =
                MediaAppsSelectionPolicy.reconcile(current, LOCAL, SHARED.packageName());

        assertSame(current.find(SHARED.packageName()), selected);
    }

    @Test
    void unavailableOrUnreadableSharedValueRetainsValidLocalPackage() {
        MediaAppsAppCatalog.Entry refreshedLocal =
                new MediaAppsAppCatalog.Entry(
                        LOCAL.packageName(), "UpdatedService", "UpdatedLaunch", "Updated", 2L);
        MediaAppsAppCatalog current =
                MediaAppsAppCatalog.create(
                        4, Collections.singletonList(refreshedLocal), Locale.ROOT);

        assertSame(refreshedLocal, MediaAppsSelectionPolicy.reconcile(current, LOCAL, null));
        assertSame(
                refreshedLocal,
                MediaAppsSelectionPolicy.reconcile(current, LOCAL, "com.example.missing"));
    }

    @Test
    void absentLocalAndSharedPackagesUseOemFallback() {
        MediaAppsAppCatalog current =
                MediaAppsAppCatalog.create(
                        5, Collections.<MediaAppsAppCatalog.Entry>emptyList(), Locale.ROOT);

        assertNull(MediaAppsSelectionPolicy.reconcile(current, LOCAL, SHARED.packageName()));
        assertEquals(0, current.apps().size());
    }
}
