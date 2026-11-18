package ru.voboost.ui.qinggan;

import java.util.concurrent.atomic.AtomicInteger;

/** One arbitration point shared by UI callbacks and the waiting caller. */
final class DialogRequest {
    private static final int OPEN = 0;
    private static final int TERMINAL = 1;
    private static final int EXPIRED = 2;

    private final AtomicInteger state = new AtomicInteger(OPEN);

    boolean claimTerminal() {
        return state.compareAndSet(OPEN, TERMINAL);
    }

    void expire() {
        state.compareAndSet(OPEN, EXPIRED);
    }

    boolean isExpired() {
        return state.get() == EXPIRED;
    }

    boolean isTerminal() {
        return state.get() == TERMINAL;
    }
}
