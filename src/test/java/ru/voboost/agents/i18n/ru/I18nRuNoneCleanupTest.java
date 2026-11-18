package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class I18nRuNoneCleanupTest {
    private static final class Fake implements I18nRuNoneCleanup.Platform {
        String actual;
        String persisted;
        String after;
        int user;
        int userAfter;
        int updates;
        int persists;
        int reads;
        int failReads;
        int providerDelay;
        long time;
        boolean ignoreUpdate;
        boolean sameConfigOnly;

        Fake(String locale) {
            actual = persisted = locale;
        }

        @Override
        public I18nRuNoneCleanup.Snapshot read() throws Exception {
            reads++;
            if (failReads-- > 0) throw new Exception("binder pending");
            if (providerDelay > 0 && --providerDelay == 0) persisted = actual;
            return new I18nRuNoneCleanup.Snapshot(
                    user, userAfter, actual, after == null ? actual : after, persisted);
        }

        @Override
        public void english(int id) {
            assertEquals(user, id);
            updates++;
            if (!ignoreUpdate) {
                actual = "en";
                if (providerDelay == 0) persisted = actual;
            }
        }

        @Override
        public void persistCurrent(int id, String expectedTags) throws Exception {
            assertEquals(user, id);
            assertEquals(actual, expectedTags);
            if (sameConfigOnly) {
                sameConfigurationAmsUpdate();
                return;
            }
            I18nRuNoneCleanup.persistAbsent(
                    new I18nRuNoneCleanup.ProviderCall() {
                        @Override
                        public String call(String method, String key, int userId) {
                            assertEquals("GET_system", method);
                            assertEquals("system_locales", key);
                            assertEquals(user, userId);
                            return persisted;
                        }

                        @Override
                        public void put(String method, String key, int userId, String value) {
                            assertEquals("PUT_system", method);
                            assertEquals("system_locales", key);
                            assertEquals(user, userId);
                            assertEquals(actual, value);
                            persists++;
                            if (!ignoreUpdate && providerDelay == 0) persisted = value;
                        }
                    },
                    id,
                    expectedTags);
        }

        void sameConfigurationAmsUpdate() {
            // AOSP AMS persists only interesting configuration changes.
            // Re-submitting this already active configuration does nothing.
        }

        @Override
        public long now() {
            return time;
        }

        @Override
        public void pause(long millis) {
            time += millis;
        }
    }

    @Test
    void preservesFullEnglishAndChineseListsWithoutWriting() throws Exception {
        for (String value : new String[] {"en-US,zh-CN", "zh-Hans-CN,en-US"}) {
            Fake p = new Fake(value);
            I18nRuNoneCleanup.Result r = I18nRuNoneCleanup.run(p, 1000);
            assertTrue(r.confirmed);
            assertEquals(value, p.actual);
            assertEquals(0, p.updates);
            assertEquals(2, p.reads);
            assertTrue(r.json().contains("\"persistedLocales\":\"" + value + "\""));
        }
    }

    @Test
    void russianRestoresAndWaitsForFullProviderReadback() throws Exception {
        Fake p = new Fake("ru-RU,en-US");
        p.providerDelay = 4;
        I18nRuNoneCleanup.Result r = I18nRuNoneCleanup.run(p, 1000);
        assertTrue(r.confirmed);
        assertTrue(r.updateRequested);
        assertEquals("en", p.persisted);
        assertEquals(1, p.updates);
        assertTrue(p.reads >= 5);
    }

    @Test
    void binderSuccessWithStalePersistedRussianNeverConfirms() throws Exception {
        Fake p = new Fake("ru");
        p.providerDelay = 1000;
        I18nRuNoneCleanup.Result r = I18nRuNoneCleanup.run(p, 500);
        assertFalse(r.confirmed);
        assertEquals("observation-timeout", r.status);
        assertEquals(1, p.updates);
    }

    @Test
    void matchingPrimaryButDifferentFullListNeverConfirms() throws Exception {
        Fake p = new Fake("en-US,zh-CN");
        p.persisted = "en-US";
        assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
        assertEquals(0, p.updates);
    }

    @Test
    void changedBinderAcrossProviderReadNeverConfirmsOrWrites() throws Exception {
        Fake p = new Fake("ru");
        p.after = "en";
        assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
        assertEquals(0, p.updates);
    }

    @Test
    void userSwitchCannotConfirm() throws Exception {
        Fake p = new Fake("zh-CN");
        p.userAfter = 10;
        assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
    }

    @Test
    void binderRetryDoesNotInventLanguage() throws Exception {
        Fake p = new Fake("zh-CN");
        p.failReads = 2;
        assertTrue(I18nRuNoneCleanup.run(p, 1000).confirmed);
        assertEquals(0, p.updates);
        assertEquals(4, p.reads);
    }

    @Test
    void failedUpdateDoesNotEmitSuccess() throws Exception {
        Fake p = new Fake("ru-RU");
        p.ignoreUpdate = true;
        assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
        assertEquals(1, p.updates);
    }

    @Test
    void unsupportedAndMalformedNeverBecomeEnglish() throws Exception {
        for (String value : new String[] {"de-DE", "", "en-US\"bad", "en,,ru"}) {
            Fake p = new Fake(value);
            I18nRuNoneCleanup.Result r = I18nRuNoneCleanup.run(p, 300);
            assertFalse(r.confirmed);
            assertEquals(0, p.updates);
            assertFalse(r.json().contains("bad"));
        }
    }

    @Test
    void deadlineIsBoundedEvenWhenEveryBinderReadFails() throws Exception {
        Fake p = new Fake("en");
        p.failReads = 10000;
        assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
        assertEquals(300, p.time);
        assertEquals(3, p.reads);
    }

    @Test
    void absentPersistedValueWritesExactCurrentFullListThenObservesIt() throws Exception {
        for (String value : new String[] {"en-US,zh-CN", "zh-Hans-CN,en-US,ru-RU"}) {
            Fake p = new Fake(value);
            p.persisted = null;
            p.sameConfigurationAmsUpdate();
            assertNull(p.persisted);
            I18nRuNoneCleanup.Result r = I18nRuNoneCleanup.run(p, 1000);
            assertTrue(r.confirmed);
            assertFalse(r.updateRequested);
            assertEquals(value, p.actual);
            assertEquals(value, p.persisted);
            assertEquals(1, p.persists);
            assertEquals(0, p.updates);
            assertTrue(p.reads >= 3);
        }
    }

    @Test
    void absentValueNeverConfirmsUntilActualProviderReadback() throws Exception {
        Fake p = new Fake("en-US,zh-CN");
        p.persisted = null;
        p.ignoreUpdate = true;
        assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
        assertEquals(1, p.persists);
        assertEquals(0, p.updates);
        assertNull(p.persisted);
    }

    @Test
    void malformedOrDifferentPersistedValueIsNotTreatedAsAbsent() throws Exception {
        for (String persisted : new String[] {"", "en-US\"bad", "zh-CN"}) {
            Fake p = new Fake("en-US");
            p.persisted = persisted;
            assertFalse(I18nRuNoneCleanup.run(p, 300).confirmed);
            assertEquals(0, p.persists);
            assertEquals(0, p.updates);
        }
    }

    @Test
    void directProviderReadHasNoCacheAndUsesExactUserProtocol() throws Exception {
        final String[] value = {"ru-RU"};
        final int[] calls = {0};
        I18nRuNoneCleanup.ProviderCall provider =
                new I18nRuNoneCleanup.ProviderCall() {
                    @Override
                    public String call(String method, String key, int user) {
                        assertEquals("GET_system", method);
                        assertEquals("system_locales", key);
                        assertEquals(10, user);
                        calls[0]++;
                        return value[0];
                    }

                    @Override
                    public void put(String method, String key, int user, String value) {
                        fail("read-only protocol must not write");
                    }
                };
        assertEquals("ru-RU", I18nRuNoneCleanup.readPersisted(provider, 10));
        value[0] = "en-US,zh-CN";
        assertEquals("en-US,zh-CN", I18nRuNoneCleanup.readPersisted(provider, 10));
        assertEquals(2, calls[0]);
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuNoneCleanup.readPersisted(provider, -1);
                    }
                });
        assertEquals(2, calls[0]);
    }

    @Test
    void providerAbsenceIsDistinctFromMissingOrMalformedReply() {
        assertNull(I18nRuNoneCleanup.providerValue(true, null));
        assertEquals("zh-CN,en-US", I18nRuNoneCleanup.providerValue(true, "zh-CN,en-US"));
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        I18nRuNoneCleanup.providerValue(false, null);
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        I18nRuNoneCleanup.providerValue(true, Integer.valueOf(1));
                    }
                });
    }

    @Test
    void persistenceNeverOverwritesAnObservedNonNullProviderValue() throws Exception {
        Fake p = new Fake("en-US,zh-CN");
        p.persisted = "zh-CN";
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Exception {
                        p.persistCurrent(0, p.actual);
                    }
                });
        assertEquals("zh-CN", p.persisted);
        assertEquals(0, p.persists);
    }

    @Test
    void sameConfigurationAmsNoOpCannotSatisfyAbsentProviderProof() throws Exception {
        Fake oldPath = new Fake("zh-Hans-CN,en-US");
        oldPath.persisted = null;
        oldPath.sameConfigOnly = true;
        assertFalse(I18nRuNoneCleanup.run(oldPath, 500).confirmed);
        assertNull(oldPath.persisted);
        assertEquals(0, oldPath.persists);

        Fake direct = new Fake(oldPath.actual);
        direct.persisted = null;
        assertTrue(I18nRuNoneCleanup.run(direct, 500).confirmed);
        assertEquals("zh-Hans-CN,en-US", direct.persisted);
        assertEquals(1, direct.persists);
        assertEquals(0, direct.updates);
    }
}
