#ifndef VOBOOST_MINIMALIST_LAYOUT_TRANSACTION_H
#define VOBOOST_MINIMALIST_LAYOUT_TRANSACTION_H

#include <stdint.h>

namespace minimalist {

enum class Result { Unavailable, Prepared, Applied, RestoreRequired };

struct Edit {
    unsigned id;
    // Remove must be idempotent, including after a partially successful apply.
    bool (*set)(void *context, unsigned id, bool apply);
};

// Run on the scene's UI thread. The caller retains all referenced nodes until
// restoration succeeds. Order insertions before masks so rollback exposes the
// stock instruments before any replacement is detached.
class LayoutTransaction {
public:
    LayoutTransaction() = default;
    LayoutTransaction(const LayoutTransaction &) = delete;
    LayoutTransaction &operator=(const LayoutTransaction &) = delete;

    Result prepare(uint64_t generation, const Edit *edits, unsigned length, void *context);
    Result apply(uint64_t approved_generation);
    Result restore();

private:
    static constexpr unsigned capacity = 8;
    Edit edits[capacity]{};
    uint64_t generation{};
    void *context{};
    unsigned length{};
    unsigned active{};
    bool restoring{};
};

} // namespace minimalist

#endif
