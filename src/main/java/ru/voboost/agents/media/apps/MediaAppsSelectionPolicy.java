package ru.voboost.agents.media.apps;

import ru.voboost.agents.*;

/** Pure selection adoption policy shared by both physical media agents. */
final class MediaAppsSelectionPolicy {
    private MediaAppsSelectionPolicy() {}

    /**
     * Prefer an exact shared package from this catalog generation. Otherwise
     * retain the exact local package when it still exists, or fall back to OEM
     * state ({@code null}). Returned entries always belong to {@code catalog}.
     */
    static MediaAppsAppCatalog.Entry reconcile(
            MediaAppsAppCatalog catalog,
            MediaAppsAppCatalog.Entry localSelection,
            String sharedPackage) {
        if (catalog == null) return null;
        if (sharedPackage != null && !sharedPackage.isEmpty()) {
            MediaAppsAppCatalog.Entry shared = catalog.find(sharedPackage);
            if (shared != null) return shared;
        }
        if (localSelection != null) {
            return catalog.find(localSelection.packageName());
        }
        return null;
    }
}
