#pragma once

#include "kotolia_audio.h"

#include <array>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <thread>

struct kt_audio {
    using Clock = std::chrono::steady_clock;

    explicit kt_audio(kt_audio_options config) : options(config) {}

    void run();
    bool obsolete(uint64_t id) const;
    bool publish(uint64_t id, kt_audio_event event, const float *samples = nullptr);
    int read(uint64_t id, int64_t offset, uint8_t *output, int limit,
             Clock::time_point deadline, int &input_status);

    const kt_audio_options options;
    std::thread worker;
    std::mutex mutex;
    std::condition_variable changed;
    std::atomic<bool> canceled{false};
    std::atomic<uint64_t> generation{1};
    int64_t position_us = 0;
    uint64_t next_request = 0;

    kt_audio_event pending{};
    bool terminal_delivered = false;
    bool read_delivered = false;
    bool read_replied = false;
    int reply_status = 0;
    int reply_count = 0;
    std::array<uint8_t, KT_AUDIO_MAX_READ> reply_bytes{};
    std::array<float, KT_AUDIO_MAX_PCM> pcm{};
};

int decode_audio(kt_audio &session, uint64_t generation, int64_t position_us,
                 int &input_status);
