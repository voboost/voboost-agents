package ru.voboost.agents.keyboard.ru;

import java.util.Locale;
import java.util.Map;

/** Android-free exact mapped-letter behavior for EnglishInputProcessor.processKey. */
final class KeyboardRuKeyDecision {
    static final class Result {
        final boolean handled;
        final String commitText;
        final boolean updateLastKeyCode;

        Result(boolean handled, String commitText, boolean updateLastKeyCode) {
            this.handled = handled;
            this.commitText = commitText;
            this.updateLastKeyCode = updateLastKeyCode;
        }
    }

    private KeyboardRuKeyDecision() {}

    static Result resolve(
            Map<Integer, String> mapping,
            int keyCode,
            boolean inputConnectionAvailable,
            boolean softUpper,
            Integer previousKeyCode,
            boolean realAction) {
        if (!inputConnectionAvailable) return new Result(false, null, false);
        String label = KeyboardRuLayoutMapping.resolveKeyChar(keyCode, mapping);
        if (label == null) return new Result(false, null, false);
        if (!realAction) return new Result(true, null, false);
        boolean effectiveUpper =
                softUpper || previousKeyCode != null && previousKeyCode.intValue() == 59;
        String text =
                effectiveUpper ? label.toUpperCase(Locale.ROOT) : label.toLowerCase(Locale.ROOT);
        return new Result(true, text, true);
    }
}
