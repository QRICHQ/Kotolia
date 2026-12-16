#pragma once
#include "core.hpp"
#include <chrono>
#include <string_view>

namespace kt::diagnostics {
J handle(const string &cache, const J &request);
void cpu_fallback() noexcept;
void separation_failed() noexcept;

class Trace {
    using Clock = std::chrono::steady_clock;
    Clock::time_point start = Clock::now();
    string operation;
    unsigned long long number = 0;
    bool quiet = false;
public:
    void begin(const J &request) noexcept;
    void finish(const J &result) const noexcept;
    void fail(const char *code) const noexcept;
};
} // namespace kt::diagnostics
