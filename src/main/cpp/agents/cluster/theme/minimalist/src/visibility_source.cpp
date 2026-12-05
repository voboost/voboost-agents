#include "visibility_source.h"

namespace minimalist {

namespace {
const char *source_failure = nullptr;
constexpr unsigned capacity = 8;

bool fail(const char *reason) noexcept {
    source_failure = reason;
    return false;
}

// Kanzi keeps at most one local entry (precedence 3). Returns 1 when it is
// present and copied, 0 when absent, -1 when the stack is unreadable or holds
// more than one local entry.
int local_entry(const VisibilitySourceOps &ops, const void *object, void *descriptor,
                VisibilitySourceEntry &local) {
    VisibilitySourceEntry entries[capacity];
    const int count = ops.stack(object, descriptor, entries, capacity);
    if (count < 0) {
        return -1;
    }
    int found = 0;
    for (int index = 0; index < count && index < static_cast<int>(capacity); ++index) {
        if (entries[index].precedence == 3) {
            local = entries[index];
            ++found;
        }
    }
    return found == 1 ? 1 : found == 0 ? 0 : -1;
}
} // namespace

const char *visibility_source_failure() noexcept {
    return source_failure;
}

bool VisibilitySource::hidden(const VisibilitySourceOps &ops, void *object,
                              void *descriptor) const noexcept {
    if (!leased_) {
        return true;
    }
    if (object != object_ || descriptor != descriptor_) {
        return false;
    }
    try {
        unsigned char observed = 1;
        return ops.read(object, descriptor, &observed) == 0 && observed == 0;
    } catch (...) {
        return false;
    }
}

bool VisibilitySource::restore(const VisibilitySourceOps &ops, void *object, void *descriptor) {
    // Put back the exact OEM slot: its former value, or no local entry.
    if (had_local_) {
        ops.write(object, descriptor, local_);
    } else {
        ops.erase(object, descriptor);
    }
    VisibilitySourceEntry local{};
    const int present = local_entry(ops, object, descriptor, local);
    if (present < 0) {
        return fail("stock value-source storage unreadable");
    }
    if (present != (had_local_ ? 1 : 0) || (had_local_ && local.value != local_)) {
        return fail("stock local value restoration unconfirmed");
    }
    unsigned char observed = 0;
    if (ops.read(object, descriptor, &observed) != 0) {
        return fail("stock visible value is unreadable");
    }
    leased_ = false;
    object_ = descriptor_ = nullptr;
    return true;
}

bool VisibilitySource::set(const VisibilitySourceOps &ops, void *object, void *descriptor,
                           bool hidden) noexcept {
    source_failure = nullptr;
    if (!object || !descriptor || !ops.stack || !ops.read || !ops.write || !ops.erase ||
        (object_ && (object_ != object || descriptor_ != descriptor))) {
        return fail("visibility source contract unavailable");
    }
    if (!leased_ && !hidden) {
        return true;
    }
    try {
        if (leased_ && !hidden) {
            return restore(ops, object, descriptor);
        }
        if (!leased_) {
            VisibilitySourceEntry local{};
            const int present = local_entry(ops, object, descriptor, local);
            if (present < 0) {
                return fail("stock value-source storage unreadable");
            }
            if (present == 1 && local.value > 1) {
                return fail("stock local value is unreadable");
            }
            had_local_ = present == 1;
            local_     = present == 1 ? local.value : 0;
            // The slot is ours from the first write on, even when the OEM
            // raises after registering the entry, so restore still finds it.
            leased_     = true;
            object_     = object;
            descriptor_ = descriptor;
            try {
                ops.write(object, descriptor, 0);
            } catch (...) {
                restore(ops, object, descriptor);
                return fail("stock local value write raised an exception");
            }
        }
        VisibilitySourceEntry local{};
        const int       present  = local_entry(ops, object, descriptor, local);
        unsigned char   observed = 1;
        if (present == 1 && local.value == 0 && ops.read(object, descriptor, &observed) == 0 &&
            observed == 0) {
            return true;
        }
        // Not hidden: the stock node must be back before this is reported.
        restore(ops, object, descriptor);
        if (present < 0) {
            return fail("stock value-source storage unreadable");
        }
        return fail("stock local value did not hide the stock node");
    } catch (...) {
        // The slot state is unknown; keep the lease so stop still restores it.
        return fail("stock local value change raised an exception");
    }
}

} // namespace minimalist
