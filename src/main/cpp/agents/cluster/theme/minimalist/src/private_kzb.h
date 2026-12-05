#ifndef VOBOOST_MINIMALIST_PRIVATE_KZB_H
#define VOBOOST_MINIMALIST_PRIVATE_KZB_H

#include <stddef.h>

namespace minimalist {

inline constexpr char stock_project[]   = "point_normal_drop";
inline constexpr char private_project[] = "voboost_min_point";
inline constexpr size_t maximum_kzb_bytes = size_t{16} * 1024 * 1024;

// The input must be an owned writable copy. A rejected input stays byte-identical.
// The caller retains the prepared bytes until Kanzi releases its mounted directory.
bool prepare_private_kzb(unsigned char *bytes, size_t size);

} // namespace minimalist

#endif
