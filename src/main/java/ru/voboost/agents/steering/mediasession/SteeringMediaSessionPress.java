package ru.voboost.agents.steering.mediasession;

import java.util.ArrayList;
import java.util.List;

/** Defers ownership until SHORT; every fallback replays the exact buffered OEM edges. */
final class SteeringMediaSessionPress {
    interface Dispatch {
        boolean run(int code);
    }

    private final Press[] presses = new Press[7];

    synchronized List<?> handle(
            int code, int phase, List<?> translated, boolean exact, Dispatch dispatch) {
        if (code != 3 && code != 4 && code != 6) return translated;
        Press press = presses[code];
        if (phase == SteeringMediaSessionTranslatorAdapter.PHASE_DOWN) {
            presses[code] = null;
            if (press != null && press.pending != null) return replay(press, translated);
            if (!exact) return translated;
            press = new Press();
            press.pending = new ArrayList<Object>(translated);
            presses[code] = press;
            return null;
        }
        if (press == null) return translated;
        if (press.owned) {
            if (phase == SteeringMediaSessionTranslatorAdapter.PHASE_UP) {
                presses[code] = null;
                return exact ? null : translated;
            }
            return exact
                            && (phase == SteeringMediaSessionTranslatorAdapter.PHASE_SHORT
                                    || phase == SteeringMediaSessionTranslatorAdapter.PHASE_UP)
                    ? null
                    : translated;
        }
        if (exact && phase == SteeringMediaSessionTranslatorAdapter.PHASE_UP) {
            if (press.seenUp) {
                presses[code] = null;
                return replay(press, translated);
            }
            press.pending.addAll(translated);
            press.seenUp = true;
            return null;
        }
        if (exact
                && phase == SteeringMediaSessionTranslatorAdapter.PHASE_SHORT
                && dispatch.run(code)) {
            press.pending = null;
            press.owned = true;
            if (press.seenUp) presses[code] = null;
            return null;
        }
        presses[code] = null;
        return replay(press, translated);
    }

    private static List<?> replay(Press press, List<?> translated) {
        List<Object> replay = new ArrayList<Object>(press.pending);
        replay.addAll(translated);
        return replay;
    }

    synchronized void clear() {
        for (int index = 0; index < presses.length; index++) presses[index] = null;
    }

    private static final class Press {
        List<Object> pending;
        boolean owned;
        boolean seenUp;
    }
}
