package ru.voboost.ui.qinggan;

import ru.voboost.ui.SystemLanguage;

/** Effective language shared with every Voboost surface. */
final class Language {
    private Language() {}

    static String resolve() {
        return SystemLanguage.current();
    }
}
