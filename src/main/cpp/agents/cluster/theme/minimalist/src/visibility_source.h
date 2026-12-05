#ifndef VOBOOST_MINIMALIST_VISIBILITY_SOURCE_H
#define VOBOOST_MINIMALIST_VISIBILITY_SOURCE_H

namespace minimalist {

// One value-source entry of a stock property, copied from the OEM storage.
struct VisibilitySourceEntry {
    const void *source;
    const void *owner;
    // Kanzi PropertyValuePrecedence: 0 class default, 1 state manager,
    // 2 animation or binding, 3 local value.
    unsigned precedence;
    // First byte at the source, 0xff when unreadable.
    unsigned char value;
};

struct VisibilitySourceOps {
    // Copy up to capacity entries, top first, and return the total count,
    // or -1 when the storage is unreadable.
    int (*stack)(const void *object, void *descriptor, VisibilitySourceEntry *entries,
                 unsigned capacity);
    // Read the effective value.
    int (*read)(const void *object, void *descriptor, unsigned char *value);
    // Write the local value through PropertyObject::setProperty<bool>.
    void (*write)(void *object, void *descriptor, unsigned char value);
    // Erase the local value through PropertyObject::removeLocalValue.
    void (*erase)(void *object, void *descriptor);
};

// Static reason for the most recent failed step; null after a successful set.
const char *visibility_source_failure() noexcept;

// Kanzi keeps a local value as the top entry of the property storage.
// addPropertyValueSource rejects that precedence and no lower precedence can
// shadow it, so a VisibilitySource leases the stock local slot instead: it
// records the OEM value, writes false, and puts the exact original back.
class VisibilitySource {
public:
    VisibilitySource() = default;
    VisibilitySource(const VisibilitySource &) = delete;
    VisibilitySource &operator=(const VisibilitySource &) = delete;

    bool set(const VisibilitySourceOps &ops, void *object, void *descriptor, bool hidden) noexcept;
    // While leased, prove that the stock node is still hidden by our write.
    bool hidden(const VisibilitySourceOps &ops, void *object, void *descriptor) const noexcept;

private:
    // Writes the recorded OEM slot back and confirms it; the lease stays on
    // failure. OEM calls may raise: the caller catches.
    bool restore(const VisibilitySourceOps &ops, void *object, void *descriptor);

    void *object_{};
    void *descriptor_{};
    bool leased_{};
    bool had_local_{};
    unsigned char local_{};
};

} // namespace minimalist

#endif
