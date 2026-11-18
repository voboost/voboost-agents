#include "resource_host.h"
#include "voboost_locale_object_host_v1.h"

namespace {
struct View {
    const void *data;
    size_t      size;
};
struct Shared {
    void *object, *owner;
    ~Shared() {}
};
struct Borrowed {
    void *object, *owner;
};
using Screen  = Shared (*)();
using Release = void (*)(void *);
using Manager = void *(*)(const void *);
using Add     = void (*)(void *, View);
using Acquire = Shared (*)(void *, View);
using Loaded  = bool (*)(const void *);
using Root    = Shared (*)(void *);
using Find    = Shared (*)(const void *, View);
using Cast    = void *(*)(const void *, const void *, const void *, ptrdiff_t);
using Final   = const void *(*)(const void *, void *);
using Select  = bool (*)(void *, View);
static const VbcHostV2                   *host;
static const VbcPrivateLocaleAuthorityV1 *authority;
static const VbcPrivateLocaleContentV1   *content;
static const VbcLocaleViewSelectorV1     *view_selector;
static const VbcLocaleObjectHostV1       *objects;
static const VbcLocaleHostV1             *observation;
static Screen                             screen;
static Release                            release;
static Manager                            manager;
static Add                                add;
static Acquire                            acquire;
static Loaded                             loaded;
static Root                               root;
static Find                               find;
static Cast                               cast;
static Final                              final_value;
static Select                             select_dictionary;
static const void                        *resource_type, *dictionary_type, *selector_type;
static uint64_t token, screen_id, manager_id, original_dictionary, private_dictionary_id;
static bool     attempted, mutated, terminal;

static unsigned char state_lock;
static uint64_t      stop_epoch, lifecycle_epoch;
struct Snapshot {
    VbcPrivateLocaleLeaseV1 value = {};
    bool                    held  = false;
    Snapshot() {
        value.size = sizeof(value);
    }
    ~Snapshot() {
        if (held) {
            authority->release_snapshot(value.token);
        }
    }
    bool acquire(uint32_t index) {
        if (held) {
            authority->release_snapshot(value.token);
        }
        held       = false;
        value      = {};
        value.size = sizeof(value);
        held       = authority->snapshot(index, &value) == 1;
        return held;
    }
    void take(Snapshot &other) {
        if (held) {
            authority->release_snapshot(value.token);
        }
        value      = other.value;
        held       = other.held;
        other.held = false;
    }
};
struct FrameGuard {
    bool held;
    FrameGuard() : held(!__atomic_test_and_set(&state_lock, __ATOMIC_ACQUIRE)) {}
    ~FrameGuard() {
        if (held) {
            __atomic_clear(&state_lock, __ATOMIC_RELEASE);
        }
    }
};
struct Pin {
    void *owner;
    ~Pin() {
        if (owner) {
            release(owner);
        }
    }
};
static bool same(VbcPrivateLocaleTextV1 a, VbcPrivateLocaleTextV1 b) {
    if (a.size != b.size || (!a.data && a.size) || (!b.data && b.size)) {
        return false;
    }
    for (size_t i = 0; i < a.size; ++i) {
        if (a.data[i] != b.data[i]) {
            return false;
        }
    }
    return true;
}
static void clear(VbcPrivateLocaleReceiptV1 *out) {
    *out      = {};
    out->size = sizeof(*out);
}
static bool lease_valid(const VbcPrivateLocaleLeaseV1 &lease) {
    const char prefix[] = "kzb://voboost-localization/Locales/voboost-ru-";
    if (lease.size != sizeof(lease) || !lease.token || lease.owner < VBC_LOCALE_GAUGE ||
        lease.owner > VBC_LOCALE_LIGHT || !lease.pack || lease.pack_size < 16 ||
        lease.pack_size > static_cast<size_t>(16) * 1024 * 1024 || !lease.entries ||
        !lease.entry_count || lease.entry_count > 4096 || !lease.dictionary_uri.data ||
        lease.dictionary_uri.size <= sizeof(prefix) - 1 || lease.dictionary_uri.size >= 256) {
        return false;
    }
    for (size_t i = 0; i < sizeof(prefix) - 1; ++i) {
        if (lease.dictionary_uri.data[i] != prefix[i]) {
            return false;
        }
    }
    for (size_t i = sizeof(prefix) - 1; i < lease.dictionary_uri.size; ++i) {
        char c = lease.dictionary_uri.data[i];
        if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
            return false;
        }
    }
    size_t bytes = 0;
    for (size_t i = 0; i < lease.entry_count; ++i) {
        const auto &entry = lease.entries[i];
        if (!entry.key.data || !entry.key.size || entry.key.size > 255 || !entry.value.data ||
            entry.value.size > 16384) {
            return false;
        }
        if (bytes > static_cast<size_t>(16) * 1024 * 1024 - entry.key.size - entry.value.size) {
            return false;
        }
        bytes += entry.key.size + entry.value.size;
    }
    return true;
}
static bool current(uint64_t value) {
    return __atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE) == lifecycle_epoch && !terminal &&
           value && authority && authority->current(value) == 1 && !terminal &&
           __atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE) == lifecycle_epoch;
}
static int initialize(const VbcHostV2 *candidate, const VbcPrivateLocaleAuthorityV1 *a,
                      const VbcPrivateLocaleContentV1 *c, const VbcLocaleViewSelectorV1 *v) {
    uint64_t   entering = __atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE);
    FrameGuard state;
    if (!state.held || attempted || mutated || entering == UINT64_MAX) {
        return 1;
    }
    terminal        = false;
    lifecycle_epoch = entering;
    host            = nullptr;
    authority       = nullptr;
    content         = nullptr;
    view_selector   = nullptr;
    if (!candidate || candidate->abi != VBC_HOST_ABI_V2 || candidate->size < sizeof(*candidate) ||
        !candidate->resolve || !candidate->ui_ready || !a || a->abi != 1 || a->size < sizeof(*a) ||
        !a->count || !a->snapshot || !a->current || !a->retain_until_owner_restart ||
        !a->release_snapshot || !c || c->abi != 1 || c->size < sizeof(*c) || !c->compatible ||
        !c->read_value || !v || v->abi != 1 || v->size < sizeof(*v) || !v->begin || !v->select ||
        !v->stop || !v->detach) {
        return 1;
    }
    auto resolve      = candidate->resolve;
    auto object_entry = reinterpret_cast<VbcLocaleObjectHostEntryV1>(
            resolve(nullptr, "vbc_locale_object_host_v1"));
    auto observation_entry =
            reinterpret_cast<VbcLocaleHostEntryV1>(resolve(nullptr, "vbc_locale_host_v1"));
    objects     = object_entry ? object_entry() : nullptr;
    observation = observation_entry ? observation_entry() : nullptr;
    if (!objects || objects->abi != 1 || objects->size < sizeof(*objects) ||
        !objects->property_object || !objects->property_descriptor || !objects->current_owner ||
        !observation || observation->abi != 1 || observation->size < sizeof(*observation) ||
        !observation->prepare || !observation->observe) {
        return 1;
    }
    const char *ui = "/lib64/libkzcoreui.so";
    screen         = reinterpret_cast<Screen>(resolve(nullptr, "_Z20getApplicationScreenv"));
    release        = reinterpret_cast<Release>(resolve(
            nullptr, "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv"));
    manager = reinterpret_cast<Manager>(resolve(ui, "_ZNK5kanzi6Object18getResourceManagerEv"));
    add = reinterpret_cast<Add>(resolve(ui, "_ZN5kanzi15ResourceManager10addKzbFileEN5boost17basic_"
                                            "string_viewIKhSt11char_traitsIS3_EEE"));
    acquire = reinterpret_cast<Acquire>(
            resolve(ui, "_ZN5kanzi15ResourceManager18tryAcquireResourceEN5boost17basic_string_"
                        "viewIcSt11char_traitsIcEEE"));
    loaded = reinterpret_cast<Loaded>(resolve(ui, "_ZNK5kanzi8Resource8isLoadedEv"));
    root   = reinterpret_cast<Root>(resolve(ui, "_ZN5kanzi4Node25acquireResourceDictionaryEv"));
    find = reinterpret_cast<Find>(resolve(ui, "_ZNK5kanzi18ResourceDictionary14findDictionaryEN5boo"
                                              "st17basic_string_viewIcSt11char_traitsIcEEE"));
    cast = reinterpret_cast<Cast>(resolve(nullptr, "__dynamic_cast"));
    final_value = reinterpret_cast<Final>(
            resolve("/lib64/libkzcore.so", "_ZNK5kanzi14PropertyObject19getFinalValueSourceERNS_"
                                           "30AbstractPropertyTypeDescriptorE"));
    select_dictionary = reinterpret_cast<Select>(
            resolve(ui, "_ZN5kanzi26ResourceDictionarySelector16selectDictionaryEN5boost17basic_"
                        "string_viewIcSt11char_traitsIcEEE"));
    resource_type   = resolve(ui, "_ZTIN5kanzi8ResourceE");
    dictionary_type = resolve(ui, "_ZTIN5kanzi18ResourceDictionaryE");
    selector_type   = resolve(ui, "_ZTIN5kanzi26ResourceDictionarySelectorE");
    if (!screen || !release || !manager || !add || !acquire || !loaded || !root || !find || !cast ||
        !final_value || !select_dictionary || !resource_type || !dictionary_type ||
        !selector_type) {
        return 1;
    }
    if (__atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE) != entering) {
        terminal = true;
        return 1;
    }
    host          = candidate;
    authority     = a;
    content       = c;
    view_selector = v;
    token = screen_id = manager_id = original_dictionary = private_dictionary_id = 0;
    return 0;
}
static VbcPrivateLocaleResultV1 apply(VbcPrivateLocaleReceiptV1 *out) {
    if (!out || out->size < sizeof(*out)) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    clear(out);
    FrameGuard frame_guard;
    if (!frame_guard.held) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    if (terminal || __atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE) != lifecycle_epoch) {
        return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
    }
    if (!host || !authority || !content) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    Snapshot lease_snapshot;
    auto    &lease      = lease_snapshot.value;
    uint32_t candidates = authority->count();
    if (candidates > 64) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    bool found = false;
    for (uint32_t i = 0; i < candidates; ++i) {
        Snapshot next;
        if (next.acquire(i) && lease_valid(next.value) && current(next.value.token) &&
            (!attempted || next.value.token == token)) {
            lease_snapshot.take(next);
            found = true;
            break;
        }
    }
    if (!found) {
        if (attempted) {
            terminal = true;
            return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        }
        return VBC_PRIVATE_LOCALE_WAITING_PACK;
    }
    if (attempted && lease.token != token) {
        terminal = true;
        return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
    }
    if (!host->ui_ready()) {
        return VBC_PRIVATE_LOCALE_WAITING_UI;
    }
    if (observation->prepare(static_cast<VbcLocaleOwnerV1>(lease.owner)) != VBC_LOCALE_OK) {
        return VBC_PRIVATE_LOCALE_WAITING_UI;
    }
    VbcLocaleObservationV1 observed = {};
    observed.size                   = sizeof(observed);
    if (observation->observe(static_cast<VbcLocaleOwnerV1>(lease.owner), &observed) !=
                VBC_LOCALE_OK ||
        !observed.screen_identity || !(observed.capabilities & VBC_LOCALE_CAN_OBSERVE)) {
        return VBC_PRIVATE_LOCALE_WAITING_UI;
    }
    try {
        Shared current_screen = screen();
        Pin    screen_pin{current_screen.owner};
        if (!current_screen.object || !current_screen.owner ||
            reinterpret_cast<uintptr_t>(current_screen.object) != observed.screen_identity) {
            return VBC_PRIVATE_LOCALE_WAITING_UI;
        }
        void *rm = manager(current_screen.object);
        if (!rm) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        if (attempted && (screen_id != observed.screen_identity ||
                          manager_id != reinterpret_cast<uintptr_t>(rm))) {
            terminal = true;
            return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        }
        Shared dictionaries = root(current_screen.object);
        Pin    dictionaries_pin{dictionaries.owner};
        if (!dictionaries.object || !dictionaries.owner) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        Shared locales = find(dictionaries.object, {"Locales", 7});
        Pin    locales_pin{locales.owner};
        if (!locales.object || !locales.owner) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        void *selector = cast(locales.object, dictionary_type, selector_type, 0);
        if (!selector) {
            return VBC_PRIVATE_LOCALE_UNSUPPORTED;
        }
        void *property_object = objects->property_object(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT,
                                                         selector);
        const void *descriptor =
                objects->property_descriptor(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT);
        if (!property_object || !descriptor) {
            return VBC_PRIVATE_LOCALE_UNSUPPORTED;
        }
        auto selected = reinterpret_cast<const Borrowed *>(
                final_value(property_object, *static_cast<void *const *>(descriptor)));
        if (!selected || !selected->object || !selected->owner) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        if (!attempted) {
            void *stock_dictionary = cast(selected->object, resource_type, dictionary_type, 0);
            if (!stock_dictionary) {
                return VBC_PRIVATE_LOCALE_READBACK_FAILED;
            }
            unsigned matches = 0;
            Snapshot chosen;
            for (uint32_t i = 0; i < candidates; ++i) {
                Snapshot next;
                if (!next.acquire(i) || !lease_valid(next.value) ||
                    next.value.owner != lease.owner || !current(next.value.token)) {
                    continue;
                }
                if (content->compatible(stock_dictionary, next.value.entries,
                                        next.value.entry_count) == 1) {
                    chosen.take(next);
                    ++matches;
                }
            }
            if (matches != 1) {
                return VBC_PRIVATE_LOCALE_UNSUPPORTED;
            }
            lease_snapshot.take(chosen);
            if (!current(lease.token) || view_selector->begin() != VBC_LOCALE_OK ||
                !current(lease.token)) {
                return VBC_PRIVATE_LOCALE_WAITING_UI;
            }
            original_dictionary = reinterpret_cast<uintptr_t>(
                    cast(selected->object, resource_type, dictionary_type, 0));
            if (!original_dictionary) {
                return VBC_PRIVATE_LOCALE_READBACK_FAILED;
            }
            if (authority->retain_until_owner_restart(lease.token) != 1 || !current(lease.token)) {
                return VBC_PRIVATE_LOCALE_WAITING_PACK;
            }
            token      = lease.token;
            screen_id  = observed.screen_identity;
            manager_id = reinterpret_cast<uintptr_t>(rm);
            attempted  = true;
            add(rm, {lease.pack, lease.pack_size});
        }
        if (!current(token)) {
            terminal = true;
            return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        }
        Shared expected = acquire(rm, {lease.dictionary_uri.data, lease.dictionary_uri.size});
        Pin    expected_pin{expected.owner};
        if (!expected.object || !expected.owner || !loaded(expected.object)) {
            return VBC_PRIVATE_LOCALE_WAITING_PACK;
        }
        void *dictionary = cast(expected.object, resource_type, dictionary_type, 0);
        if (!dictionary) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        private_dictionary_id = reinterpret_cast<uintptr_t>(dictionary);
        // Full signed ledger content readback is mandatory before selection.
        for (size_t i = 0; i < lease.entry_count; ++i) {
            VbcPrivateLocaleTextV1 actual = {};
            if (content->read_value(dictionary, lease.entries[i].key, &actual) != 1 ||
                !same(actual, lease.entries[i].value)) {
                return VBC_PRIVATE_LOCALE_READBACK_FAILED;
            }
        }
        if (!current(token)) {
            terminal = true;
            return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        }
        if (view_selector->select(VBC_VIEW_LOCALE_RU) != VBC_LOCALE_OK) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        mutated = true;
        if (!current(token)) {
            return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        }
        if (!select_dictionary(selector, {lease.dictionary_uri.data, lease.dictionary_uri.size})) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        selected = reinterpret_cast<const Borrowed *>(
                final_value(property_object, *static_cast<void *const *>(descriptor)));
        if (!selected || !selected->object || !selected->owner ||
            cast(selected->object, resource_type, dictionary_type, 0) != dictionary ||
            !loaded(expected.object) || !current(token)) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        VbcLocaleObservationV1 fresh = {};
        fresh.size                   = sizeof(fresh);
        if (observation->observe(static_cast<VbcLocaleOwnerV1>(lease.owner), &fresh) !=
                    VBC_LOCALE_OK ||
            fresh.screen_identity != screen_id || !current(token)) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        const char russian[] = "russian";
        for (size_t i = 0; i < sizeof(russian); ++i) {
            if (fresh.locale[i] != russian[i]) {
                return VBC_PRIVATE_LOCALE_READBACK_FAILED;
            }
        }
        out->lease            = token;
        out->screen           = screen_id;
        out->manager          = manager_id;
        out->dictionary       = reinterpret_cast<uintptr_t>(dictionary);
        out->verified_entries = lease.entry_count;
        return VBC_PRIVATE_LOCALE_APPLIED;
    } catch (...) {
        if (attempted) {
            terminal = true;
        }
        return attempted ? VBC_PRIVATE_LOCALE_RELOAD_REQUIRED : VBC_PRIVATE_LOCALE_READBACK_FAILED;
    }
}
static bool selected_readback(VbcPrivateLocaleReceiptV1 *out, uint64_t required_dictionary) {
    auto owner = objects->current_owner();
    if (!owner) {
        return false;
    }
    VbcLocaleObservationV1 observed = {};
    observed.size                   = sizeof(observed);
    if (observation->observe(static_cast<VbcLocaleOwnerV1>(owner), &observed) != VBC_LOCALE_OK ||
        !observed.screen_identity || observed.size != sizeof(observed) || observed.owner != owner ||
        !(observed.capabilities & VBC_LOCALE_CAN_OBSERVE)) {
        return false;
    }
    Shared current_screen = screen();
    Pin    screen_pin{current_screen.owner};
    if (!current_screen.object || !current_screen.owner ||
        reinterpret_cast<uintptr_t>(current_screen.object) != observed.screen_identity ||
        (attempted && observed.screen_identity != screen_id)) {
        return false;
    }
    void *rm = manager(current_screen.object);
    if (!rm || (attempted && reinterpret_cast<uintptr_t>(rm) != manager_id)) {
        return false;
    }
    Shared dictionaries = root(current_screen.object);
    Pin    dictionaries_pin{dictionaries.owner};
    if (!dictionaries.object || !dictionaries.owner) {
        return false;
    }
    Shared locales = find(dictionaries.object, {"Locales", 7});
    Pin    locales_pin{locales.owner};
    if (!locales.object || !locales.owner) {
        return false;
    }
    void *selector = cast(locales.object, dictionary_type, selector_type, 0);
    if (!selector) {
        return false;
    }
    void       *object = objects->property_object(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT, selector);
    const void *descriptor = objects->property_descriptor(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT);
    if (!object || !descriptor) {
        return false;
    }
    auto selected = reinterpret_cast<const Borrowed *>(
            final_value(object, *static_cast<void *const *>(descriptor)));
    if (!selected || !selected->object || !selected->owner || !loaded(selected->object)) {
        return false;
    }
    void *dictionary = cast(selected->object, resource_type, dictionary_type, 0);
    if (!dictionary ||
        (required_dictionary && reinterpret_cast<uintptr_t>(dictionary) != required_dictionary)) {
        return false;
    }
    if (out) {
        out->screen     = observed.screen_identity;
        out->manager    = reinterpret_cast<uintptr_t>(rm);
        out->dictionary = reinterpret_cast<uintptr_t>(dictionary);
        out->lease      = token;
    }
    return true;
}
static VbcPrivateLocaleResultV1 select_builtin(VbcViewLocaleV1            locale,
                                               VbcPrivateLocaleReceiptV1 *out) {
    if (!out || out->size < sizeof(*out)) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    clear(out);
    FrameGuard state;
    if (!state.held) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    if (terminal || __atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE) != lifecycle_epoch) {
        return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
    }
    if (!host || !view_selector || (locale != VBC_VIEW_LOCALE_EN && locale != VBC_VIEW_LOCALE_ZH)) {
        return VBC_PRIVATE_LOCALE_UNSUPPORTED;
    }
    if (!host->ui_ready()) {
        return VBC_PRIVATE_LOCALE_WAITING_UI;
    }

    if (attempted && !current(token)) {
        return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
    }
    try {
        if (view_selector->select(locale) != VBC_LOCALE_OK || !selected_readback(out, 0) ||
            out->dictionary == private_dictionary_id) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        // Audited source namespaces from both retained container formats.
        // These are candidates only, never owner/profile admission gates.
        const char        *english[] = {"kzb://gauge_normal/Locales/english",
                                        "kzb://point_normal/Locales/english",
                                        "kzb://light_normal/Locales/english",
                                        "kzb://kanzi-hmi-ignoffstate/Locales/english"};
        const char        *chinese[] = {"kzb://gauge_normal/Locales/chinese",
                                        "kzb://point_normal/Locales/chinese",
                                        "kzb://light_normal/Locales/chinese",
                                        "kzb://kanzi-hmi-ignoffstate/Locales/chinese"};
        const char *const *uris      = locale == VBC_VIEW_LOCALE_EN ? english : chinese;
        unsigned           matches   = 0;
        for (unsigned n = 0; n < 4; ++n) {
            size_t length = 0;
            while (uris[n][length]) {
                ++length;
            }
            Shared expected = acquire(reinterpret_cast<void *>(out->manager), {uris[n], length});
            Pin    expected_pin{expected.owner};
            if (expected.object && expected.owner && loaded(expected.object) &&
                reinterpret_cast<uintptr_t>(cast(expected.object, resource_type, dictionary_type,
                                                 0)) == out->dictionary) {
                ++matches;
            }
        }
        if (matches != 1) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        VbcPrivateLocaleReceiptV1 fresh = {};
        fresh.size                      = sizeof(fresh);
        if (!selected_readback(&fresh, out->dictionary) || fresh.screen != out->screen ||
            fresh.manager != out->manager) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        VbcLocaleObservationV1 actual = {};
        actual.size                   = sizeof(actual);
        auto owner                    = objects->current_owner();
        if (!owner ||
            observation->observe(static_cast<VbcLocaleOwnerV1>(owner), &actual) != VBC_LOCALE_OK) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        const char *name = locale == VBC_VIEW_LOCALE_EN ? "english" : "chinese";
        size_t      i    = 0;
        for (; name[i]; ++i) {
            if (actual.locale[i] != name[i]) {
                return VBC_PRIVATE_LOCALE_READBACK_FAILED;
            }
        }
        if (actual.locale[i] || actual.screen_identity != out->screen || actual.owner != owner) {
            return VBC_PRIVATE_LOCALE_READBACK_FAILED;
        }
        if (__atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE) != lifecycle_epoch ||
            (attempted && !current(token))) {
            return VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        }
        return VBC_PRIVATE_LOCALE_APPLIED;
    } catch (...) {
        return VBC_PRIVATE_LOCALE_READBACK_FAILED;
    }
}
static VbcStopOutcomeV2 stop() {
    uint64_t epoch = __atomic_load_n(&stop_epoch, __ATOMIC_ACQUIRE);
    while (epoch != UINT64_MAX &&
           !__atomic_compare_exchange_n(&stop_epoch, &epoch, epoch + 1, false, __ATOMIC_ACQ_REL,
                                        __ATOMIC_ACQUIRE)) {};
    FrameGuard state;
    if (!state.held) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    terminal = true;
    // Never release the lease or claim unloading based on Node.Locale alone.
    if (!attempted) {
        try {
            // Builtin selection also latches the selector. Preserve the current
            // verified EN/ZH choice while releasing that latch for the next ON.
            return view_selector ? view_selector->detach() : VBC_STOP_RESTORED;
        } catch (...) {
            return VBC_STOP_RELOAD_REQUIRED;
        }
    }
    try {
        if (host && host->ui_ready() && view_selector) {
            view_selector->stop(); /* Failure still requires restart. */
            selected_readback(nullptr, original_dictionary);
        }
    } catch (...) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    terminal = true;
    return VBC_STOP_RELOAD_REQUIRED;
}
} // namespace
extern "C" const VbcPrivateLocaleResourceV1 *vbc_private_locale_resource_v1() {
    static const VbcPrivateLocaleResourceV1 api = {1,     sizeof(api), initialize,
                                                   apply, stop,        select_builtin};
    return &api;
}
