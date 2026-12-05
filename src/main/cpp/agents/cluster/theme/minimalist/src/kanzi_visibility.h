#ifndef VOBOOST_MINIMALIST_KANZI_VISIBILITY_H
#define VOBOOST_MINIMALIST_KANZI_VISIBILITY_H
#include "visibility_source.h"
#include "voboost_cluster_v2.h"

namespace minimalist {
class KanziVisibility {
public:
    static bool open(const VbcHostV2 &host) noexcept;
    static bool set(VisibilitySource &source, void *node, bool hidden) noexcept;
    // Prove that a leased stock node is still hidden by our local write.
    static bool hidden(VisibilitySource &source, void *node) noexcept;
    // Describe the Node.Visible value-source stack of a stock node, top first.
    // Returns false and names the unreadable step when the stack is not proven.
    static bool describe(void *node, char *text, unsigned capacity) noexcept;
    static void close() noexcept;
    // Static reason for the most recent failed step; null after a successful step.
    static const char *failure() noexcept;
};
}
#endif
