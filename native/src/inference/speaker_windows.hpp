#pragma once

#include <cstdint>
#include <functional>
#include <vector>

namespace kt {

// PCM indices are local to the buffered samples. The surrounding context is
// available to diarization but only [begin, end) belongs to the transcript.
struct SpeechSlice {
    const std::vector<float> &pcm;
    int64_t baseMs;
    int begin, end;
    int64_t throughMs() const { return baseMs + end / 16; }
};

struct SpeechCuts {
    int64_t resumeMs = 0;
    int64_t trimFromMs = 0;
    int64_t trimToMs = 0;
    bool singleWindow = false;
};

class SpeechWindows {
public:
    static constexpr int widthMs = 30000;
    static constexpr int marginMs = 1600;
    static constexpr int maxFrames = 35000 * 16;

    using Consume = std::function<void(const SpeechSlice &)>;
    SpeechWindows(SpeechCuts cuts, Consume consume);
    void append(int64_t timeMs, const float *input, int count, bool discontinuity);
    void finish();

private:
    SpeechCuts cuts;
    Consume consume;
    std::vector<float> pcm;
    int64_t baseMs = 0, nextCutMs = 0;
    int boundary(int64_t timeMs) const;
    void emit(int end);
};
} // namespace kt
