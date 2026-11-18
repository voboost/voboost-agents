package ru.voboost.agents.launcher.apps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Complete bucket order, retaining hidden and temporarily unavailable slots. */
public final class LauncherAppsFullOrder {
    private final List<String> tokens;

    public LauncherAppsFullOrder(List<String> tokens) {
        LauncherAppsOrder.visible(tokens);
        if (new HashSet<String>(tokens).size() != tokens.size()) {
            throw new IllegalArgumentException("ambiguous-full-order");
        }
        this.tokens = Collections.unmodifiableList(new ArrayList<String>(tokens));
    }

    public List<String> tokens() {
        return tokens;
    }

    /** Missing identities remain tombstones; only confirmed new identities append. */
    public LauncherAppsFullOrder append(List<String> installed) {
        LauncherAppsFullOrder validated = new LauncherAppsFullOrder(installed);
        List<String> next = new ArrayList<String>(tokens);
        for (String token : validated.tokens) {
            if (!next.contains(token)) next.add(token);
        }
        return new LauncherAppsFullOrder(next);
    }

    public LauncherAppsOrder project(Set<String> hidden, Set<String> available) {
        requireSets(hidden, available);
        List<String> visible = new ArrayList<String>();
        for (String token : tokens) {
            if (!hidden.contains(token) && available.contains(token)) visible.add(token);
        }
        return LauncherAppsOrder.visible(visible);
    }

    /** A drag can replace visible slots only; hidden and unavailable slots stay fixed. */
    public LauncherAppsFullOrder reorder(
            List<String> observed, Set<String> hidden, Set<String> available) {
        requireSets(hidden, available);
        LauncherAppsFullOrder unique = new LauncherAppsFullOrder(observed);
        List<String> previous = project(hidden, available).tokens();
        if (!new HashSet<String>(previous).equals(new HashSet<String>(unique.tokens))) {
            throw new IllegalArgumentException("visible-order-conflict");
        }
        List<String> next = new ArrayList<String>(tokens);
        int source = 0;
        for (int index = 0; index < next.size(); index++) {
            String token = next.get(index);
            if (!hidden.contains(token) && available.contains(token)) {
                next.set(index, unique.tokens.get(source++));
            }
        }
        return new LauncherAppsFullOrder(next);
    }

    private static void requireSets(Set<String> hidden, Set<String> available) {
        if (hidden == null || available == null) {
            throw new IllegalArgumentException("visibility-input-required");
        }
    }
}
