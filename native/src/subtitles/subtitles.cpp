#include "kotolia/subtitles.hpp"

#include <algorithm>
#include <array>
#include <sstream>
#include <string_view>
#include <tuple>

namespace kotolia {
namespace {
constexpr std::array<std::string_view, 6> palette{
    "#5E8BFF", "#F0B44A", "#39C59E", "#E85D75", "#9E7BFF", "#4CC9F0"
};

// Preserve UTF-8 bytes while handling the same whitespace as Dart String.trim.
size_t whitespace(std::string_view s) {
    if (s.empty()) return 0;
    if (s[0] == ' ' || (s[0] >= '\t' && s[0] <= '\r')) return 1;
    if (s.substr(0, 2) == "\xc2\x85" || s.substr(0, 2) == "\xc2\xa0") return 2;
    if (s.substr(0, 2) == "\xe2\x80" && s.size() >= 3) {
        const auto third = static_cast<unsigned char>(s[2]);
        if ((third >= 0x80 && third <= 0x8a) || third == 0xa8 ||
            third == 0xa9 || third == 0xaf) return 3;
    }
    for (auto mark : {"\xe1\x9a\x80", "\xe2\x81\x9f", "\xe3\x80\x80", "\xef\xbb\xbf"})
        if (s.substr(0, 3) == mark) return 3;
    return 0;
}

std::string trim(std::string_view text) {
    size_t begin = text.size(), end = 0;
    for (size_t i = 0; i < text.size();) {
        if (const auto n = whitespace(text.substr(i))) i += n;
        else {
            begin = std::min(begin, i);
            end = ++i;
        }
    }
    return end ? std::string(text.substr(begin, end - begin)) : "";
}

std::string escaped(std::string_view text, bool ass) {
    std::string result;
    for (size_t i = 0; i < text.size(); ++i) {
        const char c = text[i];
        if (c == '\r' || c == '\n') {
            if (c == '\r' && i + 1 < text.size() && text[i + 1] == '\n') ++i;
            if (ass) result += "\\N";
            else {
                // Blank lines would prematurely terminate an SRT cue.
                size_t next = i + 1;
                while (auto n = whitespace(text.substr(next))) {
                    if (text[next] == '\r' || text[next] == '\n') i = next;
                    next += n;
                }
                result += '\n';
            }
        } else {
            if (ass && (c == '\\' || c == '{' || c == '}')) result += '\\';
            result += c;
        }
    }
    return result;
}

int64_t centiseconds(int64_t ms) { return ms / 10 + (ms % 10 >= 5); }

std::string padded(int64_t value, size_t width) {
    std::string s = std::to_string(value);
    return std::string(width > s.size() ? width - s.size() : 0, '0') + s;
}

std::string timestamp(int64_t ms, bool ass) {
    const auto units = ass ? centiseconds(ms) : ms;
    const int rate = ass ? 100 : 1000;
    const auto seconds = units / rate;
    return padded(seconds / 3600, ass ? 1 : 2) + ":" + padded(seconds / 60 % 60, 2)
        + ":" + padded(seconds % 60, 2) + (ass ? "." : ",")
        + padded(units % rate, ass ? 2 : 3);
}

void write_header(std::ostream &out) {
    out << "[Script Info]\nScriptType: v4.00+\nPlayResX: 1280\nPlayResY: 720\nWrapStyle: 0\n\n[V4+ Styles]\n"
        << "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, "
           "Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, "
           "Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n";
    int index = 0;
    for (const auto color : palette) {
        out << "Style: S" << ++index << ",Arial,32,&H00" << color.substr(5, 2)
            << color.substr(3, 2) << color.substr(1, 2)
            << ",&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1\n";
    }
    out << "\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n";
}

int style(std::string color) {
    for (auto &c : color)
        if (c >= 'a' && c <= 'f') c -= 'a' - 'A';
    const auto found = std::find(palette.begin(), palette.end(), color);
    return found == palette.end() ? 1 : int(found - palette.begin()) + 1;
}
} // namespace

std::string export_subtitles(const std::vector<Cue> &cues, Format format, Track track, bool fallback) {
    std::vector<const Cue *> ordered;
    for (const auto &cue : cues) ordered.push_back(&cue);
    std::stable_sort(ordered.begin(), ordered.end(), [](const Cue *a, const Cue *b) {
        return std::tie(a->start_ms, a->end_ms, a->sequence) <
               std::tie(b->start_ms, b->end_ms, b->sequence);
    });
    std::ostringstream out;
    out.imbue(std::locale::classic());
    const bool ass = format == Format::ass;
    if (ass) write_header(out);
    std::vector<int64_t> lane_ends;
    size_t counter = 0;
    for (const auto *cue : ordered) {
        const auto start = std::max<int64_t>(0, cue->start_ms);
        const auto end = std::max(start, cue->end_ms);
        std::string text = track == Track::original ? "" : trim(cue->translation);
        if (track == Track::bilingual && text == trim(cue->original)) text.clear();
        if (track == Track::translation && text.empty() && !fallback) continue;
        if (track != Track::translation || text.empty()) {
            if (!text.empty()) text += '\n';
            text += cue->original;
        }
        if (!ass) {
            out << ++counter << '\n' << timestamp(start, false) << " --> " << timestamp(end, false)
                << '\n' << escaped(trim(text), false) << "\n\n";
        } else {
            const auto cs = centiseconds(start);
            size_t lane = 0;
            while (lane < lane_ends.size() && lane_ends[lane] > cs) ++lane;
            if (lane == lane_ends.size()) lane_ends.push_back(0);
            lane_ends[lane] = centiseconds(end);
            out << "Dialogue: " << lane << ',' << timestamp(start, true) << ',' << timestamp(end, true)
                << ",S" << style(cue->speaker_color) << ",,0,0," << (32 + lane * 110)
                << ",," << escaped(text, true) << '\n';
        }
    }
    return out.str();
}
} // namespace kotolia
