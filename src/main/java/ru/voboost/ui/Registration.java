package ru.voboost.ui;

/**
 * Handle for an observation or a published mount. Close is idempotent.
 */
public interface Registration {
    void close();
}
