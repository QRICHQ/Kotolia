#pragma once
#include "json.hpp"
#include <string>
#include <stdexcept>
#include <functional>
#include <atomic>
#include <memory>
#include <mutex>

namespace kt {
using J = nlohmann::json;
using std::string;
const J &prompts();
// The machine-readable code is independent of the user-facing English source string.
struct Failure : std::runtime_error {
    const char *code;
    // Optional public field names come only from a static allowlist, never payload values.
    const char *field;
    Failure(const char *code, const string &message, const char *field = nullptr)
        : std::runtime_error(message), code(code), field(field) {}
};
inline void require(bool valid, const string &message, const char *code = "core_failure") {
    if (!valid) throw Failure(code, message);
}
inline string str(const J &j, const char *key) {
    return j.contains(key) && j[key].is_string() ? j.at(key).get<string>() : "";
}
const J &catalog();
const J &model(const string &id);
const J &vad_model(const J &request);
J playlist(const string &body, bool online);
struct Job {
    std::atomic<bool> cancel{false};
    std::atomic<int> percent{0};
    // Phase identifiers are string literals with process lifetime.
    std::atomic<const char *> phase{""};
    std::atomic<int64_t> processedMs{0}, totalMs{0};
    std::atomic<int64_t> readyWindowEnd{0};
    std::atomic<int> translated{0}, required{0};
    std::atomic<bool> firstTranslation{false};
    std::atomic<int64_t> playhead{0};
    bool separationFailed = false;
    bool cpuFallback = false;
    // Last inference counters, used by the native benchmark. Never log prompt contents.
    size_t prefilled = 0, reused = 0, prefixBytes = 0;
    void check() { require(!cancel, "Canceled", "cancelled"); }

    void requestCancel() {
        std::lock_guard lock(interruptMutex);
        if (!cancel.exchange(true) && interrupt) interrupt();
    }

    // Registration and cancellation share a lock so a late cancel cannot
    // touch destroyed runtime objects or miss the start of a blocking call.
    class OnCancel {
        Job &job;
    public:
        OnCancel(Job &job, std::function<void()> callback) : job(job) {
            std::lock_guard lock(job.interruptMutex);
            job.check();
            job.interrupt = std::move(callback);
        }
        ~OnCancel() {
            std::lock_guard lock(job.interruptMutex);
            job.interrupt = {};
        }
        OnCancel(const OnCancel &) = delete;
        OnCancel &operator=(const OnCancel &) = delete;
    };
private:
    std::mutex interruptMutex;
    std::function<void()> interrupt;
};
J preview(const string &root, const J &q);
std::vector<uint8_t> hls_bytes(const string &file, const J &part, const string &cachedKey = "");
void merge_hls(const string &base, const J &plan, Job &job);
string hash_file(const string &path, Job &job);
string hash_text(const string &text);
string model_dir(const string &root, const J &m);
void install(const string &root, const J &m, Job &job);
bool ready(const string &root, const J &m);
using Publish = std::function<void(const J &)>;
struct MediaInput {
    int fd;
    int64_t offset, length;
    void read(void *data, int64_t position, size_t count) const;
    string fingerprint() const;
};
void translate(const string &root, const J &rows, const J &request, Job &job, Publish publish);
void set_translation_idle(int minutes);
void release_translation();
} // namespace kt

namespace kt {
struct InputStream {
    explicit InputStream(const string &session);
    ~InputStream();
    int read(uint8_t *out, size_t count, Job &job);
    int readAt(uint8_t *out, size_t count, Job &job, int64_t offset, int64_t length);
private:
    std::vector<uint8_t> range;
    int64_t rangeStart = -1;
};
string stream_name();
J stream_range(const string &session);
void interrupt_stream(const string &session, Job &job);
using Translator = std::function<string(const string &)>;
void with_translator(const string &, const J &, Job &, std::function<void(Translator)>);
} // namespace kt
