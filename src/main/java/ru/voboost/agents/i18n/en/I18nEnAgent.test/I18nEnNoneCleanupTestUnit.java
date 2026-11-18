package ru.voboost.agents.i18n.en;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class I18nEnNoneCleanupTestUnit {
    private static final class Platform implements I18nEnNoneCleanup.Platform {
        final I18nEnNoneCleanup.Snapshot[] observations;
        int reads;
        long elapsed;

        Platform(I18nEnNoneCleanup.Snapshot... observations) {
            this.observations = observations;
        }

        public I18nEnNoneCleanup.Snapshot read() {
            return observations[Math.min(reads++, observations.length - 1)];
        }

        public long now() {
            return elapsed;
        }

        public void pause(long millis) {
            elapsed += millis;
        }
    }

    private static I18nEnNoneCleanup.Snapshot snapshot(int user, String tags) {
        return new I18nEnNoneCleanup.Snapshot(user, user, tags, tags, tags);
    }

    @Test
    void readOnlyCleanupConfirmsRussianEnglishAndChineseWithoutRequestingAnUpdate()
            throws Exception {
        for (String tags : new String[] {"ru-RU,en", "en-US,zh-CN", "zh-CN,en"}) {
            Platform platform = new Platform(snapshot(10, tags));
            I18nEnNoneCleanup.Result result = I18nEnNoneCleanup.run(platform, 1000);
            assertTrue(result.confirmed);
            assertEquals(2, platform.reads);
            JSONObject wire = new JSONObject(result.json());
            assertFalse(wire.getBoolean("updateRequested"));
            assertEquals(tags, wire.getString("actualLocales"));
            assertEquals(tags, wire.getString("persistedLocales"));
            assertEquals(10, wire.getInt("userId"));
        }
    }

    @Test
    void userOrLocaleRaceRequiresTwoNewConsistentObservations() throws Exception {
        Platform platform =
                new Platform(
                        snapshot(0, "en"),
                        new I18nEnNoneCleanup.Snapshot(0, 10, "en", "ru-RU", "en"),
                        snapshot(10, "ru-RU,en"),
                        snapshot(10, "ru-RU,en"));
        I18nEnNoneCleanup.Result result = I18nEnNoneCleanup.run(platform, 1000);
        assertTrue(result.confirmed);
        assertEquals(4, platform.reads);
        assertEquals("ru-RU,en", result.observed.actual);
        assertEquals(10, result.observed.user);
    }

    @Test
    void missingPersistenceAndUnsupportedLocaleCannotProduceCleanupProof() throws Exception {
        for (I18nEnNoneCleanup.Snapshot invalid :
                new I18nEnNoneCleanup.Snapshot[] {
                    new I18nEnNoneCleanup.Snapshot(0, 0, "ru-RU", "ru-RU", null),
                    new I18nEnNoneCleanup.Snapshot(0, 0, "en", "en", "zh-CN"),
                    snapshot(0, "zz-ZZ"),
                    snapshot(0, "en\"injection")
                }) {
            I18nEnNoneCleanup.Result result = I18nEnNoneCleanup.run(new Platform(invalid), 300);
            assertFalse(result.confirmed);
            assertEquals("observation-timeout", result.status);
            assertFalse(new JSONObject(result.json()).getBoolean("updateRequested"));
        }
    }
}
