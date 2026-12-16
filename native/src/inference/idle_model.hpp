#pragma once

#include <chrono>
#include <condition_variable>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

namespace kt {
// A single idle slot. The caller owns the model exclusively during inference.
// No job or request callback is retained.
template<class Model>
class IdleModel {
    using Clock = std::chrono::steady_clock;
    std::mutex mutex;
    std::condition_variable changed;
    std::unique_ptr<Model> idle;
    std::string key;
    Clock::time_point lastUse{};
    Clock::duration timeout = std::chrono::minutes(10);
    bool stopping = false;
    std::thread worker;

    void expire() {
        std::unique_lock lock(mutex);
        while (!stopping) {
            if (!idle) {
                changed.wait(lock);
            } else if (Clock::now() >= lastUse + timeout) {
                idle.reset();
            } else {
                changed.wait_until(lock, lastUse + timeout);
            }
        }
    }

public:
    ~IdleModel() {
        {
            std::lock_guard lock(mutex);
            stopping = true;
        }
        changed.notify_one();
        if (worker.joinable()) worker.join();
    }

    void configure(Clock::duration duration) {
        std::lock_guard lock(mutex);
        timeout = duration;
        if (Clock::now() >= lastUse + timeout) idle.reset();
        changed.notify_one();
    }

    void release() {
        std::lock_guard lock(mutex);
        idle.reset();
        changed.notify_one();
    }

    template<class Fn> void finishTask(Fn trim) {
        std::lock_guard lock(mutex);
        if (idle) trim(*idle);
    }

    std::unique_ptr<Model> take(const std::string &requested) {
        std::lock_guard lock(mutex);
        if (key != requested || Clock::now() >= lastUse + timeout) idle.reset();
        changed.notify_one();
        return std::move(idle);
    }

    // With retention disabled, the caller keeps ownership until its task ends.
    void put(const std::string &identity, std::unique_ptr<Model> &model) {
        std::lock_guard lock(mutex);
        if (!model || timeout <= Clock::duration::zero()) return;
        if (!worker.joinable()) worker = std::thread([this] { expire(); });
        key = identity;
        lastUse = Clock::now();
        idle = std::move(model);
        changed.notify_one();
    }
};
} // namespace kt
