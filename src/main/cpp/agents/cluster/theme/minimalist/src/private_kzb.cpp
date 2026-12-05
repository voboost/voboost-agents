#include "private_kzb.h"

#include <stdint.h>

namespace minimalist {
namespace {

constexpr size_t project_size = sizeof(stock_project) - 1;
static_assert(sizeof(stock_project) == sizeof(private_project));

constexpr char uri_scheme[] = "kzb://";
constexpr char point_source[] = "#point";
constexpr size_t scheme_size = sizeof(uri_scheme) - 1;

constexpr unsigned max_files = 512;
constexpr unsigned max_folders = 256;
constexpr unsigned max_depth = 24;
constexpr uint16_t no_folder = UINT16_MAX;

using Byte = unsigned char;

uint16_t be16(const Byte *p) {
    return static_cast<uint16_t>((p[0] << 8) | p[1]);
}

uint16_t le16(const Byte *p) {
    return static_cast<uint16_t>((p[1] << 8) | p[0]);
}

uint32_t le32(const Byte *p) {
    uint32_t result = 0;
    for (unsigned i = 4; i != 0; --i) {
        result = (result << 8) | p[i - 1];
    }
    return result;
}

uint32_t be32(const Byte *p) {
    uint32_t result = 0;
    for (unsigned i = 0; i < 4; ++i) {
        result = (result << 8) | p[i];
    }
    return result;
}

size_t aligned(size_t n) {
    return (n + 3) & ~size_t{3};
}

bool equal(const Byte *bytes, const char *text, size_t length) {
    for (size_t i = 0; i < length; ++i) {
        if (bytes[i] != static_cast<Byte>(text[i])) {
            return false;
        }
    }
    return true;
}

bool utf8(const Byte *text, size_t length) {
    for (size_t i = 0; i < length;) {
        unsigned lead = text[i++];
        if (lead < 0x20 || lead == 0x7f) {
            return false;
        }
        if (lead < 0x80) {
            continue;
        }

        unsigned trailing = 0;
        unsigned code = 0;
        unsigned minimum = 0;
        if (lead >= 0xc2 && lead <= 0xdf) {
            trailing = 1;
            code = lead & 0x1f;
            minimum = 0x80;
        } else if (lead >= 0xe0 && lead <= 0xef) {
            trailing = 2;
            code = lead & 0x0f;
            minimum = 0x800;
        } else if (lead >= 0xf0 && lead <= 0xf4) {
            trailing = 3;
            code = lead & 0x07;
            minimum = 0x10000;
        } else {
            return false;
        }
        if (trailing > length - i) {
            return false;
        }
        for (unsigned n = 0; n < trailing; ++n) {
            const unsigned next = text[i++];
            if ((next & 0xc0) != 0x80) {
                return false;
            }
            code = (code << 6) | (next & 0x3f);
        }
        if (code < minimum || code > 0x10ffff || (code >= 0xd800 && code <= 0xdfff)) {
            return false;
        }
    }
    return true;
}

bool zeroes(const Byte *bytes, size_t begin, size_t end) {
    for (size_t i = begin; i < end; ++i) {
        if (bytes[i]) {
            return false;
        }
    }
    return true;
}

struct Folder {
    uint32_t name;
    uint16_t parent;
};

struct File {
    uint32_t begin;
    uint32_t end;
    uint32_t type;
    uint32_t name;
    uint16_t parent;
};

struct Probe {
    const char *path;
    const char *node_type;
    const char *properties[4];
};

constexpr Probe probes[] = {
        {"/Prefabs/point/point/all/speed", "Kanzi.EmptyNode2D",
         {"meter.speed", "meter.speed_digit", nullptr, nullptr}},
        {"/Prefabs/point/point/all/speed/digit/speed_digit", "Kanzi.TextBlock2D", {}},
        {"/Prefabs/point/point/all/speed/schedule", "Kanzi.EmptyNode2D", {"meter.speed"}},
        {"/Prefabs/point/point/all/speed/speed_bg", "Kanzi.Image2D", {}},
        {"/Prefabs/point/point/all/power", "Kanzi.EmptyNode2D",
         {"meter.power", "meter.power_digit", "meter.power_max", "meter.charge_switch"}},
        {"/Prefabs/point/point/all/power/digit/power_digit", "Kanzi.TextBlock2D", {}},
        {"/Prefabs/point/point/all/power/EV_REV", "Kanzi.Image2D", {}},
        {"/Prefabs/point/point/all/power/mode/mode_text", "Kanzi.TextBlock2D", {}},
        {"/Prefabs/point/point/all/powerMode", "Kanzi.EmptyNode2D", {"point.driveMode"}},
        {"/Prefabs/point/point/all/powerMode/powerMode", "Kanzi.TextBlock2D",
         {"display.powerMode"}},
};

size_t length(const char *text) {
    size_t n = 0;
    while (text[n]) {
        ++n;
    }
    return n;
}

bool writable_uri_type(uint32_t type) {
    switch (type) {
        case 0xb4:  // Prefab template node
        case 0xc8:
        case 0x461:
        case 0x462:
        case 0x7d0: // Trailing project resource
        case 0x82a:
        case 0x834:
        case 0x852:
            return true;
        default:
            return false;
    }
}

class Package {
public:
    Package(Byte *bytes, size_t size) : bytes_(bytes), size_(size) {}

    bool prepare() {
        if (!directory() || !qualify_nodes() || !namespace_uses()) {
            return false;
        }
        // Every occurrence was classified while the original names were still present.
        for (size_t i = 0; i <= size_ - project_size; ++i) {
            if (equal(bytes_ + i, stock_project, project_size)) {
                for (size_t n = 0; n < project_size; ++n) {
                    bytes_[i + n] = static_cast<Byte>(private_project[n]);
                }
                i += project_size - 1;
            }
        }
        return true;
    }

private:
    bool read_name(size_t &at, size_t end, uint32_t &name) {
        if (at > end || end - at < 2) {
            return false;
        }
        const size_t n = be16(bytes_ + at);
        const size_t spelling = at + 2;
        if (!n || n > end - spelling || aligned(spelling + n) > end ||
            !utf8(bytes_ + spelling, n) ||
            (n == 1 && bytes_[spelling] == '.') ||
            (n == 2 && equal(bytes_ + spelling, "..", 2))) {
            return false;
        }
        for (size_t i = 0; i < n; ++i) {
            if (bytes_[spelling + i] == '/') {
                return false;
            }
        }
        name = static_cast<uint32_t>(at);
        at = aligned(spelling + n);
        return true;
    }

    bool read_folders(size_t &at, size_t end, uint16_t parent, unsigned depth, uint32_t count) {
        if (depth >= max_depth || count > max_folders - folder_count_) {
            return false;
        }
        for (uint32_t i = 0; i < count; ++i) {
            if (at > end || end - at < 4 || folder_count_ == max_folders) {
                return false;
            }
            const size_t size = be32(bytes_ + at);
            if (size < 16 || size > end - at) {
                return false;
            }
            const size_t folder_end = at + size;
            at += 4;
            const uint16_t id = static_cast<uint16_t>(folder_count_++);
            Folder &folder = folders_[id];
            folder.parent = parent;
            if (!read_name(at, folder_end, folder.name) || folder_end - at < 8) {
                return false;
            }
            const uint32_t children = be32(bytes_ + at);
            at += 4;
            if ((children && !read_folders(at, folder_end, id, depth + 1, children)) ||
                folder_end - at < 4) {
                return false;
            }
            const uint32_t files = be32(bytes_ + at);
            at += 4;
            if (!read_files(at, folder_end, id, files) || at != folder_end) {
                return false;
            }
        }
        return true;
    }

    bool add_file(uint32_t offset, uint32_t length, uint32_t type, uint32_t name, uint16_t parent) {
        if (file_count_ == max_files || offset > size_ || size_ - offset < 4 ||
            length > size_ - offset - 4) {
            return false;
        }
        files_[file_count_++] = {offset, offset + length + 4, type, name, parent};
        return true;
    }

    bool read_files(size_t &at, size_t end, uint16_t parent, uint32_t count) {
        if (count > max_files - file_count_) {
            return false;
        }
        for (uint32_t i = 0; i < count; ++i) {
            if (at > end || end - at < 18) {
                return false;
            }
            const uint32_t offset = be32(bytes_ + at);
            const uint32_t length = be32(bytes_ + at + 4);
            const uint32_t type = be32(bytes_ + at + 8);
            at += 16;
            uint32_t name = 0;
            if (!read_name(at, end, name) || !add_file(offset, length, type, name, parent)) {
                return false;
            }
        }
        return true;
    }

    bool project(size_t field, size_t end, size_t &name) {
        if (field > end || end - field < 2 + project_size ||
            be16(bytes_ + field) != project_size ||
            !equal(bytes_ + field + 2, stock_project, project_size)) {
            return false;
        }
        name = field + 2;
        return true;
    }

    bool file_spans(size_t first_allowed) {
        // The directory is sorted by resource names, so build a bounded offset order.
        for (unsigned i = 1; i < file_count_; ++i) {
            const File file = files_[i];
            unsigned j = i;
            while (j && files_[j - 1].begin > file.begin) {
                files_[j] = files_[j - 1];
                --j;
            }
            files_[j] = file;
        }
        size_t previous = first_allowed;
        for (unsigned i = 0; i < file_count_; ++i) {
            const auto &file = files_[i];
            if (file.begin < previous) {
                return false;
            }
            previous = file.end;
        }
        return files_[file_count_ - 1].end == size_ &&
               files_[file_count_ - 1].type == 0x7d0 &&
               zeroes(bytes_, first_allowed, files_[0].begin);
    }

    bool directory() {
        if (!bytes_ || size_ < 64 || size_ > maximum_kzb_bytes ||
            !equal(bytes_, ".KZB", 4) || be32(bytes_ + 4) != size_) {
            return false;
        }
        const size_t directory = be32(bytes_ + 8);
        const size_t guid_size = be32(bytes_ + 32);
        if (directory < 36 || directory > size_ || size_ - directory < 20 ||
            guid_size > directory - 36) {
            return false;
        }
        const size_t root_flag = 36 + guid_size;
        if (directory - root_flag < 4 || be32(bytes_ + root_flag) != 40 ||
            !project(root_flag + 4, directory, header_project_) ||
            aligned(header_project_ + project_size) != directory) {
            return false;
        }

        const uint32_t declared_end = be32(bytes_ + directory);
        const uint32_t declared_count = be32(bytes_ + directory + 4);
        const uint32_t declared_trailer = be32(bytes_ + directory + 8);
        const uint32_t top_count = be32(bytes_ + directory + 16);
        constexpr uint32_t trailer_record_size = 16;
        if (declared_end < declared_trailer ||
            declared_end - declared_trailer != trailer_record_size ||
            declared_count < 2 || declared_count > max_files || !top_count) {
            return false;
        }

        size_t trailer = directory + 20;
        if (!read_folders(trailer, size_, no_folder, 0, top_count) ||
            file_count_ + 1 != declared_count || size_ - trailer < trailer_record_size + 6 ||
            trailer < declared_trailer || trailer - declared_trailer > directory ||
            be32(bytes_ + trailer) != 1 || be32(bytes_ + trailer + 12) != 0x7d0 ||
            !add_file(be32(bytes_ + trailer + 4), be32(bytes_ + trailer + 8), 0x7d0, 0,
                      no_folder)) {
            return false;
        }
        const size_t metadata = trailer + trailer_record_size;
        return be32(bytes_ + metadata) == 0 &&
               project(metadata + 4, size_, metadata_project_) &&
               file_spans(metadata_project_ + project_size);
    }

    bool path_name(size_t offset, const char *path, size_t &end) const {
        const size_t n = be16(bytes_ + offset);
        if (end <= n || path[end - n - 1] != '/' ||
            !equal(bytes_ + offset + 2, path + end - n, n)) {
            return false;
        }
        end -= n + 1;
        return true;
    }

    bool path_equals(const File &file, const char *path, size_t end) const {
        if (!file.name || !path_name(file.name, path, end)) {
            return false;
        }
        for (uint16_t parent = file.parent; parent != no_folder;) {
            const auto &folder = folders_[parent];
            if (!path_name(folder.name, path, end)) {
                return false;
            }
            parent = folder.parent;
        }
        return end == 0;
    }

    bool binding(const File &file, const char *property) const {
        const size_t property_size = length(property);
        constexpr size_t source_size = sizeof(point_source) - 1;
        const size_t match_size = 2 + source_size + 2 + property_size;
        for (size_t i = file.begin; i + match_size <= file.end; ++i) {
            const auto *at = bytes_ + i;
            if (le16(at) == source_size && equal(at + 2, point_source, source_size) &&
                le16(at + 2 + source_size) == property_size &&
                equal(at + 2 + source_size + 2, property, property_size)) {
                return true;
            }
        }
        return false;
    }

    bool qualify_nodes() const {
        for (const auto &probe : probes) {
            const auto end = length(probe.path);
            const File *found = nullptr;
            for (unsigned i = 0; i < file_count_; ++i) {
                if (!path_equals(files_[i], probe.path, end)) {
                    continue;
                }
                if (found) {
                    return false;
                }
                found = &files_[i];
            }

            const size_t type_size = length(probe.node_type);
            if (!found || found->type != 0xb4 || found->end - found->begin < 4) {
                return false;
            }
            const auto *node = bytes_ + found->begin;
            const size_t node_size = found->end - found->begin;
            // The UTF-8 metaclass follows a variable header declared by the LE32
            // payload prefix. The string itself is prefixed with its LE16 length.
            const size_t header_size = le32(node);
            if (header_size < 2 || node_size < 6 + type_size ||
                header_size > node_size - 6 - type_size ||
                le16(node + 4 + header_size) != type_size ||
                !equal(node + 6 + header_size, probe.node_type, type_size)) {
                return false;
            }
            for (const char *property : probe.properties) {
                if (property && !binding(*found, property)) {
                    return false;
                }
            }
        }
        return true;
    }

    bool package_uri(const File &file, size_t name) const {
        if (!writable_uri_type(file.type) || name - file.begin < scheme_size + 2) {
            return false;
        }
        const size_t start = name - scheme_size;
        const size_t n = le16(bytes_ + start - 2);
        if (n <= scheme_size + project_size + 1 || n > file.end - start ||
            !equal(bytes_ + start, uri_scheme, scheme_size) ||
            bytes_[name + project_size] != '/' ||
            !utf8(bytes_ + start, n)) {
            return false;
        }
        const auto *path = reinterpret_cast<const char *>(bytes_ + name + project_size);
        const size_t path_size = n - scheme_size - project_size;
        bool matched = false;
        for (unsigned i = 0; i < file_count_; ++i) {
            if (path_equals(files_[i], path, path_size)) {
                if (matched) {
                    return false;
                }
                matched = true;
            }
        }
        return matched;
    }

    bool namespace_uses() const {
        unsigned file = 0;
        size_t links = 0;
        for (size_t i = 0; i <= size_ - project_size; ++i) {
            if (equal(bytes_ + i, private_project, project_size)) {
                return false;
            }
            if (!equal(bytes_ + i, stock_project, project_size) ||
                i == header_project_ || i == metadata_project_) {
                continue;
            }
            while (file < file_count_ && i >= files_[file].end) {
                ++file;
            }
            if (file == file_count_ || i < files_[file].begin || !package_uri(files_[file], i)) {
                return false;
            }
            ++links;
            i += project_size - 1;
        }
        return links != 0;
    }

    Byte *bytes_;
    size_t size_;
    size_t header_project_ = 0;
    size_t metadata_project_ = 0;
    unsigned file_count_ = 0;
    unsigned folder_count_ = 0;
    File files_[max_files];
    Folder folders_[max_folders];
};

} // namespace

bool prepare_private_kzb(unsigned char *bytes, size_t size) {
    return Package(bytes, size).prepare();
}

} // namespace minimalist
