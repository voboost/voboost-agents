#include "ui_frame_state.h"
#include <atomic>
#include <cassert>
#include <thread>
int main() {
    VbcUiFrameState frame{};
    assert(!frame.ready(1) && !frame.enter(0));
    assert(frame.enter_dispatched(1));
    frame.leave(1, false);
    assert(frame.enter(1) && frame.ready(1) && !frame.ready(2));
    assert(!frame.enter_dispatched(1) && !frame.enter_dispatched(2));
    frame.leave(1, false);
    assert(frame.enter_dispatched(1) && frame.ready(1));
    std::atomic<bool> start{false}, done{false};
    std::thread       foreign([&] {
        while (!start.load(std::memory_order_acquire)) {};
        for (unsigned i = 0; i < 100000; ++i) {
            assert(!frame.ready(2));
            assert(!frame.enter_dispatched(2));
            assert(!frame.enter(2));
            frame.leave(2, false);
        }
        done.store(true, std::memory_order_release);
    });
    start.store(true, std::memory_order_release);
    while (!done.load(std::memory_order_acquire)) {
        assert(frame.ready(1));
        frame.leave(1, false);
        assert(!frame.ready(1));
        assert(frame.enter(1));
    }
    foreign.join();
    assert(frame.ready(1));
    // Nested frames restore the outer active state.
    bool previous = frame.ready(1);
    assert(frame.enter(1));
    frame.leave(1, previous);
    assert(frame.ready(1));
    frame.leave(1, false);
    assert(!frame.ready(1) && !frame.ready(2));
}
