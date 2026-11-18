#include "voboost_cluster_agent_v3.h"
#include "voboost_locale_object_host_v1.h"
/* Admission copies every borrowed value. Module code stays loaded after stop. */
namespace {
constexpr unsigned Max = VBC_MAX_MODULES, Pairs = 32;
struct Pair {
    char key[65], value[257];
};
struct Values {
    Pair     pairs[Pairs];
    unsigned count;
};
struct Module {
    char                    id[97], file[513];
    Values                  fixed, effective;
    VbcKeyValueV2           configuration[Pairs];
    VbcNativeAgentContextV3 context;
    const VbcNativeAgentV3 *agent;
    bool                    active, ready, blocked, stopping;
    unsigned                events;
    uintptr_t               token;
    uint64_t                revision;
    VbcObservedStateV2      state;
    char                    reason[129];
};
struct Desired {
    bool     enabled[Max];
    Values   options[Max];
    uint64_t revision;
    char     sha[65];
};
static Module           modules[Max];
static unsigned         count;
static const VbcHostV2 *host;
static char             generation[65];
static Desired          pending, current, incoming;
static unsigned         lock, callbacks, observation_lock;
static bool             initialized, has_pending, has_desired, closing;
static uintptr_t        next_token;
static bool             eq(const char *a, const char *b) {
    if (!a || !b) {
        return false;
    }
    while (*a && *a == *b) {
        ++a;
        ++b;
    }
    return *a == *b;
}
static bool copy(char *out, const char *in, unsigned size) {
    if (!in) {
        return false;
    }
    unsigned i = 0;
    for (; in[i] && i + 1 < size; ++i) {
        out[i] = in[i];
    }
    out[i] = 0;
    return !in[i];
}
static bool identifier(const char *s, unsigned max) {
    if (!s || !*s) {
        return false;
    }
    unsigned n = 0;
    for (; *s; ++s) {
        if (++n > max || !((*s >= 'a' && *s <= 'z') || (*s >= 'A' && *s <= 'Z') ||
                           (*s >= '0' && *s <= '9') || *s == '_' || *s == '-')) {
            return false;
        }
    }
    return true;
}
static bool path(const char *s) {
    if (!s || *s != '/' || !s[1]) {
        return false;
    }
    const char *part = s + 1;
    for (const char *p = part;; ++p) {
        if ((unsigned)(p - s) > 512) {
            return false;
        }
        if (*p && (*p < 33 || *p > 126 || *p == '\\')) {
            return false;
        }
        if (!*p || *p == '/') {
            unsigned n = (unsigned)(p - part);
            if (!n || (n == 1 && part[0] == '.') || (n == 2 && part[0] == '.' && part[1] == '.')) {
                return false;
            }
            if (!*p) {
                return true;
            }
            part = p + 1;
        }
    }
}
static bool digest(const char *s) {
    if (!s) {
        return false;
    }
    for (unsigned i = 0; i < 64; ++i) {
        if (!((s[i] >= '0' && s[i] <= '9') || (s[i] >= 'a' && s[i] <= 'f'))) {
            return false;
        }
    }
    return s[64] == 0;
}
static bool values(Values &out, const VbcKeyValueV2 *in, unsigned n) {
    if (n > 16 || (n && !in)) {
        return false;
    }
    out.count = n;
    for (unsigned i = 0; i < n; ++i) {
        if (!in[i].value || !*in[i].value || !identifier(in[i].key, 64) ||
            !copy(out.pairs[i].key, in[i].key, 65) || !copy(out.pairs[i].value, in[i].value, 257)) {
            return false;
        }
        for (const char *p = out.pairs[i].value; *p; ++p) {
            if (*p < 32 || *p > 126) {
                return false;
            }
        }
        for (unsigned j = 0; j < i; ++j) {
            if (eq(out.pairs[i].key, out.pairs[j].key)) {
                return false;
            }
        }
    }
    return true;
}
static bool merge(Values &out, const Values &fixed, const Values &options) {
    out = fixed;
    for (unsigned i = 0; i < options.count; ++i) {
        for (unsigned j = 0; j < fixed.count; ++j) {
            if (eq(options.pairs[i].key, fixed.pairs[j].key)) {
                return false;
            }
        }
        out.pairs[out.count++] = options.pairs[i];
    }
    return true;
}
static bool same(const Values &a, const Values &b) {
    if (a.count != b.count) {
        return false;
    }
    for (unsigned i = 0; i < a.count; ++i) {
        bool found = false;
        for (unsigned j = 0; j < b.count; ++j) {
            if (eq(a.pairs[i].key, b.pairs[j].key) && eq(a.pairs[i].value, b.pairs[j].value)) {
                found = true;
            }
        }
        if (!found) {
            return false;
        }
    }
    return true;
}
static void acquire(void) {
    while (__atomic_exchange_n(&lock, 1, __ATOMIC_ACQUIRE)) {}
}
static void unlock(void) {
    __atomic_store_n(&lock, 0, __ATOMIC_RELEASE);
}
static void observation_acquire() {
    while (__atomic_exchange_n(&observation_lock, 1, __ATOMIC_ACQUIRE)) {}
}
static void observation_release() {
    __atomic_store_n(&observation_lock, 0, __ATOMIC_RELEASE);
}
static void emit(Module &m, VbcObservedStateV2 state, const char *reason) {
    __atomic_store_n(&m.state, state, __ATOMIC_RELEASE);
    copy(m.reason, reason, sizeof(m.reason));
    VbcModuleObservationV2 o = {
            sizeof(o),        m.id, state, m.reason, __atomic_load_n(&m.revision, __ATOMIC_ACQUIRE),
            (uint64_t)m.token};
    host->report(host->report_user, &o);
}
static void observe(Module &m, VbcObservedStateV2 state, const char *reason) {
    observation_acquire();
    emit(m, state, reason);
    observation_release();
}
static void repeat(Module &m) {
    observation_acquire();
    VbcModuleObservationV2 o = {sizeof(o),
                                m.id,
                                m.state,
                                m.reason,
                                __atomic_load_n(&m.revision, __ATOMIC_ACQUIRE),
                                __atomic_load_n(&m.token, __ATOMIC_ACQUIRE)};
    host->report(host->report_user, &o);
    observation_release();
}
static void report(void *user, VbcModuleStateV2 state, const char *reason) {
    uintptr_t token = (uintptr_t)user;
    char      bounded[VBC_MAX_REASON_BYTES + 1];
    if (!reason || !*reason || !copy(bounded, reason, VBC_MAX_REASON_BYTES + 1)) {
        return;
    }
    for (const char *p = bounded; *p; ++p) {
        if (*p < 32 || *p > 126) {
            return;
        }
    }
    observation_acquire();
    for (unsigned i = 0; i < count; ++i) {
        Module &m = modules[i];
        if (__atomic_load_n(&m.token, __ATOMIC_ACQUIRE) != token) {
            continue;
        }
        const bool stopping = __atomic_load_n(&m.stopping, __ATOMIC_ACQUIRE);
        const bool private_stop =
                stopping && eq(m.id, "i18n-ru") && state == VBC_MODULE_RELOAD_REQUIRED &&
                eq(bounded, "private locale resource stop requires owner restart");
        if (!__atomic_load_n(&m.active, __ATOMIC_ACQUIRE) && !private_stop) {
            continue;
        }
        if (state == VBC_MODULE_APPLIED && !__atomic_load_n(&m.ready, __ATOMIC_ACQUIRE)) {
            observation_release();
            return;
        }
        VbcObservedStateV2 mapped;
        switch (state) {
        case VBC_MODULE_WAITING_UI:
            mapped = VBC_OBSERVED_WAITING_UI;
            break;
        case VBC_MODULE_APPLIED:
            mapped = VBC_OBSERVED_APPLIED;
            break;
        case VBC_MODULE_FAILED:
            mapped = VBC_OBSERVED_FAILED;
            break;
        case VBC_MODULE_RELOAD_REQUIRED:
            mapped = VBC_OBSERVED_RELOAD_REQUIRED;
            break;
        default:
            observation_release();
            return;
        }
        emit(m, mapped, bounded);
        observation_release();
        return;
    }
    observation_release();
}
static VbcStopOutcomeV2 halt(Module &m) {
    __atomic_store_n(&m.active, false, __ATOMIC_RELEASE);
    while (__atomic_load_n(&m.events, __ATOMIC_ACQUIRE)) {}
    observe(m, VBC_OBSERVED_RESTORING, "stop requested");
    __atomic_store_n(&m.stopping, true, __ATOMIC_RELEASE);
    VbcStopOutcomeV2 result = m.agent->stop();
    __atomic_store_n(&m.stopping, false, __ATOMIC_RELEASE);
    __atomic_store_n(&m.ready, false, __ATOMIC_RELEASE);
    if (result == VBC_STOP_RESTORED) {
        observe(m, VBC_OBSERVED_DISABLED, "restore verified");
    } else {
        m.blocked = true;
        observation_acquire();
        const bool private_stop = result == VBC_STOP_RELOAD_REQUIRED && eq(m.id, "i18n-ru") &&
                                  m.state == VBC_OBSERVED_RELOAD_REQUIRED &&
                                  eq(m.reason,
                                     "private locale resource stop requires owner restart");
        if (!private_stop) {
            emit(m,
                 result == VBC_STOP_RELOAD_REQUIRED ? VBC_OBSERVED_RELOAD_REQUIRED
                                                    : VBC_OBSERVED_FAILED,
                 "restore not verified");
        }
        observation_release();
    }
    return result;
}
static void reconcile(void) {
    acquire();
    bool changed = has_pending;
    if (changed) {
        current     = pending;
        has_pending = false;
        has_desired = true;
    }
    unlock();
    if (!has_desired) {
        return;
    }
    for (unsigned i = 0; i < count; ++i) {
        Module &m         = modules[i];
        Values  effective = {};
        if (!merge(effective, m.fixed, current.options[i])) {
            continue;
        }
        if (changed) {
            __atomic_store_n(&m.revision, current.revision, __ATOMIC_RELEASE);
        }
        bool active = __atomic_load_n(&m.active, __ATOMIC_ACQUIRE);
        if (active && (!current.enabled[i] || !same(m.effective, effective))) {
            halt(m);
            active = false;
        }
        if (current.enabled[i] && !active && !m.blocked) {
            m.effective = effective;
            for (unsigned j = 0; j < effective.count; ++j) {
                m.configuration[j] = {m.effective.pairs[j].key, m.effective.pairs[j].value};
            }
            observation_acquire();
            __atomic_store_n(&m.token, ++next_token, __ATOMIC_RELEASE);
            observation_release();
            m.context = {
                    VBC_AGENT_ABI_V3, sizeof(m.context), host,  m.id, "cluster", m.configuration,
                    effective.count,  (void *)m.token,   report};
            observe(m, VBC_OBSERVED_LOADED, "module admitted");
            __atomic_store_n(&m.active, true, __ATOMIC_RELEASE);
            if (m.agent->start(&m.context)) {
                halt(m);
                m.blocked = true;
                observe(m, VBC_OBSERVED_FAILED, "module start failed");
            } else if (__atomic_load_n(&m.state, __ATOMIC_ACQUIRE) == VBC_OBSERVED_LOADED) {
                observe(m, VBC_OBSERVED_WAITING_UI, "awaiting native UI readback");
            }
        } else if (changed && !current.enabled[i] && !active && !m.blocked) {
            observe(m, VBC_OBSERVED_DISABLED, "module inactive");
        } else if (changed && (active || m.blocked) &&
                   static_cast<unsigned>(__atomic_load_n(&m.state, __ATOMIC_ACQUIRE)) != 0) {
            repeat(m);
        }
    }
}
static int initialize(const VbcHostV2 *h, const VbcRuntimeAuthorizationV2 *a) {
    if (__atomic_load_n(&initialized, __ATOMIC_ACQUIRE) || !h || h->abi != VBC_HOST_ABI_V2 ||
        h->size < sizeof(*h) || !h->resolve || !h->monotonic_ms || !h->log || !h->compatible ||
        !h->ui_ready || !h->report || !a || a->abi != VBC_RUNTIME_ABI_V2 || a->size < sizeof(*a) ||
        !digest(a->catalog_sha256) || !digest(a->generation_id) || a->module_count > Max ||
        (a->module_count && !a->modules)) {
        return -1;
    }
    count       = 0;
    has_pending = has_desired = false;
    for (unsigned i = 0; i < a->module_count; ++i) {
        const auto &v = a->modules[i];
        Module     &m = modules[i];
        m             = {};
        if (v.size < sizeof(v) || !identifier(v.id, 96) || !eq(v.domain, "cluster") ||
            !path(v.file) || !copy(m.id, v.id, sizeof(m.id)) ||
            !copy(m.file, v.file, sizeof(m.file)) || !eq(v.entry, "vbc_native_agent_v3") ||
            !values(m.fixed, v.configuration, v.configuration_count)) {
            return -1;
        }
        for (unsigned j = 0; j < i; ++j) {
            if (eq(m.id, modules[j].id) || eq(m.file, modules[j].file)) {
                return -1;
            }
        }
        auto entry = (VbcNativeAgentEntryV3)h->resolve(m.file, v.entry);
        m.agent    = entry ? entry() : nullptr;
        auto p     = m.agent;
        if (!p || p->abi != VBC_AGENT_ABI_V3 || p->size < sizeof(*p) || !eq(p->id, m.id) ||
            !eq(p->domain, "cluster") || !p->start || !p->engine_ready || !p->frame ||
            !p->gauge_data || !p->stop) {
            return -1;
        }
    }
    host    = h;
    closing = false;
    copy(generation, a->generation_id, sizeof(generation));
    count = a->module_count;
    __atomic_store_n(&initialized, true, __ATOMIC_RELEASE);
    return 0;
}
static int apply(const VbcRuntimeDesiredV2 *d) {
    if (!__atomic_load_n(&initialized, __ATOMIC_ACQUIRE) || !d || d->abi != VBC_RUNTIME_ABI_V2 ||
        d->size < sizeof(*d) || !eq(d->generation_id, generation) || !digest(d->desired_sha256) ||
        d->desired_revision > 9007199254740991ULL || (d->module_count && !d->modules)) {
        return -1;
    }
    acquire();
    if (!__atomic_load_n(&initialized, __ATOMIC_ACQUIRE) || closing || d->module_count != count) {
        unlock();
        return -1;
    }
    incoming      = {};
    Desired &next = incoming;
    next.revision = d->desired_revision;
    copy(next.sha, d->desired_sha256, sizeof(next.sha));
    bool seen[Max] = {};
    for (unsigned i = 0; i < count; ++i) {
        const auto &v = d->modules[i];
        unsigned    j = 0;
        for (; j < count && !eq(v.id, modules[j].id); ++j) {}
        if (v.size < sizeof(v) || j == count || seen[j] || v.enabled > 1 ||
            !values(next.options[j], v.options, v.option_count)) {
            unlock();
            return -1;
        }
        Values effective = {};
        if (!merge(effective, modules[j].fixed, next.options[j])) {
            unlock();
            return -1;
        }
        seen[j]         = true;
        next.enabled[j] = v.enabled != 0;
    }
    const Desired &prior = has_pending ? pending : current;
    if ((has_pending || has_desired) &&
        (next.revision < prior.revision ||
         (next.revision == prior.revision && !eq(next.sha, prior.sha)))) {
        unlock();
        return -1;
    }
    if ((has_pending || has_desired) && next.revision == prior.revision) {
        for (unsigned i = 0; i < count; ++i) {
            if (next.enabled[i] != prior.enabled[i] || !same(next.options[i], prior.options[i])) {
                unlock();
                return -1;
            }
        }
        unlock();
        return 0;
    }
    pending     = next;
    has_pending = true;
    unlock();
    return 0;
}
static void engine_init(void *original, void *info, void *cb, void *action, void *name) {
    ((void (*)(void *, void *, void *, void *))original)(info, cb, action, name);
}
static bool module_ready(const Module &m) {
    if (!eq(m.id, "i18n-ru")) {
        return host->ui_ready() != 0;
    }
    auto entry = reinterpret_cast<VbcLocaleObjectHostEntryV1>(
            host->resolve(nullptr, "vbc_locale_object_host_v1"));
    const auto *objects = entry ? entry() : nullptr;
    if (!objects || objects->abi != VBC_LOCALE_OBJECT_HOST_ABI_V1 ||
        objects->size < sizeof(*objects) || !objects->current_owner || !objects->ui_ready) {
        return false;
    }
    const auto owner = objects->current_owner();
    return owner >= 1 && owner <= 3 && objects->ui_ready() != 0;
}
static void frame(void *original) {
    ((void (*)(void))original)();
    if (!__atomic_load_n(&initialized, __ATOMIC_ACQUIRE)) {
        return;
    }
    reconcile();
    for (unsigned i = 0; i < count; ++i) {
        Module &m = modules[i];
        if (!__atomic_load_n(&m.active, __ATOMIC_ACQUIRE)) {
            continue;
        }
        const bool ready = module_ready(m);
        if (ready && !__atomic_load_n(&m.ready, __ATOMIC_ACQUIRE)) {
            __atomic_store_n(&m.ready, true, __ATOMIC_RELEASE);
            m.agent->engine_ready();
        }
        if (__atomic_load_n(&m.ready, __ATOMIC_ACQUIRE) && (!eq(m.id, "i18n-ru") || ready)) {
            m.agent->frame();
        }
    }
}
static void data(void *original, void *input, void *output, uint32_t size) {
    __atomic_add_fetch(&callbacks, 1, __ATOMIC_ACQ_REL);
    if (__atomic_load_n(&initialized, __ATOMIC_ACQUIRE)) {
        for (unsigned i = 0; i < count; ++i) {
            Module &m = modules[i];
            __atomic_add_fetch(&m.events, 1, __ATOMIC_ACQ_REL);
            if (__atomic_load_n(&m.active, __ATOMIC_ACQUIRE)) {
                m.agent->gauge_data(input, size);
            }
            __atomic_sub_fetch(&m.events, 1, __ATOMIC_RELEASE);
        }
    }
    __atomic_sub_fetch(&callbacks, 1, __ATOMIC_RELEASE);
    ((void (*)(void *, void *, uint32_t))original)(input, output, size);
}
static VbcStopOutcomeV2 stop(void) {
    if (__atomic_load_n(&initialized, __ATOMIC_ACQUIRE)) {
        for (unsigned i = 0; i < count; ++i) {
            if (__atomic_load_n(&modules[i].active, __ATOMIC_ACQUIRE) &&
                !module_ready(modules[i])) {
                return VBC_STOP_RELOAD_REQUIRED;
            }
        }
    }
    acquire();
    closing = true;
    unlock();
    VbcStopOutcomeV2 outcome = VBC_STOP_RESTORED;
    for (unsigned i = 0; i < count; ++i) {
        if (__atomic_load_n(&modules[i].active, __ATOMIC_ACQUIRE)) {
            auto r = halt(modules[i]);
            if (r != VBC_STOP_RESTORED) {
                outcome = r;
            }
        }
    }
    for (unsigned i = 0; i < count; ++i) {
        if (modules[i].blocked && outcome == VBC_STOP_RESTORED) {
            outcome = VBC_STOP_RELOAD_REQUIRED;
        }
    }
    if (outcome == VBC_STOP_RESTORED) {
        __atomic_store_n(&initialized, false, __ATOMIC_RELEASE);
        while (__atomic_load_n(&callbacks, __ATOMIC_ACQUIRE)) {}
        acquire();
        count = 0;
        unlock();
    }
    return outcome;
}
static const VbcRuntimeV2 runtime = {VBC_RUNTIME_ABI_V2, sizeof(runtime), initialize, apply,
                                     engine_init,        frame,           data,       stop};
} // namespace
extern "C" const VbcRuntimeV2 *vbc_runtime_v2(void) {
    return &runtime;
}
extern "C" __attribute__((visibility("hidden"))) void *memset(void *p, int value, size_t n) {
    volatile unsigned char *b = (volatile unsigned char *)p;
    for (size_t i = 0; i < n; ++i) {
        b[i] = (unsigned char)value;
    }
    return p;
}
extern "C" __attribute__((visibility("hidden"))) void *memcpy(void *p, const void *q, size_t n) {
    auto *a = (unsigned char *)p;
    auto *b = (const unsigned char *)q;
    for (size_t i = 0; i < n; ++i) {
        a[i] = b[i];
    }
    return p;
}
