#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace kotolia {

// Times already include the user's alignment edits, in milliseconds.
struct Cue {
    int64_t start_ms;
    int64_t end_ms;
    int64_t sequence;
    std::string original;
    std::string translation;
    std::string speaker_color = "#5E8BFF";

    bool active_at(int64_t position_ms) const {
        return start_ms <= position_ms && position_ms < end_ms;
    }
};

enum class Format { srt, ass };
enum class Track { bilingual, translation, original };

std::string export_subtitles(const std::vector<Cue> &cues, Format format,
                             Track track = Track::bilingual, bool fallback = true);
} // namespace kotolia
