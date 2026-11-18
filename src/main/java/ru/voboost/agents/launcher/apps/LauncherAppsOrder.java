package ru.voboost.agents.launcher.apps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ru.voboost.agents.*;

/** Immutable validated OEM CSV token sequence; order and duplicates are preserved. */
public final class LauncherAppsOrder {
    private final List<String> tokens;
    private final String csv;

    private LauncherAppsOrder(List<String> tokens) {
        this.tokens = Collections.unmodifiableList(new ArrayList<String>(tokens));
        this.csv = join(tokens);
    }

    public static LauncherAppsOrder parse(String csv) {
        if (csv == null || csv.isEmpty()) throw new IllegalArgumentException("base-order-required");
        String[] values = csv.split(",", -1);
        List<String> tokens = new ArrayList<>();
        Collections.addAll(tokens, values);
        return of(tokens);
    }

    public static LauncherAppsOrder of(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            throw new IllegalArgumentException("base-order-required");
        }
        return validated(tokens);
    }

    /** Runtime visible projection may be empty even though persisted base order may not. */
    public static LauncherAppsOrder visible(List<String> tokens) {
        if (tokens == null) throw new IllegalArgumentException("visible-order-required");
        return validated(tokens);
    }

    private static LauncherAppsOrder validated(List<String> tokens) {
        for (String token : tokens) validateToken(token);
        return new LauncherAppsOrder(tokens);
    }

    public List<String> tokens() {
        return tokens;
    }

    public String csv() {
        return csv;
    }

    private static void validateToken(String token) {
        if (token == null || token.isEmpty() || token.indexOf(',') >= 0) {
            throw new IllegalArgumentException("invalid-order-token");
        }
        for (int index = 0; index < token.length(); index++) {
            if (Character.isISOControl(token.charAt(index))) {
                throw new IllegalArgumentException("invalid-order-token");
            }
        }
    }

    private static String join(List<String> values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) result.append(',');
            result.append(value);
        }
        return result.toString();
    }
}
