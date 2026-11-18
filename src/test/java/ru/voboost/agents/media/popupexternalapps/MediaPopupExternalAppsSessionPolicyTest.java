package ru.voboost.agents.media.popupexternalapps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsSessionPolicy.Decision;
import ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsSessionPolicy.Session;
import ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsSessionPolicy.Snapshot;

/**
 * Real policy coverage of the external-popup selection/dedupe over host
 * fixtures: active/inactive session, pause/resume, track change, removal,
 * duplicate bursts and an unsupported probe. Device gates (MediaSessionManager
 * access on A9, artwork, OEM island priority) remain the documented runtime
 * boundary.
 */
class MediaPopupExternalAppsSessionPolicyTest {

    private static final class Fixture implements Session {
        final String pkg;
        final String mediaId;
        final String title;
        final String artist;
        final boolean playing;
        final boolean mediaUsage;

        Fixture(
                String pkg,
                String mediaId,
                String title,
                String artist,
                boolean playing,
                boolean mediaUsage) {
            this.pkg = pkg;
            this.mediaId = mediaId;
            this.title = title;
            this.artist = artist;
            this.playing = playing;
            this.mediaUsage = mediaUsage;
        }

        @Override
        public boolean isPlaying() {
            return playing;
        }

        @Override
        public boolean isMediaUsage() {
            return mediaUsage;
        }

        @Override
        public String title() {
            return title;
        }

        @Override
        public String artist() {
            return artist;
        }

        @Override
        public String packageName() {
            return pkg;
        }

        @Override
        public String mediaId() {
            return mediaId;
        }
    }

    private static Snapshot snapshot(final Session... sessions) {
        return new Snapshot() {
            @Override
            public List<Session> sessions() {
                return new ArrayList<Session>(Arrays.asList(sessions));
            }
        };
    }

    @Test
    void activeSessionShowsAndBecomesTheLastShownKey() {
        Fixture music = new Fixture("ru.yandex.music", "42", "Song", "Artist", true, true);
        Decision first = evaluate(snapshot(music), null);
        assertTrue(first.show());
        assertEquals(trackKeyOf(music), first.trackKey());

        // Pause: no eligible session regardless of the shown key.
        Fixture paused = new Fixture("ru.yandex.music", "42", "Song", "Artist", false, true);
        Decision pausedDecision = evaluate(snapshot(paused), first.trackKey());
        assertEquals(Decision.NONE, pausedDecision);
        assertFalse(pausedDecision.show());
        assertNullTrackKey(pausedDecision);

        // Resume of the SAME track dedupes: the last shown key is retained.
        Decision resumed = evaluate(snapshot(music), first.trackKey());
        assertFalse(resumed.show());
        assertEquals(trackKeyOf(music), resumed.trackKey());
    }

    @Test
    void trackChangeShowsAndDuplicateBurstDeduplicates() {
        Fixture first = new Fixture("ru.yandex.music", "42", "Song", "Artist", true, true);
        String shownKey = trackKeyOf(first);

        assertFalse(evaluate(snapshot(first), shownKey).show(), "same track never re-shows");

        Fixture next = new Fixture("ru.yandex.music", "43", "Next", "Artist", true, true);
        Decision changed = evaluate(snapshot(next), shownKey);
        assertTrue(changed.show());
        assertEquals(trackKeyOf(next), changed.trackKey());

        // A burst of the same new track after the show dedupes again.
        assertFalse(evaluate(snapshot(next), changed.trackKey()).show());
    }

    @Test
    void removalYieldsNoWinnerAndKeepsDecisionNone() {
        Fixture music = new Fixture("ru.yandex.music", "42", "Song", "Artist", true, true);
        String shownKey = trackKeyOf(music);

        // The session vanished: an empty snapshot is NONE, not a re-show.
        Decision removed = evaluate(snapshot(), shownKey);
        assertEquals(Decision.NONE, removed);
        assertNullTrackKey(removed);

        // A re-added identical track still dedupes against the shown key:
        // the agent never re-pops the same track after a removal race.
        assertFalse(evaluate(snapshot(music), shownKey).show());
    }

    @Test
    void firstEligibleSessionWinsInListOrder() {
        Fixture other = new Fixture("com.other.player", "1", "Other", "X", true, true);
        Fixture mine = new Fixture("ru.yandex.music", "42", "Song", "Artist", true, true);
        Decision forward = evaluate(snapshot(other, mine), null);
        assertTrue(forward.show());
        assertEquals(trackKeyOf(other), forward.trackKey());

        Decision reversed = evaluate(snapshot(mine, other), null);
        assertTrue(reversed.show());
        assertEquals(trackKeyOf(mine), reversed.trackKey());
    }

    @Test
    void unsupportedProbesFailClosedWithoutAWinner() {
        String shownKey = "shown";
        // Non-media usage (e.g. navigation/voice) is never eligible.
        Decision usage =
                evaluate(snapshot(new Fixture("com.nav", "1", "Route", "", true, false)), shownKey);
        assertEquals(Decision.NONE, usage);
        // Paused session is never eligible.
        Decision paused =
                evaluate(
                        snapshot(new Fixture("com.paused", "1", "Song", "A", false, true)),
                        shownKey);
        assertEquals(Decision.NONE, paused);
        // Title-less sessions never win even when playing with media usage.
        Decision titleless =
                evaluate(
                        snapshot(new Fixture("com.titleless", "1", "", "A", true, true)), shownKey);
        assertEquals(Decision.NONE, titleless);
        // Null/empty snapshots fail closed.
        assertEquals(Decision.NONE, evaluate(null, shownKey));
        assertEquals(Decision.NONE, evaluate(emptySnapshot(), shownKey));
    }

    private static Decision evaluate(Snapshot snapshot, String lastShownKey) {
        return MediaPopupExternalAppsSessionPolicy.evaluate(snapshot, lastShownKey);
    }

    private static Snapshot emptySnapshot() {
        return snapshot();
    }

    private static String trackKeyOf(Fixture fixture) {
        return MediaPopupExternalAppsIslandMetadataPolicy.trackKey(
                fixture.pkg, fixture.mediaId, fixture.title, fixture.artist);
    }

    private static void assertNullTrackKey(Decision decision) {
        assertTrue(decision.trackKey() == null, "NONE carries no track key");
        assertFalse(decision.show());
    }
}
