#include "kotolia_audio.h"

#include <algorithm>
#include <array>
#include <cerrno>
#include <cmath>
#include <memory>
#include <unistd.h>

int32_t kt_audio_waveform(int fd, int64_t offset, int64_t length, int32_t format,
                          float *peaks, int32_t bins, int (*canceled)(void *), void *context) {
    if (fd < 0 || offset < 0 || length <= 0 || offset > INT64_MAX - length ||
        !peaks || bins < 1 || bins > 65536) return KT_AUDIO_FAILED;
    kt_audio_options options{format, -1, 1, length};
    kt_audio *raw = nullptr;
    if (kt_audio_create(&options, &raw) != KT_AUDIO_OK) return KT_AUDIO_FAILED;
    std::unique_ptr<kt_audio, decltype(&kt_audio_destroy)> session(raw, kt_audio_destroy);
    std::fill_n(peaks, bins, 0.f);
    std::array<float, KT_AUDIO_MAX_PCM> pcm;
    std::array<uint8_t, KT_AUDIO_MAX_READ> bytes;
    int64_t origin = 0, duration = 0;
    bool sampled = false;
    for (;;) {
        if (canceled && canceled(context)) return KT_AUDIO_CANCELED;
        kt_audio_event event{};
        int result = kt_audio_next(raw, 100, &event, pcm.data(), pcm.size());
        if (result == KT_AUDIO_TIMEOUT) continue;
        if (result != KT_AUDIO_OK) return KT_AUDIO_FAILED;
        switch (event.kind) {
            case KT_AUDIO_READ: {
                ssize_t n;
                do {
                    n = pread(fd, bytes.data(), event.count, offset + event.byte_offset);
                } while (n < 0 && errno == EINTR);
                if (n <= 0 || kt_audio_supply(raw, event.generation, event.request,
                    KT_AUDIO_BYTES, bytes.data(), static_cast<int>(n)) != KT_AUDIO_OK)
                    return KT_AUDIO_FAILED;
                break;
            }
            case KT_AUDIO_OPENED:
                duration = event.duration_us;
                origin = event.pts_us;
                if (duration <= 0) return KT_AUDIO_FAILED;
                break;
            case KT_AUDIO_PCM: {
                const double start = double(event.pts_us) - double(origin);
                for (int i = 0; i < event.count; ++i) {
                    const double t = start + i * (1000000.0 / KT_AUDIO_RATE);
                    if (t < 0 || t >= duration) continue;
                    int bin = std::min(bins - 1, int(t * bins / duration));
                    peaks[bin] = std::max(peaks[bin], std::abs(pcm[i]));
                    sampled = true;
                }
                break;
            }
            case KT_AUDIO_EOF:
                return sampled ? KT_AUDIO_EOF : KT_AUDIO_FAILED;
            default:
                return KT_AUDIO_FAILED;
        }
    }
}
