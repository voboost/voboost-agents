package ru.voboost.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Process-local observable projection of mounts. Writers are the core only
 * (Show.publish); executors and customers observe.
 *
 * <p>Each upsert is a {@link Publication}: one mount plus the event
 * registrations it wired, identified by a monotonically increasing identity.
 * A replacement closes exactly the previous publication's wiring; a stale
 * registration close (a handle captured before the replacement) removes
 * nothing — removal is by publication identity, not by key. This is the
 * review-tail A1 rule: an old close must not unmount a newer publication.
 *
 * <p>Observer callbacks run after the new list is committed (coherent state)
 * and one throwing observer neither aborts the remaining deliveries nor
 * leaves a listener leak — the exception is isolated per listener.
 */
public final class State {
    private static final State INSTANCE = new State();

    private volatile ArrayList<Publication> published = new ArrayList<>();
    private final List<Consumer<List<Mount>>> listeners = new CopyOnWriteArrayList<>();

    public static State get() {
        return INSTANCE;
    }

    private State() {}

    public synchronized List<Mount> latest() {
        final ArrayList<Mount> result = new ArrayList<>();
        for (int i = 0; i < published.size(); i++) {
            result.add(published.get(i).mount);
        }
        return result;
    }

    public Registration observe(final Consumer<List<Mount>> listener) {
        listeners.add(listener);
        listener.accept(latest());
        return new Registration() {
            @Override
            public void close() {
                listeners.remove(listener);
            }
        };
    }

    /** Core-only writer: adds one publication, replacing any same-key one. */
    synchronized Registration upsert(Mount mount, final List<Registration> wiring) {
        final Publication publication = new Publication(mount, PublicationIdentity.next(), wiring);
        final ArrayList<Publication> next = new ArrayList<>();
        Publication retired = null;
        for (int i = 0; i < published.size(); i++) {
            Publication existing = published.get(i);
            if (existing.sameKey(mount)) {
                retired = existing;
            } else {
                next.add(existing);
            }
        }
        next.add(publication);
        published = next;
        publish(next);
        if (retired != null) {
            retired.closeWiring();
        }
        return new Registration() {
            @Override
            public void close() {
                remove(publication);
            }
        };
    }

    /** Core-only writer: identity-based removal — only the exact publication. */
    synchronized void remove(final Publication publication) {
        if (!published.contains(publication)) {
            return;
        }
        final ArrayList<Publication> next = new ArrayList<>();
        for (int i = 0; i < published.size(); i++) {
            Publication existing = published.get(i);
            if (existing != publication) {
                next.add(existing);
            }
        }
        published = next;
        publish(next);
        publication.closeWiring();
    }

    /**
     * Key-based upsert without publisher wiring (JVM tests and desired-
     * document fixtures build pre-built mounts). Production publishes go
     * through Show.publish, which is publication-identity based.
     */
    synchronized void upsert(Mount mount) {
        upsert(mount, new ArrayList<Registration>());
    }

    /**
     * Key-based removal (JVM tests). Production closes are identity-based:
     * a registration captured before a replacement removes nothing.
     */
    synchronized void remove(String owner, String surface, String tab, String anchor) {
        boolean found = false;
        final ArrayList<Publication> next = new ArrayList<>();
        final List<Registration> wiring = new ArrayList<>();
        for (int i = 0; i < published.size(); i++) {
            Publication existing = published.get(i);
            boolean matches =
                    existing.mount.owner().equals(owner)
                            && existing.mount.surface().equals(surface)
                            && Objects.equals(existing.mount.tab(), tab)
                            && Objects.equals(existing.mount.anchor(), anchor);
            if (matches) {
                found = true;
                if (existing.wiring != null) {
                    wiring.addAll(existing.wiring);
                }
            } else {
                next.add(existing);
            }
        }
        if (!found) {
            return;
        }
        published = next;
        publish(next);
        for (int i = 0; i < wiring.size(); i++) {
            try {
                wiring.get(i).close();
            } catch (RuntimeException ignored) {
                // keep closing the remaining handles
            }
        }
    }

    /** Core-only writer: full replacement (desired-document reconcile). */
    synchronized void set(List<Mount> mounts) {
        final List<Registration> previousWiring = new ArrayList<>();
        for (int i = 0; i < published.size(); i++) {
            if (published.get(i).wiring != null) {
                previousWiring.addAll(published.get(i).wiring);
            }
        }
        published = new ArrayList<>();
        for (int i = 0; i < mounts.size(); i++) {
            // set() is the desired-document reconciliation path: the mounts
            // arrive pre-built with no publisher-side wiring to inherit.
            published.add(new Publication(mounts.get(i), PublicationIdentity.next(), null));
        }
        publish(published);
        for (int i = 0; i < previousWiring.size(); i++) {
            try {
                previousWiring.get(i).close();
            } catch (RuntimeException ignored) {
                // keep closing the remaining handles
            }
        }
    }

    private void publish(List<Publication> next) {
        final ArrayList<Mount> snapshot = new ArrayList<>();
        for (int i = 0; i < next.size(); i++) {
            snapshot.add(next.get(i).mount);
        }
        // Commit first (coherent latest()), then notify; one observer's
        // exception is isolated so the remaining observers still hear the
        // same committed list and no listener is dropped.
        for (int i = 0; i < listeners.size(); i++) {
            try {
                listeners.get(i).accept(new ArrayList<>(snapshot));
            } catch (RuntimeException ignored) {
                // isolate the failing observer
            }
        }
    }

    /** Monotonic identity source for publications (package-private). */
    static final class PublicationIdentity {
        private static long counter;

        static synchronized long next() {
            return ++counter;
        }
    }
}
