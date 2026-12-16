#pragma once
#include "database.hpp"
#include <vector>

namespace kt {
struct Voiceprint {
    int speaker = -1;
    std::vector<float> mean;
    int64_t weight = 0;
    int samples = 0;
    int64_t start = 0, end = 0;
};

// The enclosing window transaction also owns speaker labels and resume markers.
std::vector<Voiceprint> load_voiceprints(Database &db, const string &run);
void store_voiceprint(Database &db, const string &run, const Voiceprint &voice);
void clear_voiceprints(Database &db);
J voiceprint_usage(Database &db);
} // namespace kt
