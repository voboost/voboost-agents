package ru.voboost.agents.steering.mediaappswitcher;

import java.util.List;

import android.view.KeyEvent;

/** Exact event-domain and stock-result ownership for the OEM source short press. */
public final class SteeringMediaAppSwitcherPolicy {
    public static final int STAR_RAW_CODE = 3090;
    public static final int PHASE_SHORT = 8192;
    public static final int SOURCE_TARGET_CODE = 65;

    private SteeringMediaAppSwitcherPolicy() {}

    public static boolean owns(KeyEvent raw, List<?> translated) {
        if (raw == null
                || raw.getKeyCode() != STAR_RAW_CODE
                || raw.getAction() != PHASE_SHORT
                || translated == null
                || translated.size() != 1) {
            return false;
        }
        Object only = translated.get(0);
        if (!(only instanceof KeyEvent)) return false;
        KeyEvent target = (KeyEvent) only;
        return ownsValues(
                raw.getKeyCode(),
                raw.getAction(),
                translated.size(),
                target.getKeyCode(),
                target.getAction());
    }

    static boolean ownsValues(
            int rawCode,
            int rawPhase,
            int translatedCount,
            int translatedCode,
            int translatedPhase) {
        return rawCode == STAR_RAW_CODE
                && rawPhase == PHASE_SHORT
                && translatedCount == 1
                && translatedCode == SOURCE_TARGET_CODE
                && translatedPhase == PHASE_SHORT;
    }
}
