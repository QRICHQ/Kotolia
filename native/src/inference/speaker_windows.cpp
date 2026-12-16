#include "speaker_windows.hpp"
#include "playback_translation.hpp"

namespace kt {
SpeechWindows::SpeechWindows(SpeechCuts cuts, Consume consume)
    : cuts(cuts), consume(std::move(consume)) {
    pcm.reserve(maxFrames);
}

int SpeechWindows::boundary(int64_t ms) const {
    // A track can start late or jump over a cut. Do not search for a pause
    // inside unrelated PCM when the requested boundary falls outside it.
    const auto relative = ms - baseMs;
    if (relative <= -marginMs) return 0;
    if (relative >= int64_t(pcm.size()) / 16 + marginMs) return int(pcm.size());
    return quiet_boundary(pcm, int(relative) * 16);
}

void SpeechWindows::emit(int end) {
    int first = cuts.trimFromMs ? boundary(cuts.trimFromMs) : 0;
    if (cuts.resumeMs > baseMs) {
        const auto skip = std::min<int64_t>(cuts.resumeMs - baseMs, maxFrames / 16);
        first = std::max(first, int(skip) * 16);
    }
    if (end > first) consume({pcm, baseMs, first, end});
}

void SpeechWindows::append(int64_t timeMs, const float *input, int count, bool discontinuity) {
    if (discontinuity) finish();
    if (pcm.empty()) {
        baseMs = timeMs;
        // Rounding the committed cut up by the search margin skips that
        // boundary when a resumed run had found a pause before the grid line.
        const auto start = std::max(baseMs, cuts.resumeMs + marginMs);
        nextCutMs = (start / widthMs + 1) * widthMs;
    }
    while (count > 0) {
        const auto limit = cuts.singleWindow ? maxFrames : (nextCutMs + marginMs - baseMs) * 16;
        require(limit > int64_t(pcm.size()) && limit <= maxFrames, "Invalid video timestamps");
        const int take = std::min(count, int(limit) - int(pcm.size()));
        pcm.insert(pcm.end(), input, input + take);
        input += take;
        count -= take;
        if (!cuts.singleWindow && int(pcm.size()) == limit) {
            const int end = boundary(nextCutMs);
            emit(end);
            cuts.resumeMs = baseMs + end / 16;
            const auto retainFrom = std::max(baseMs, nextCutMs - marginMs);
            pcm.erase(pcm.begin(), pcm.begin() + (retainFrom - baseMs) * 16);
            baseMs = retainFrom;
            nextCutMs += widthMs;
        }
    }
}

void SpeechWindows::finish() {
    if (pcm.empty()) return;
    emit(cuts.trimToMs ? boundary(cuts.trimToMs) : int(pcm.size()));
    pcm.clear();
}
} // namespace kt
