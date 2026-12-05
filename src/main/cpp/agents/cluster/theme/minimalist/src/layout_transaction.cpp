#include "layout_transaction.h"

namespace minimalist {

Result LayoutTransaction::prepare(uint64_t scene_generation, const Edit *scene_edits,
                                  unsigned scene_length, void *scene_context) {
    if (active) {
        return Result::RestoreRequired;
    }
    restore();
    if (!scene_generation || !scene_edits || !scene_length || scene_length > capacity ||
        !scene_context) {
        return Result::Unavailable;
    }
    for (unsigned i = 0; i < scene_length; ++i) {
        if (!scene_edits[i].set) {
            return Result::Unavailable;
        }
    }
    for (unsigned i = 0; i < scene_length; ++i) {
        edits[i] = scene_edits[i];
    }
    generation = scene_generation;
    length     = scene_length;
    context    = scene_context;
    return Result::Prepared;
}

Result LayoutTransaction::apply(uint64_t approved_generation) {
    if (restoring) {
        return restore();
    }
    if (!generation) {
        return Result::Unavailable;
    }
    if (generation != approved_generation) {
        return active ? restore() : Result::Prepared;
    }
    while (active < length) {
        const auto edit = edits[active++];
        if (!edit.set(context, edit.id, true)) {
            return restore();
        }
    }
    return Result::Applied;
}

Result LayoutTransaction::restore() {
    restoring = true;
    while (active) {
        const auto edit = edits[active - 1];
        if (!edit.set(context, edit.id, false)) {
            return Result::RestoreRequired;
        }
        --active;
    }
    restoring = false;
    generation = 0;
    length     = 0;
    context    = nullptr;
    return Result::Unavailable;
}

} // namespace minimalist
