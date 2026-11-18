package ru.voboost.agents.launcher.apps;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ru.voboost.agents.*;

/** Adds/removes only proven agent-owned package tokens without normalizing OEM order. */
public final class LauncherAppsPreferenceSeeder {
    public static final class Result {
        private final LauncherAppsOrder order;
        private final Set<String> ownedTokens;
        private final Set<String> addedTokens;
        private final Set<String> removedTokens;

        Result(
                LauncherAppsOrder order,
                Set<String> ownedTokens,
                Set<String> addedTokens,
                Set<String> removedTokens) {
            this.order = order;
            this.ownedTokens = immutable(ownedTokens);
            this.addedTokens = immutable(addedTokens);
            this.removedTokens = immutable(removedTokens);
        }

        public LauncherAppsOrder order() {
            return order;
        }

        public Set<String> ownedTokens() {
            return ownedTokens;
        }

        public Set<String> addedTokens() {
            return addedTokens;
        }

        public Set<String> removedTokens() {
            return removedTokens;
        }

        private static Set<String> immutable(Collection<String> values) {
            return Collections.unmodifiableSet(new LinkedHashSet<String>(values));
        }
    }

    public Result seed(
            LauncherAppsOrder base,
            List<LauncherAppsInstalledAppDescriptor> visiblePackages,
            Set<String> previousOwnedTokens) {
        if (base == null || visiblePackages == null || previousOwnedTokens == null) {
            throw new IllegalArgumentException("seeder-input-required");
        }
        List<String> merged = new ArrayList<>(base.tokens());
        Set<String> visible = new LinkedHashSet<>();
        for (LauncherAppsInstalledAppDescriptor descriptor : visiblePackages) {
            if (descriptor == null) throw new IllegalArgumentException("null-visible-package");
            visible.add(descriptor.packageName());
        }

        Set<String> owned = new LinkedHashSet<>();
        Set<String> added = new LinkedHashSet<>();
        Set<String> removed = new LinkedHashSet<>();
        for (String token : previousOwnedTokens) {
            if (visible.contains(token)) {
                if (!merged.contains(token)) {
                    merged.add(token);
                    added.add(token);
                }
                owned.add(token);
            } else if (merged.remove(token)) {
                removed.add(token);
            }
        }

        for (LauncherAppsInstalledAppDescriptor descriptor : visiblePackages) {
            String token = descriptor.packageName();
            if (!merged.contains(token)) {
                merged.add(token);
                owned.add(token);
                added.add(token);
            }
        }
        return new Result(LauncherAppsOrder.of(merged), owned, added, removed);
    }
}
