package ru.voboost.agents.font.cyrillic;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/** Weak owner-scoped result cache and bounded transient-failure breaker. */
final class FontCyrillicIdentityCache<T> {
    static final int DEFAULT_MAX_TRANSIENT_FAILURES = 3;
    static final long DEFAULT_RETRY_BASE_DELAY_MS = 250L;

    private final Map<Object, Map<String, Entry<T>>> owners = new WeakHashMap<>();
    private final Map<Object, Map<String, String>> identities = new WeakHashMap<>();
    private final int maxTransientFailures;
    private final long retryBaseDelayMs;

    FontCyrillicIdentityCache() {
        this(DEFAULT_MAX_TRANSIENT_FAILURES, DEFAULT_RETRY_BASE_DELAY_MS);
    }

    FontCyrillicIdentityCache(int maxTransientFailures, long retryBaseDelayMs) {
        if (maxTransientFailures <= 0) {
            throw new IllegalArgumentException("maxTransientFailures must be positive");
        }
        if (retryBaseDelayMs < 0) {
            throw new IllegalArgumentException("retryBaseDelayMs must not be negative");
        }
        this.maxTransientFailures = maxTransientFailures;
        this.retryBaseDelayMs = retryBaseDelayMs;
    }

    /** Atomically pin a live fixed value or decide whether the pipeline may run now. */
    synchronized LookupDecision<T> lookup(Object owner, String key, T currentOriginal, long nowMs) {
        return lookup(owner, key, currentOriginal, nowMs, null);
    }

    /** Consult only a transient breaker; byte-identity results require a qualified key. */
    synchronized LookupDecision<T> lookupTransient(
            Object owner, String key, T currentOriginal, long nowMs) {
        Map<String, Entry<T>> values = owners.get(owner);
        Entry<T> entry = values == null ? null : values.get(key);
        if (entry == null || entry.kind != Kind.TRANSIENT_FAILURE) return LookupDecision.attempt();
        if (entry.failures < maxTransientFailures && nowMs >= entry.retryAtMs) {
            return LookupDecision.attempt();
        }
        return LookupDecision.suppressed(currentOriginal);
    }

    /** Deterministic test seam invoked only after a weak fixed value is pinned strongly. */
    synchronized LookupDecision<T> lookupForTest(
            Object owner, String key, T currentOriginal, long nowMs, Runnable afterFixedPinned) {
        if (afterFixedPinned == null) throw new IllegalArgumentException("test hook is required");
        return lookup(owner, key, currentOriginal, nowMs, afterFixedPinned);
    }

    private LookupDecision<T> lookup(
            Object owner, String key, T currentOriginal, long nowMs, Runnable afterFixedPinned) {
        Map<String, Entry<T>> values = owners.get(owner);
        Entry<T> entry = values == null ? null : values.get(key);
        if (entry == null) return LookupDecision.attempt();
        if (entry.kind == Kind.FIXED) {
            T fixed = entry.value.get();
            if (fixed == null) {
                values.remove(key);
                if (values.isEmpty()) owners.remove(owner);
                return LookupDecision.attempt();
            }
            if (afterFixedPinned != null) afterFixedPinned.run();
            return LookupDecision.fixed(fixed);
        }
        if (entry.kind == Kind.TRANSIENT_FAILURE
                && entry.failures < maxTransientFailures
                && nowMs >= entry.retryAtMs) {
            return LookupDecision.attempt();
        }
        return LookupDecision.suppressed(currentOriginal);
    }

    synchronized void putStock(Object owner, String key) {
        values(owner).put(key, Entry.<T>stock());
    }

    synchronized void putFixed(Object owner, String key, T value) {
        values(owner).put(key, Entry.fixed(value));
    }

    /** Returns a previously byte-qualified identity for this owner and resource key. */
    synchronized String qualifiedIdentity(Object owner, String resourceKey) {
        Map<String, String> values = identities.get(owner);
        return values == null ? null : values.get(resourceKey);
    }

    /** Remembers only the compact identity, never the source or patched font bytes. */
    synchronized void putQualifiedIdentity(Object owner, String resourceKey, String identityKey) {
        Map<String, String> values = identities.get(owner);
        if (values == null) {
            values = new HashMap<>();
            identities.put(owner, values);
        }
        values.put(resourceKey, identityKey);
    }

    /** Keep at most one byte identity for a resource without resetting its pipeline breaker. */
    synchronized void retainIdentity(Object owner, String resourceKey, String identityKey) {
        Map<String, Entry<T>> values = owners.get(owner);
        if (values == null) return;
        String identityPrefix = resourceKey + ":bytes=";
        Iterator<String> keys = values.keySet().iterator();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key.startsWith(identityPrefix) && !key.equals(identityKey)) {
                keys.remove();
            }
        }
        if (values.isEmpty()) owners.remove(owner);
    }

    synchronized void clearTransientFailure(Object owner, String key) {
        Map<String, Entry<T>> values = owners.get(owner);
        if (values == null) return;
        Entry<T> entry = values.get(key);
        if (entry != null && entry.kind == Kind.TRANSIENT_FAILURE) values.remove(key);
        if (values.isEmpty()) owners.remove(owner);
    }

    synchronized FailureState putTransientFailure(Object owner, String key, long nowMs) {
        Map<String, Entry<T>> values = values(owner);
        Entry<T> previous = values.get(key);
        int failures =
                previous != null && previous.kind == Kind.TRANSIENT_FAILURE
                        ? previous.failures + 1
                        : 1;
        boolean exhausted = failures >= maxTransientFailures;
        long delayMs = exhausted ? 0 : retryDelayMs(failures);
        long retryAtMs = exhausted ? Long.MAX_VALUE : saturatedAdd(nowMs, delayMs);
        values.put(key, Entry.<T>transientFailure(failures, retryAtMs));
        return new FailureState(failures, maxTransientFailures, delayMs, exhausted);
    }

    synchronized int size() {
        int size = 0;
        for (Map<String, Entry<T>> values : owners.values()) size += values.size();
        return size;
    }

    synchronized void clear() {
        owners.clear();
        identities.clear();
    }

    private Map<String, Entry<T>> values(Object owner) {
        Map<String, Entry<T>> values = owners.get(owner);
        if (values == null) {
            values = new HashMap<>();
            owners.put(owner, values);
        }
        return values;
    }

    private long retryDelayMs(int failures) {
        int shift = Math.min(30, Math.max(0, failures - 1));
        long multiplier = 1L << shift;
        if (retryBaseDelayMs > Long.MAX_VALUE / multiplier) return Long.MAX_VALUE;
        return retryBaseDelayMs * multiplier;
    }

    private static long saturatedAdd(long left, long right) {
        if (right > 0 && left > Long.MAX_VALUE - right) return Long.MAX_VALUE;
        return left + right;
    }

    static final class FailureState {
        final int failures;
        final int maxFailures;
        final long retryDelayMs;
        final boolean exhausted;

        FailureState(int failures, int maxFailures, long retryDelayMs, boolean exhausted) {
            this.failures = failures;
            this.maxFailures = maxFailures;
            this.retryDelayMs = retryDelayMs;
            this.exhausted = exhausted;
        }
    }

    static final class LookupDecision<T> {
        final boolean attempt;
        final boolean fixed;
        final T value;

        private LookupDecision(boolean attempt, boolean fixed, T value) {
            this.attempt = attempt;
            this.fixed = fixed;
            this.value = value;
        }

        static <T> LookupDecision<T> attempt() {
            return new LookupDecision<T>(true, false, null);
        }

        static <T> LookupDecision<T> fixed(T value) {
            return new LookupDecision<T>(false, true, value);
        }

        static <T> LookupDecision<T> suppressed(T currentOriginal) {
            return new LookupDecision<T>(false, false, currentOriginal);
        }
    }

    private enum Kind {
        STOCK,
        FIXED,
        TRANSIENT_FAILURE
    }

    private static final class Entry<T> {
        final Kind kind;
        final WeakReference<T> value;
        final int failures;
        final long retryAtMs;

        Entry(Kind kind, WeakReference<T> value, int failures, long retryAtMs) {
            this.kind = kind;
            this.value = value;
            this.failures = failures;
            this.retryAtMs = retryAtMs;
        }

        static <T> Entry<T> stock() {
            return new Entry<T>(Kind.STOCK, null, 0, Long.MAX_VALUE);
        }

        static <T> Entry<T> fixed(T value) {
            return new Entry<T>(Kind.FIXED, new WeakReference<T>(value), 0, Long.MAX_VALUE);
        }

        static <T> Entry<T> transientFailure(int failures, long retryAtMs) {
            return new Entry<T>(Kind.TRANSIENT_FAILURE, null, failures, retryAtMs);
        }
    }
}
