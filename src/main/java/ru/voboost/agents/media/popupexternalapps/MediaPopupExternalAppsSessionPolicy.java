package ru.voboost.agents.media.popupexternalapps;

import ru.voboost.agents.*;

/**
 * Pure selection/dedupe policy over an immutable external-media snapshot.
 *
 * <p>The popup runtime must not decide eligibility inline inside Android
 * callbacks: every callback marshals a {@link Snapshot}, and this pure policy
 * produces the bounded decision (dedupe, show, or pass). The production agent
 * behavior is preserved exactly:
 *
 * <ul>
 *   <li>a snapshot is eligible only when it is playing, has media usage and
 *       carries a non-empty title;
 *   <li>the first eligible session in list order wins (the production
 *       evaluateSessions picks the first playing media session);
 *   <li>the winner's track key dedupes against the last shown key:
 *       an equal key never re-shows, any other key shows.
 * </ul>
 *
 * <p>Host tests exercise real policy semantics; device probe gates
 * (MediaSessionManager access on A9, artwork, OEM priority interplay) stay
 * the documented runtime boundary.
 */
public final class MediaPopupExternalAppsSessionPolicy {

    /** Immutable external session snapshot supplied by the runtime. */
    public interface Session {
        boolean isPlaying();

        /** AudioAttributes.USAGE_MEDIA == 1, resolved by the caller. */
        boolean isMediaUsage();

        /** Title after null/empty fallback (TITLE then DISPLAY_TITLE). */
        String title();

        String artist();

        String packageName();

        String mediaId();
    }

    /** Immutable ordered snapshot of all active sessions. */
    public interface Snapshot {

        java.util.List<Session> sessions();
    }

    /** Bounded decision for one evaluate pass. */
    public static final class Decision {
        public static final Decision NONE = new Decision(null, false);

        private final String trackKey;
        private final boolean show;

        private Decision(String trackKey, boolean show) {
            this.trackKey = trackKey;
            this.show = show;
        }

        /** The winning session's dedupe key, or null when nothing is eligible. */
        public String trackKey() {
            return trackKey;
        }

        /** True iff the popup must be (re)shown for the winner. */
        public boolean show() {
            return show;
        }

        static Decision deduplicated(String trackKey) {
            return new Decision(trackKey, false);
        }

        static Decision show(String trackKey) {
            return new Decision(trackKey, true);
        }
    }

    private MediaPopupExternalAppsSessionPolicy() {}

    /**
     * Picks the first eligible session of {@code snapshot}, dedupes against
     * {@code lastShownKey} with the production track-key contract, and returns
     * the bounded decision. A snapshot without an eligible session yields
     * {@link Decision#NONE} regardless of the last shown key.
     */
    public static Decision evaluate(Snapshot snapshot, String lastShownKey) {
        if (snapshot == null) return Decision.NONE;
        java.util.List<Session> sessions = snapshot.sessions();
        if (sessions == null) return Decision.NONE;
        Session winner = null;
        for (Session session : sessions) {
            if (session == null) continue;
            if (!session.isPlaying() || !session.isMediaUsage()) continue;
            if (session.title() == null || session.title().trim().isEmpty()) continue;
            winner = session;
            break;
        }
        if (winner == null) return Decision.NONE;
        String key =
                MediaPopupExternalAppsIslandMetadataPolicy.trackKey(
                        winner.packageName(), winner.mediaId(), winner.title(), winner.artist());
        if (key.equals(lastShownKey)) return Decision.deduplicated(key);
        return Decision.show(key);
    }
}
