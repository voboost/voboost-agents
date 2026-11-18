package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;

import org.junit.jupiter.api.Test;

class FontCyrillicIdentityCacheTest {
    @Test
    void resourceReadBreakerDoesNotReuseStockOrFixedIdentityEntry() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(3, 100L);
        Object resources = new Object();
        String resourceKey = "package:font/semibold#1";
        cache.putStock(resources, resourceKey);
        assertTrue(cache.lookupTransient(resources, resourceKey, "stock", 0L).attempt);

        cache.putTransientFailure(resources, resourceKey, 0L);
        assertFalse(cache.lookupTransient(resources, resourceKey, "current-stock", 99L).attempt);
        assertEquals(
                "current-stock",
                cache.lookupTransient(resources, resourceKey, "current-stock", 99L).value);
        assertTrue(cache.lookupTransient(resources, resourceKey, "stock", 100L).attempt);
    }

    @Test
    void sameResourceOwnerAndIdDoNotReuseEntryAcrossFontIdentities() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>();
        Object resources = new Object();
        String resourceKey = "package:font/semibold#1";
        String firstIdentity =
                FontCyrillicSemiboldFix.identityCacheKey(resourceKey, new byte[] {1, 2, 3});
        String secondIdentity =
                FontCyrillicSemiboldFix.identityCacheKey(resourceKey, new byte[] {1, 2, 4});
        cache.putFixed(resources, firstIdentity, "first-patched");
        cache.retainIdentity(resources, resourceKey, secondIdentity);
        cache.putStock(resources, secondIdentity);

        assertTrue(cache.lookup(resources, firstIdentity, "stock", 0L).attempt);
        assertEquals(
                "second-stock", cache.lookup(resources, secondIdentity, "second-stock", 0L).value);
        assertEquals(1, cache.size());
        assertTrue(
                cache.lookup(
                                resources,
                                FontCyrillicSemiboldFix.identityCacheKey(
                                        resourceKey, new byte[] {1, 2, 5}),
                                "third-stock",
                                0L)
                        .attempt);
    }

    @Test
    void readAndExactIdentityFailuresShareOneThreeFailureBudget() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(3, 0L);
        Object resources = new Object();
        String resourceKey = "package:font/semibold#1";
        String identityKey =
                FontCyrillicSemiboldFix.identityCacheKey(resourceKey, new byte[] {1, 2, 3});

        assertFalse(cache.putTransientFailure(resources, resourceKey, 0L).exhausted);
        assertFalse(cache.putTransientFailure(resources, resourceKey, 0L).exhausted);
        cache.retainIdentity(resources, resourceKey, identityKey);
        FontCyrillicIdentityCache.FailureState third =
                cache.putTransientFailure(resources, resourceKey, 0L);

        assertEquals(3, third.failures);
        assertTrue(third.exhausted);
        assertFalse(cache.lookupTransient(resources, resourceKey, "stock", Long.MAX_VALUE).attempt);
    }

    @Test
    void identityChangesPruneResultsButRetainOneLineageBreaker() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(3, 0L);
        Object resources = new Object();
        String resourceKey = "package:font/semibold#1";
        String firstIdentity =
                FontCyrillicSemiboldFix.identityCacheKey(resourceKey, new byte[] {1});
        String secondIdentity =
                FontCyrillicSemiboldFix.identityCacheKey(resourceKey, new byte[] {2});

        cache.putTransientFailure(resources, resourceKey, 0L);
        cache.putStock(resources, firstIdentity);
        cache.retainIdentity(resources, resourceKey, secondIdentity);
        cache.putStock(resources, secondIdentity);

        assertEquals(2, cache.size());
        assertTrue(cache.lookup(resources, firstIdentity, "stock", 0L).attempt);
        assertFalse(cache.lookup(resources, secondIdentity, "stock", 0L).attempt);
        assertEquals(2, cache.putTransientFailure(resources, resourceKey, 0L).failures);
        assertEquals(2, cache.size());
    }

    @Test
    void successfulPatchClearsOnlyTheLineageBreaker() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(3, 0L);
        Object resources = new Object();
        String resourceKey = "package:font/semibold#1";
        String identityKey =
                FontCyrillicSemiboldFix.identityCacheKey(resourceKey, new byte[] {1, 2, 3});
        cache.putTransientFailure(resources, resourceKey, 0L);
        cache.putFixed(resources, identityKey, "patched");

        cache.clearTransientFailure(resources, resourceKey);

        assertEquals(1, cache.size());
        assertTrue(cache.lookupTransient(resources, resourceKey, "stock", 0L).attempt);
        assertEquals("patched", cache.lookup(resources, identityKey, "stock", 0L).value);
    }

    @Test
    void stableUnsupportedIdentityIsRememberedButUsesCurrentStockTypeface() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>();
        Object resources = new Object();

        assertEquals(0, cache.size());
        cache.putStock(resources, "font/semibold#1");

        assertEquals(1, cache.size());
        FontCyrillicIdentityCache.LookupDecision<String> stock =
                cache.lookup(resources, "font/semibold#1", "new-stock", Long.MAX_VALUE);
        assertFalse(stock.attempt);
        assertFalse(stock.fixed);
        assertEquals("new-stock", stock.value);
        assertEquals(1, cache.size());
    }

    @Test
    void transientFailureCanRecoverAfterBackoffBeforeBudgetIsExhausted() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(3, 100L);
        Object resources = new Object();
        String key = "font/semibold#1";

        assertTrue(cache.lookup(resources, key, "stock", 1_000L).attempt);
        FontCyrillicIdentityCache.FailureState first =
                cache.putTransientFailure(resources, key, 1_000L);
        assertEquals(1, first.failures);
        assertEquals(100L, first.retryDelayMs);
        assertFalse(first.exhausted);
        assertFalse(cache.lookup(resources, key, "stock", 1_099L).attempt);

        assertTrue(cache.lookup(resources, key, "stock", 1_100L).attempt);
        cache.putFixed(resources, key, "patched");

        FontCyrillicIdentityCache.LookupDecision<String> fixed =
                cache.lookup(resources, key, "stock", Long.MAX_VALUE);
        assertFalse(fixed.attempt);
        assertTrue(fixed.fixed);
        assertEquals("patched", fixed.value);
    }

    @Test
    void permanentFailureStopsReadPatchAndBuildAfterBoundedAttempts() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(3, 100L);
        Object resources = new Object();
        String key = "font/semibold#1";
        int reads = 0;
        int patches = 0;
        int builds = 0;

        long[] calls = {1_000L, 1_099L, 1_100L, 1_299L, 1_300L, 10_000L, Long.MAX_VALUE};
        for (long nowMs : calls) {
            if (!cache.lookup(resources, key, "current-stock", nowMs).attempt) continue;
            // These counters stand for the complete bounded read/patch/build pipeline.
            reads++;
            patches++;
            builds++;
            cache.putTransientFailure(resources, key, nowMs);
        }

        assertEquals(3, reads);
        assertEquals(3, patches);
        assertEquals(3, builds);
        FontCyrillicIdentityCache.LookupDecision<String> suppressed =
                cache.lookup(resources, key, "current-stock", Long.MAX_VALUE);
        assertFalse(suppressed.attempt);
        assertFalse(suppressed.fixed);
        assertEquals("current-stock", suppressed.value);
    }

    @Test
    void clearOnStopRestoresFailureBudget() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>(2, 0L);
        Object resources = new Object();
        String key = "font/semibold#1";
        cache.putTransientFailure(resources, key, 0L);
        FontCyrillicIdentityCache.FailureState exhausted =
                cache.putTransientFailure(resources, key, 0L);
        assertTrue(exhausted.exhausted);
        assertFalse(cache.lookup(resources, key, "stock", Long.MAX_VALUE).attempt);

        cache.clear();

        assertEquals(0, cache.size());
        assertTrue(cache.lookup(resources, key, "stock", 0L).attempt);
    }

    @Test
    void cacheIsOwnerScopedAndClearedOnStop() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>();
        Object firstResources = new Object();
        Object secondResources = new Object();
        cache.putFixed(firstResources, "font/semibold#1", "patched");

        assertEquals("patched", cache.lookup(firstResources, "font/semibold#1", "stock", 0L).value);
        assertTrue(cache.lookup(secondResources, "font/semibold#1", "stock", 0L).attempt);

        cache.clear();
        assertEquals(0, cache.size());
    }

    @Test
    void qualifiedResourceReusesItsByteIdentityWithoutRetainingFontBytes() {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>();
        Object resources = new Object();
        String resourceKey = "resource-id#42";
        String identityKey = resourceKey + ":bytes=1644272:sha256=known";
        cache.putStock(resources, identityKey);
        cache.putQualifiedIdentity(resources, resourceKey, identityKey);

        assertEquals(identityKey, cache.qualifiedIdentity(resources, resourceKey));
        FontCyrillicIdentityCache.LookupDecision<String> repeated =
                cache.lookup(
                        resources, cache.qualifiedIdentity(resources, resourceKey), "stock", 0L);
        assertFalse(repeated.attempt);
        assertFalse(repeated.fixed);

        cache.clear();
        assertNull(cache.qualifiedIdentity(resources, resourceKey));
    }

    @Test
    void fixedTypefaceValueIsWeakAndCanBeRebuiltAfterCollection() throws Exception {
        FontCyrillicIdentityCache<Object> cache = new FontCyrillicIdentityCache<>();
        Object resources = new Object();
        ReferenceQueue<Object> collected = new ReferenceQueue<>();
        WeakReference<Object> fixed = addTemporaryFixed(cache, resources, collected);

        awaitCollected(fixed, collected, cache);

        assertNull(fixed.get(), "cache must not retain the built Typeface strongly");
        assertTrue(cache.lookup(resources, "font/semibold#1", new Object(), 0L).attempt);
    }

    @Test
    void fixedHitPinsValueAcrossTheAtomicLookupDecision() {
        final FontCyrillicIdentityCache<Object> cache = new FontCyrillicIdentityCache<>();
        final Object resources = new Object();
        final String key = "font/semibold#1";
        final Object[] onlyExternalStrongReference = {new Object()};
        final WeakReference<Object> fixed = new WeakReference<>(onlyExternalStrongReference[0]);
        cache.putFixed(resources, key, onlyExternalStrongReference[0]);

        FontCyrillicIdentityCache.LookupDecision<Object> decision =
                cache.lookupForTest(
                        resources,
                        key,
                        new Object(),
                        0L,
                        new Runnable() {
                            @Override
                            public void run() {
                                onlyExternalStrongReference[0] = null;
                                cache.putStock(resources, key);
                                System.gc();
                            }
                        });

        assertFalse(decision.attempt);
        assertTrue(decision.fixed);
        assertNotNull(decision.value);
        assertSame(fixed.get(), decision.value);
        assertSame(decision.value, fixed.get());
    }

    @Test
    void ownerIsWeakAndCanBeCollectedWithItsEntries() throws Exception {
        FontCyrillicIdentityCache<String> cache = new FontCyrillicIdentityCache<>();
        ReferenceQueue<Object> collected = new ReferenceQueue<>();
        WeakReference<Object> owner = addTemporaryOwner(cache, collected);

        awaitCollected(owner, collected, cache);

        cache.size();
        assertNull(owner.get(), "cache must not retain its owner strongly");
        assertEquals(0, cache.size());
    }

    private static WeakReference<Object> addTemporaryOwner(
            FontCyrillicIdentityCache<String> cache, ReferenceQueue<Object> collected) {
        Object resources = new Object();
        cache.putTransientFailure(resources, "font/semibold#1", 0L);
        return new WeakReference<>(resources, collected);
    }

    private static WeakReference<Object> addTemporaryFixed(
            FontCyrillicIdentityCache<Object> cache,
            Object resources,
            ReferenceQueue<Object> collected) {
        Object fixed = new Object();
        cache.putFixed(resources, "font/semibold#1", fixed);
        return new WeakReference<>(fixed, collected);
    }

    private static void awaitCollected(
            WeakReference<Object> reference,
            ReferenceQueue<Object> collected,
            FontCyrillicIdentityCache<?> cache)
            throws Exception {
        for (int attempt = 0; attempt < 50 && collected.poll() == null; attempt++) {
            System.gc();
            System.runFinalization();
            cache.size(); // Also makes WeakHashMap expunge collected owner keys.
            Thread.sleep(10L);
        }
        assertNull(reference.get(), "weak cache reference was not collected in time");
    }
}
