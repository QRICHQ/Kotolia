#include "kotolia/subtitles.hpp"
#include "subtitle_golden.hpp"
#include <cstdio>
#include <cstdlib>

using namespace kotolia;

void check_subtitles() {
    const std::vector<Cue> cues = {
        {215, 1415, 0, "{two}\\n\nline", "", "#F0B44A"},
        {-5, 1015, 0, "one", "一"},
        {1415, 3600000, 1, " A\r\n \nB\rC", "　测试  ", "#invalid"},
        {1415, 3600000, 0, "同時🎼", "\u00a0", "#39c59e"},
        {3599995, 3602999, 0, "finish", "完了", "#4CC9F0"}
    };
    if (cues[0].active_at(214) || !cues[0].active_at(215) || !cues[1].active_at(215) ||
        cues[0].active_at(1415) || !cues[2].active_at(1415)) std::abort();

    for (bool fallback : {false, true}) {
        for (Format format : {Format::ass, Format::srt}) {
            const bool ass = format == Format::ass;
            auto check = [&](Track track, const char *expected) {
                const auto actual = export_subtitles(cues, format, track, fallback);
                if (actual != expected) {
                    std::fprintf(stderr, "Mismatch for %d/%d/%d\n%s\n", int(format),
                                 int(track), fallback, actual.c_str());
                    std::abort();
                }
            };
            check(Track::bilingual, ass ? golden::ass_bilingual_false : golden::srt_bilingual_false);
            check(Track::original, ass ? golden::ass_originalOnly_false : golden::srt_originalOnly_false);
            check(Track::translation, ass ?
                (fallback ? golden::ass_translatedOnly_true : golden::ass_translatedOnly_false) :
                (fallback ? golden::srt_translatedOnly_true : golden::srt_translatedOnly_false));
        }
    }
    std::puts("Subtitle intervals and 12 export comparisons passed");
}
