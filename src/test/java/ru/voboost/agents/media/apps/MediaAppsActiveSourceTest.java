package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Pure-JVM lifecycle coverage for the cross-agent active-source seam. */
class MediaAppsActiveSourceTest {

    private static final class MemoryBackend implements MediaAppsActiveSource.Backend {
        String stored;

        @Override
        public String get(String owner, String key) {
            assertEquals("media-apps", owner);
            assertEquals("media-selected-package", key);
            return stored;
        }

        @Override
        public boolean set(String owner, String key, String value) {
            assertEquals("media-apps", owner);
            assertEquals("media-selected-package", key);
            // The clear path stores an empty string: a real backend records
            // the write (returns true) even though the value holds no package.
            stored = value;
            return true;
        }

        @Override
        public boolean clearIf(String owner, String key, String expected) {
            if (!expected.equals(stored)) return false;
            stored = "";
            return true;
        }
    }

    private static final class FailingBackend implements MediaAppsActiveSource.Backend {
        @Override
        public String get(String owner, String key) {
            throw new IllegalStateException("backend-unavailable");
        }

        @Override
        public boolean set(String owner, String key, String value) {
            throw new IllegalStateException("backend-unavailable");
        }
    }

    @Test
    void publishResolveRoundTripAndBlankRejection() {
        MemoryBackend backend = new MemoryBackend();
        MediaAppsActiveSource source = MediaAppsActiveSource.over(backend);

        assertNull(source.resolve());
        assertTrue(source.publish("  ru.test.media "));
        assertEquals("ru.test.media", source.resolve());
        assertFalse(source.publish(""));
        assertFalse(source.publish(null));
        assertEquals("ru.test.media", source.resolve(), "blank publish must not clear");
    }

    @Test
    void clearDropsSelectionIdempotently() {
        MemoryBackend backend = new MemoryBackend();
        MediaAppsActiveSource source = MediaAppsActiveSource.over(backend);
        source.publish("ru.test.media");

        assertTrue(source.clear());
        assertNull(source.resolve());
        assertTrue(source.clear(), "second clear is a no-op success");
        assertNull(source.resolve());
    }

    @Test
    void readNormalizesBlankAndAbsentToNull() {
        MediaAppsActiveSource blank =
                MediaAppsActiveSource.over(
                        new MediaAppsActiveSource.Backend() {
                            @Override
                            public String get(String owner, String key) {
                                return "   ";
                            }

                            @Override
                            public boolean set(String owner, String key, String value) {
                                return true;
                            }
                        });
        assertNull(blank.resolve());
    }

    @Test
    void failingBackendFailsClosedToInert() {
        MediaAppsActiveSource source = MediaAppsActiveSource.over(new FailingBackend());
        assertNull(source.resolve());
        assertFalse(source.publish("ru.test.media"), "failing set must report false");
        // resolve() fail-closed reads as "nothing published", so clear() is a
        // successful no-op on a dead backend — never a crash, never a write.
        assertTrue(source.clear());
    }

    @Test
    void constructorRejectsNullBackend() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        MediaAppsActiveSource.over(null);
                    }
                });
    }

    @Test
    void conditionalClearPreservesNewerConcurrentChoice() {
        MemoryBackend backend = new MemoryBackend();
        MediaAppsActiveSource source = MediaAppsActiveSource.over(backend);
        source.publish("old.app");
        source.publish("new.app");
        assertFalse(source.clearIf("old.app"));
        assertEquals("new.app", source.resolve());
        assertTrue(source.clearIf("new.app"));
        assertNull(source.resolve());
    }
}
