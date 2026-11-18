package ru.voboost.agents.launcher.apps;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import ru.voboost.agents.*;

/** Short-lock weak identity map from OEM bean instance to installed descriptor. */
public final class LauncherAppsItemRegistry {
    public static final class Registration {
        private final LauncherAppsInstalledAppDescriptor descriptor;
        private final long generation;
        private final int screenId;

        Registration(LauncherAppsInstalledAppDescriptor descriptor, long generation, int screenId) {
            this.descriptor = descriptor;
            this.generation = generation;
            this.screenId = screenId;
        }

        public int screenId() {
            return screenId;
        }

        public LauncherAppsInstalledAppDescriptor descriptor() {
            return descriptor;
        }

        public long generation() {
            return generation;
        }
    }

    private final ReferenceQueue<Object> queue = new ReferenceQueue<>();
    private final Map<IdentityReference, Registration> registrations = new HashMap<>();

    public synchronized void register(
            Object bean, LauncherAppsInstalledAppDescriptor descriptor, long generation) {
        register(bean, descriptor, generation, 0);
    }

    public synchronized void register(
            Object bean,
            LauncherAppsInstalledAppDescriptor descriptor,
            long generation,
            int screenId) {
        if (bean == null || descriptor == null || generation < 0 || screenId < 0) {
            throw new IllegalArgumentException("item-registration-required");
        }
        drain();
        registrations.put(
                new IdentityReference(bean, queue),
                new Registration(descriptor, generation, screenId));
    }

    public synchronized Registration find(Object bean) {
        if (bean == null) return null;
        drain();
        return registrations.get(new IdentityReference(bean, null));
    }

    /** Revalidate only an already-owned identity against the current committed projection. */
    public synchronized Registration refresh(Object bean, LauncherAppsSnapshot snapshot) {
        Registration previous = find(bean);
        if (previous == null || snapshot == null) return previous;
        if (previous.generation() == snapshot.generation()) return previous;
        String token = previous.descriptor().packageName();
        LauncherAppsInstalledAppDescriptor current = snapshot.catalog().get(token);
        if (current == null || !snapshot.ownsToken(previous.screenId(), token)) return previous;
        register(bean, current, snapshot.generation(), previous.screenId());
        return find(bean);
    }

    public synchronized void clear() {
        registrations.clear();
        while (queue.poll() != null) {}
    }

    public synchronized int size() {
        drain();
        return registrations.size();
    }

    private void drain() {
        IdentityReference stale;
        while ((stale = (IdentityReference) queue.poll()) != null) registrations.remove(stale);
        Iterator<IdentityReference> keys = registrations.keySet().iterator();
        while (keys.hasNext()) {
            if (keys.next().get() == null) keys.remove();
        }
    }

    private static final class IdentityReference extends WeakReference<Object> {
        private final int identityHash;

        IdentityReference(Object value, ReferenceQueue<Object> queue) {
            super(value, queue);
            identityHash = System.identityHashCode(value);
        }

        @Override
        public int hashCode() {
            return identityHash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof IdentityReference)) return false;
            Object left = get();
            Object right = ((IdentityReference) other).get();
            return left != null && left == right;
        }
    }
}
