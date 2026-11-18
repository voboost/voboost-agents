package ru.voboost.agents.steering.mediasession;

import java.util.List;

import android.view.KeyEvent;

/** Stable semantic adapter for every canonical KeyManager translator implementation. */
final class SteeringMediaSessionTranslatorAdapter {
    static final int PHASE_DOWN = 4096;
    static final int PHASE_SHORT = 8192;
    static final int PHASE_UP = 65536;
    static final int NEXT = 3;
    static final int PREVIOUS = 4;
    static final int PLAY_PAUSE = 6;

    static final class Event {
        final int code;
        final int phase;

        Event(int code, int phase) {
            this.code = code;
            this.phase = phase;
        }
    }

    Event adapt(KeyEvent raw, List<?> translated) {
        if (raw == null || translated == null || translated.size() != 1) return null;
        Object translatedValue = translated.get(0);
        boolean translatedIsKeyEvent = translatedValue instanceof KeyEvent;
        if (!translatedIsKeyEvent) return null;
        KeyEvent translatedEvent = (KeyEvent) translatedValue;
        return adaptValues(
                raw.getAction(),
                raw.getKeyCode(),
                translated.size(),
                translatedEvent.getAction(),
                translatedEvent.getKeyCode(),
                translatedIsKeyEvent);
    }

    Event adaptValues(
            int rawPhase,
            int rawCode,
            int translatedCount,
            int translatedPhase,
            int translatedCode,
            boolean translatedIsKeyEvent) {
        if (!translatedIsKeyEvent
                || (rawPhase != PHASE_DOWN && rawPhase != PHASE_SHORT && rawPhase != PHASE_UP)
                || translatedCount != 1
                || translatedPhase != rawPhase
                || translatedCode != rawCode) return null;
        return rawCode == NEXT || rawCode == PREVIOUS || rawCode == PLAY_PAUSE
                ? new Event(rawCode, rawPhase)
                : null;
    }
}
