#include "../src/visibility_source.h"

#include <cassert>
#include <cstring>
#include <initializer_list>

using minimalist::VisibilitySource;
using minimalist::VisibilitySourceEntry;
using minimalist::VisibilitySourceOps;
using minimalist::visibility_source_failure;

namespace {

// Models the Kanzi Node.Visible storage of one stock node: entries sorted by
// descending precedence and at most one local entry (precedence 3, no owner),
// exactly the layout the OEM libkzcore.so keeps. addPropertyValueSource cannot
// reach the local precedence, so the fixture offers only the two OEM calls:
// setProperty (write) and removeLocalValue (erase).
struct Fixture {
    VisibilitySourceEntry entries[8];
    unsigned char bytes[8];
    unsigned count{};
    bool available{true};
    // Number of upcoming writes that register the local entry and then raise.
    unsigned raise_writes{};
    bool refuse_erase{};
    // A property modifier that keeps the final value visible.
    bool modifiers{};
    unsigned writes{};
    unsigned erases{};

    explicit Fixture(std::initializer_list<unsigned> precedences) {
        unsigned index = 0;
        for (const auto precedence : precedences) {
            entries[index] = {&bytes[index], precedence == 3 ? nullptr : &bytes[index],
                              precedence, 1};
            bytes[index]   = 1;
            ++index;
        }
        count = index;
    }

    int local() const {
        return count && entries[0].precedence == 3 ? 0 : -1;
    }

    unsigned char final_value() const {
        if (modifiers || !count) {
            return 1;
        }
        return bytes[0];
    }
};

Fixture &fixture(const void *object) {
    return *const_cast<Fixture *>(static_cast<const Fixture *>(object));
}

int stack(const void *object, void *, VisibilitySourceEntry *entries, unsigned capacity) {
    const auto &source = fixture(object);
    if (!source.available) {
        return -1;
    }
    for (unsigned index = 0; index < source.count && index < capacity; ++index) {
        entries[index] = source.entries[index];
        // The copy carries the value byte the source address points to.
        const auto *byte = static_cast<const unsigned char *>(source.entries[index].source);
        entries[index].value = byte ? *byte : 0xff;
    }
    return static_cast<int>(source.count);
}

int read(const void *object, void *, unsigned char *value) {
    const auto &source = fixture(object);
    if (!source.available) {
        return -1;
    }
    *value = source.final_value();
    return 0;
}

void write(void *object, void *, unsigned char value) {
    auto &target = fixture(object);
    if (target.raise_writes) {
        // Kanzi registers the local entry before its handler pass can raise.
        --target.raise_writes;
        assert(target.local() == 0);
        target.bytes[0] = value;
        throw 1;
    }
    ++target.writes;
    const int local = target.local();
    if (local >= 0) {
        target.bytes[local] = value;
        return;
    }
    assert(target.count < 8);
    for (unsigned index = target.count; index > 0; --index) {
        target.entries[index] = target.entries[index - 1];
        target.entries[index].source = &target.bytes[index];
        target.bytes[index] = target.bytes[index - 1];
    }
    target.entries[0] = {&target.bytes[0], nullptr, 3, 0};
    target.bytes[0]   = value;
    ++target.count;
}

void erase(void *object, void *) {
    auto &target = fixture(object);
    if (target.refuse_erase) {
        return;
    }
    ++target.erases;
    if (target.local() < 0) {
        return;
    }
    for (unsigned index = 1; index < target.count; ++index) {
        target.entries[index - 1] = target.entries[index];
        target.entries[index - 1].source = &target.bytes[index - 1];
        target.bytes[index - 1] = target.bytes[index];
    }
    --target.count;
}

constexpr VisibilitySourceOps operations{stack, read, write, erase};

bool fails(const char *reason) {
    return std::strcmp(visibility_source_failure(), reason) == 0;
}
} // namespace

int main() {
    // The OEM local value sits above every other source. Hiding leases that
    // slot, and unhide puts the exact OEM value back.
    Fixture oem{3, 2};
    oem.bytes[1] = 0;
    VisibilitySource source;
    assert(source.set(operations, &oem, &oem, true));
    assert(visibility_source_failure() == nullptr);
    assert(oem.writes == 1 && oem.count == 2 && oem.final_value() == 0);
    assert(oem.entries[0].precedence == 3 && oem.entries[0].owner == nullptr);
    assert(oem.entries[1].precedence == 2 && oem.bytes[1] == 0);
    assert(source.hidden(operations, &oem, &oem));
    // A repeated request proves the lease without writing again.
    assert(source.set(operations, &oem, &oem, true));
    assert(oem.writes == 1);
    assert(source.set(operations, &oem, &oem, false));
    assert(oem.writes == 2 && oem.erases == 0 && oem.count == 2);
    assert(oem.bytes[0] == 1 && oem.bytes[1] == 0 && oem.final_value() == 1);
    assert(source.hidden(operations, &oem, &oem));
    assert(source.set(operations, &oem, &oem, false));
    assert(oem.writes == 2);

    // Without an OEM local value the lease is returned as "no local entry",
    // so a state manager or binding source keeps deciding.
    Fixture styled{2};
    VisibilitySource fallback;
    assert(fallback.set(operations, &styled, &styled, true));
    assert(styled.count == 2 && styled.final_value() == 0);
    assert(fallback.set(operations, &styled, &styled, false));
    assert(styled.count == 1 && styled.erases == 1 && styled.final_value() == 1);
    assert(styled.entries[0].precedence == 2);

    // An OEM re-show takes the slot back: the lease no longer hides the node,
    // a repeated hide reports it and leaves the OEM value alone.
    Fixture reshown{3};
    VisibilitySource observed;
    assert(observed.set(operations, &reshown, &reshown, true));
    assert(observed.hidden(operations, &reshown, &reshown));
    reshown.bytes[0] = 1;
    assert(!observed.hidden(operations, &reshown, &reshown));
    assert(!observed.set(operations, &reshown, &reshown, true));
    assert(fails("stock local value did not hide the stock node"));
    assert(reshown.writes == 2 && reshown.bytes[0] == 1 && reshown.count == 1);
    assert(observed.hidden(operations, &reshown, &reshown));

    // A modifier that keeps the node visible fails the hide after the OEM
    // value is already back in place.
    Fixture modified{3, 1};
    modified.modifiers = true;
    VisibilitySource modifier;
    assert(!modifier.set(operations, &modified, &modified, true));
    assert(fails("stock local value did not hide the stock node"));
    assert(modified.writes == 2 && modified.bytes[0] == 1 && modified.count == 2);
    assert(!modifier.set(operations, &modified, &modified, true));
    assert(modified.writes == 4);

    // Unreadable OEM state is refused before anything is written.
    Fixture unreadable{3};
    unreadable.entries[0].source = nullptr;
    VisibilitySource cautious;
    assert(!cautious.set(operations, &unreadable, &unreadable, true));
    assert(fails("stock local value is unreadable"));
    assert(unreadable.writes == 0);
    Fixture missing{3};
    missing.available = false;
    assert(!cautious.set(operations, &missing, &missing, true));
    assert(fails("stock value-source storage unreadable"));
    assert(missing.writes == 0);

    // A refused erase keeps the lease until the slot is really back.
    Fixture stubborn{2};
    VisibilitySource lease;
    assert(lease.set(operations, &stubborn, &stubborn, true));
    stubborn.refuse_erase = true;
    assert(!lease.set(operations, &stubborn, &stubborn, false));
    assert(fails("stock local value restoration unconfirmed"));
    assert(lease.hidden(operations, &stubborn, &stubborn) && stubborn.final_value() == 0);
    stubborn.available = false;
    stubborn.refuse_erase = false;
    assert(!lease.set(operations, &stubborn, &stubborn, false));
    assert(fails("stock value-source storage unreadable"));
    assert(stubborn.erases == 1 && stubborn.count == 1);
    stubborn.available = true;
    assert(lease.set(operations, &stubborn, &stubborn, false));
    assert(stubborn.erases == 2 && stubborn.count == 1 && stubborn.final_value() == 1);
    assert(lease.hidden(operations, &stubborn, &stubborn));

    // An OEM exception after the local entry was registered still restores it.
    Fixture raising{3};
    VisibilitySource guarded;
    raising.raise_writes = 1;
    assert(!guarded.set(operations, &raising, &raising, true));
    assert(fails("stock local value write raised an exception"));
    assert(raising.bytes[0] == 1 && raising.count == 1 && raising.final_value() == 1);
    assert(guarded.hidden(operations, &raising, &raising));
    assert(guarded.set(operations, &raising, &raising, true));
    assert(raising.final_value() == 0);
    // When the restoring write raises as well, the lease survives for stop.
    raising.raise_writes = 1;
    raising.bytes[0]     = 1;
    assert(!guarded.set(operations, &raising, &raising, true));
    assert(fails("stock local value change raised an exception"));
    assert(!guarded.hidden(operations, &raising, &raising));
    assert(guarded.set(operations, &raising, &raising, false));
    assert(raising.bytes[0] == 1 && raising.final_value() == 1);

    // Incomplete contracts and foreign targets are rejected without writes.
    assert(guarded.set(operations, &raising, &raising, true));
    Fixture foreign{3};
    assert(!guarded.set({nullptr, read, write, erase}, &foreign, &foreign, true));
    assert(fails("visibility source contract unavailable"));
    assert(!guarded.set(operations, &foreign, &foreign, true));
    assert(!guarded.set(operations, &foreign, &foreign, false));
    assert(!guarded.hidden(operations, &foreign, &foreign));
    assert(foreign.writes == 0);
    VisibilitySource idle;
    assert(idle.set(operations, &foreign, &foreign, false));
    assert(foreign.writes == 0 && idle.hidden(operations, &foreign, &foreign));
}
