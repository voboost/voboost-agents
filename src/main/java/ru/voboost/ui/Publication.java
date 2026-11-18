package ru.voboost.ui;

import java.util.List;

/**
 * Identity of a core publication into {@link State}. Show.publish creates one
 * per publish call; State keeps the publication together with its mount and
 * its event registrations, so a stale registration close can never remove a
 * replacement publication and a replacement retires exactly the previous
 * publication's event wiring (review-tail A1).
 */
final class Publication {
    final Mount mount;
    final long identity;
    final List<Registration> wiring;

    Publication(Mount mount, long identity, List<Registration> wiring) {
        this.mount = mount;
        this.identity = identity;
        this.wiring = wiring;
    }

    /** Occupies the same key (owner/surface/tab/anchor) as the other mount. */
    boolean sameKey(Mount other) {
        return mount.owner().equals(other.owner())
                && mount.surface().equals(other.surface())
                && java.util.Objects.equals(mount.tab(), other.tab())
                && java.util.Objects.equals(mount.anchor(), other.anchor());
    }

    void closeWiring() {
        // Best-effort: one failed handle must not abort the retirement of the
        // rest of the previous publication's wiring. Wiring may be null for
        // set()-created publications (desired-document reconcile).
        if (wiring == null) {
            return;
        }
        for (int i = 0; i < wiring.size(); i++) {
            try {
                wiring.get(i).close();
            } catch (RuntimeException ignored) {
                // keep closing the remaining handles
            }
        }
        wiring.clear();
    }
}
