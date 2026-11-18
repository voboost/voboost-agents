package ru.voboost.agents.media.apps;

import ru.voboost.agents.AgentState;

/**
 * Cross-agent seam for the currently selected third-party media application.
 *
 * <p>The physical media-apps runtimes (launcher and qgmedia processes) persist
 * the user selection through {@link AgentState} under the exact owner/key pair
 * {@code media-apps}/{@code media-selected-package}. Agents that must
 * coordinate with media-apps without depending on its runtime classes (for
 * example the steering media switcher, task 02) resolve the selection through
 * this seam instead.
 *
 * <p>All methods tolerate an unavailable {@link AgentState} backend: publish
 * and clear report false and resolve returns null, so a read-only consumer
 * stays inert instead of failing.
 */
public final class MediaAppsActiveSource {
    /** Must stay byte-equal to {@code MediaAppsRuntimeBase.SHARED_STATE_OWNER}. */
    static final String OWNER = "media-apps";

    /** Must stay byte-equal to {@code MediaAppsRuntimeBase.SHARED_SELECTION_KEY}. */
    static final String KEY = "media-selected-package";

    private final Backend backend;

    /** Storage backend seam; the production implementation is AgentState. */
    public interface Backend {
        String get(String owner, String key);

        boolean set(String owner, String key, String value);

        default boolean clearIf(String owner, String key, String expected) {
            return false;
        }

        default Selection read(String owner, String key) {
            return new Selection(true, get(owner, key));
        }
    }

    public static final class Selection {
        public final boolean available;
        public final String packageName;

        Selection(boolean available, String packageName) {
            this.available = available;
            this.packageName =
                    packageName == null || packageName.trim().isEmpty() ? null : packageName.trim();
        }
    }

    private MediaAppsActiveSource(Backend backend) {
        if (backend == null) throw new IllegalArgumentException("active-source-backend-required");
        this.backend = backend;
    }

    public static MediaAppsActiveSource production() {
        return new MediaAppsActiveSource(productionBackend());
    }

    public static MediaAppsActiveSource over(Backend backend) {
        return new MediaAppsActiveSource(backend);
    }

    private static Backend productionBackend() {
        return new Backend() {
            @Override
            public String get(String owner, String key) {
                String value = AgentState.get(owner, key);
                return value == null || value.trim().isEmpty() ? null : value.trim();
            }

            @Override
            public boolean set(String owner, String key, String value) {
                if (value == null || value.trim().isEmpty()) return false;
                return AgentState.setConfirmed(owner, key, value.trim(), 1);
            }

            @Override
            public boolean clearIf(String owner, String key, String expected) {
                return AgentState.clearIf(owner, key, expected);
            }

            @Override
            public Selection read(String owner, String key) {
                AgentState.Detailed value = AgentState.getDetailed(owner, key);
                return new Selection(value.read != AgentState.Read.UNAVAILABLE, value.value);
            }
        };
    }

    /**
     * The published media-apps selection, or null when nothing valid is
     * published. Never returns an empty/blank package.
     */
    public String resolve() {
        return selection().packageName;
    }

    /** Distinguishes a durable empty selection from temporarily unavailable state. */
    public Selection selection() {
        try {
            return backend.read(OWNER, KEY);
        } catch (Throwable unavailable) {
            return new Selection(false, null);
        }
    }

    /**
     * Publishes {@code packageName} as the active selection. Returns false on
     * a blank package or a failing backend.
     */
    public boolean publish(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return false;
        try {
            return backend.set(OWNER, KEY, packageName.trim());
        } catch (Throwable unavailable) {
            return false;
        }
    }

    /**
     * Drops the published selection (used when the selected package vanished).
     * Returns true when nothing was published or the clear succeeded. A blank
     * write is a valid clear: the backend records it even though the resolved
     * value stops being a package name.
     */
    public boolean clear() {
        String expected = resolve();
        return expected == null || clearIf(expected);
    }

    /** Atomically clear exactly the vanished package, retaining a newer selection. */
    public boolean clearIf(String expected) {
        if (expected == null || expected.trim().isEmpty()) return false;
        try {
            return backend.clearIf(OWNER, KEY, expected.trim());
        } catch (Throwable unavailable) {
            return false;
        }
    }
}
