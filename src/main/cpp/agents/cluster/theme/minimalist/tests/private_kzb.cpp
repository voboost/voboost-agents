#include <algorithm>
#include <cassert>
#include <cstdint>
#include <iostream>
#include <iterator>
#include <string>
#include <vector>

#include "../src/private_kzb.h"

namespace {
using Bytes = std::vector<unsigned char>;
const std::string stock = "point_normal_drop";
const std::string replacement = "voboost_min_point";

void text(Bytes &bytes, const std::string &value) {
    bytes.insert(bytes.end(), value.begin(), value.end());
}

void be16(Bytes &bytes, unsigned value) {
    bytes.push_back(value >> 8);
    bytes.push_back(value);
}

void put32(Bytes &bytes, size_t position, unsigned value) {
    for (unsigned shift : {24u, 16u, 8u, 0u}) {
        bytes[position++] = value >> shift;
    }
}

void be32(Bytes &bytes, unsigned value) {
    bytes.resize(bytes.size() + 4);
    put32(bytes, bytes.size() - 4, value);
}

void le16_text(Bytes &bytes, const std::string &value) {
    bytes.push_back(value.size());
    bytes.push_back(value.size() >> 8);
    text(bytes, value);
}

void align(Bytes &bytes) {
    while (bytes.size() % 4) bytes.push_back(0);
}

size_t folder(Bytes &bytes, const std::string &name, unsigned children) {
    size_t start = bytes.size();
    be32(bytes, 0);
    be16(bytes, name.size());
    text(bytes, name);
    align(bytes);
    be32(bytes, children);
    return start;
}

void finish(Bytes &bytes, size_t start) {
    put32(bytes, start, bytes.size() - start);
}

struct Record {
    size_t offset;
    Bytes data;
};

void leaf(Bytes &table, std::vector<Record> &records, const std::string &name,
          const std::string &class_name, const std::vector<std::string> &properties,
          bool with_uri = false) {
    Bytes data(6, 0);
    data[0] = 2;
    le16_text(data, class_name);
    data.push_back(0);
    for (const std::string &property : properties) {
        le16_text(data, "#point");
        le16_text(data, property);
        data.push_back(0);
    }
    if (with_uri) {
        le16_text(data, "kzb://" + stock + "/Textures/Gauge");
    }

    records.push_back({table.size(), data});
    be32(table, 0);
    be32(table, data.size() - 4);
    be32(table, 0xb4);
    be32(table, 0);
    be16(table, name.size());
    text(table, name);
    align(table);
}

Bytes fixture(bool duplicate = false, bool has_power_binding = true,
              bool has_power_mode = true) {
    Bytes bytes{'.', 'K', 'Z', 'B'};
    bytes.resize(36);
    be32(bytes, 40);
    be16(bytes, stock.size());
    text(bytes, stock);
    align(bytes);
    const size_t directory = bytes.size();
    put32(bytes, 8, directory);
    bytes.resize(bytes.size() + 16);
    be32(bytes, 3);

    std::vector<Record> records;
    const auto prefabs = folder(bytes, "Prefabs", 1);
    const auto prefab = folder(bytes, "point", 1);
    const auto root = folder(bytes, "point", 1);
    const auto all = folder(bytes, "all", 3);
    const auto speed = folder(bytes, "speed", 1);
    const auto speed_digit = folder(bytes, "digit", 0);
    be32(bytes, 1);
    leaf(bytes, records, "speed_digit", "Kanzi.TextBlock2D", {});
    finish(bytes, speed_digit);
    be32(bytes, 2);
    leaf(bytes, records, "schedule", "Kanzi.EmptyNode2D", {"meter.speed"});
    leaf(bytes, records, "speed_bg", "Kanzi.Image2D", {}, true);
    finish(bytes, speed);
    const auto power = folder(bytes, "power", 2);
    const auto power_digit = folder(bytes, "digit", 0);
    be32(bytes, 1);
    leaf(bytes, records, "power_digit", "Kanzi.TextBlock2D", {});
    finish(bytes, power_digit);
    const auto mode = folder(bytes, "mode", 0);
    be32(bytes, 1);
    leaf(bytes, records, "mode_text", "Kanzi.TextBlock2D", {});
    finish(bytes, mode);
    be32(bytes, 1);
    leaf(bytes, records, "EV_REV", "Kanzi.Image2D", {});
    finish(bytes, power);
    const auto power_mode = folder(bytes, "powerMode", 0);
    be32(bytes, 1);
    leaf(bytes, records, "powerMode", "Kanzi.TextBlock2D", {"display.powerMode"});
    finish(bytes, power_mode);
    be32(bytes, duplicate ? 4 : 3);
    leaf(bytes, records, "speed", "Kanzi.EmptyNode2D", {"meter.speed", "meter.speed_digit"});
    leaf(bytes, records, "power", "Kanzi.EmptyNode2D",
         {"meter.power_digit", "meter.power_max",
          has_power_binding ? "meter.power" : "meter.unknown",
          "meter.charge_switch"});
    leaf(bytes, records, "powerMode", "Kanzi.EmptyNode2D",
         {has_power_mode ? "point.driveMode" : "point.unknown"});
    if (duplicate) leaf(bytes, records, "speed", "Kanzi.EmptyNode2D",
                        {"meter.speed", "meter.speed_digit"});
    finish(bytes, all);
    be32(bytes, 0);
    finish(bytes, root);
    be32(bytes, 0);
    finish(bytes, prefab);
    be32(bytes, 0);
    finish(bytes, prefabs);
    const auto textures = folder(bytes, "Textures", 0);
    be32(bytes, 1);
    leaf(bytes, records, "Gauge", "Kanzi.Image2D", {});
    finish(bytes, textures);
    const auto screens = folder(bytes, "Screens", 0);
    be32(bytes, 1);
    leaf(bytes, records, "Screen", "Kanzi.EmptyNode2D", {});
    finish(bytes, screens);

    const auto trailer = bytes.size();
    put32(bytes, directory + 8, trailer);
    put32(bytes, directory + 4, records.size() + 1);
    Bytes screen(8, 0);
    le16_text(screen, "kzb://" + stock + "/Screens/Screen");
    be32(screen, 0);
    be32(bytes, 1);
    be32(bytes, 0);
    be32(bytes, screen.size() - 4);
    be32(bytes, 0x7d0);
    put32(bytes, directory, bytes.size());
    be32(bytes, 0);
    be16(bytes, stock.size());
    text(bytes, stock);
    be32(bytes, 0);
    for (const Record &record : records) {
        put32(bytes, record.offset, bytes.size());
        bytes.insert(bytes.end(), record.data.begin(), record.data.end());
    }
    put32(bytes, trailer + 4, bytes.size());
    bytes.insert(bytes.end(), screen.begin(), screen.end());
    put32(bytes, 4, bytes.size());
    return bytes;
}

bool prepare(Bytes &bytes) {
    return minimalist::prepare_private_kzb(bytes.data(), bytes.size());
}

Bytes::iterator find(Bytes &bytes, const std::string &needle) {
    return std::search(bytes.begin(), bytes.end(), needle.begin(), needle.end());
}

size_t count(const Bytes &bytes, const std::string &needle) {
    size_t matches = 0;
    for (auto at = bytes.begin(); at != bytes.end();) {
        at = std::search(at, bytes.end(), needle.begin(), needle.end());
        if (at != bytes.end()) {
            ++matches;
            at += needle.size();
        }
    }
    return matches;
}

void unchanged_failure(Bytes bytes) {
    const Bytes original = bytes;
    assert(!prepare(bytes));
    assert(bytes == original);
}

void checks(Bytes bytes, size_t refs) {
    assert(count(bytes, stock) == refs);
    const Bytes original = bytes;
    if (!prepare(bytes)) {
        std::cerr << "compatible compact package was rejected\n";
        std::abort();
    }
    assert(count(bytes, stock) == 0);
    assert(count(bytes, replacement) == refs);
    assert(bytes.size() == original.size());
    for (auto at = bytes.begin(); at != bytes.end();) {
        at = std::search(at, bytes.end(), replacement.begin(), replacement.end());
        if (at != bytes.end()) {
            at = std::copy(stock.begin(), stock.end(), at);
        }
    }
    assert(bytes == original);
}
} // namespace

int main(int argc, char **) {
    checks(fixture(), 4);
    unchanged_failure(fixture(true));
    unchanged_failure(fixture(false, false));
    unchanged_failure(fixture(false, true, false));
    auto bad = fixture();
    bad.pop_back();
    unchanged_failure(bad);
    bad = fixture();
    const std::string uri = "kzb://" + stock + "/Textures/Gauge";
    auto resource = find(bad, uri);
    assert(resource != bad.end());
    resource[-2] = 0xff;
    unchanged_failure(bad);
    bad = fixture();
    resource = find(bad, uri);
    assert(resource != bad.end());
    resource[uri.size() - 1] = 'z';
    unchanged_failure(bad);
    bad = fixture();
    auto binding = find(bad, "#point");
    assert(binding != bad.end());
    std::copy(stock.begin(), stock.end(), binding);
    unchanged_failure(bad);
    bad = fixture();
    put32(bad, 8, 12);
    unchanged_failure(bad);
    auto original = fixture();
    for (size_t i = 0; i < original.size(); ++i) {
        auto mutated = original;
        mutated[i] ^= 0x80;
        auto prior = mutated;
        if (!prepare(mutated)) {
            assert(mutated == prior);
        }
    }
    if (argc > 1) {
        Bytes retained(std::istreambuf_iterator<char>(std::cin), {});
        checks(retained, 125);
    }
    std::cout << "Minimalist private KZB checks passed\n";
}
