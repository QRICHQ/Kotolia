#pragma once
#include "core.hpp"

struct sqlite3;
namespace kt {
using Bindings = std::initializer_list<J>;
enum class VectorModule { Register, Unavailable };
class Database {
    sqlite3 *db = nullptr;
    bool vectorsAvailable = false;
    bool voiceStoreConfigured = false;
    string privateVoiceFile;
    void initVoiceStore();
public:
    Database(const Database &) = delete;
    Database &operator=(const Database &) = delete;
    explicit Database(const string &path, bool privateVoicesReady = false,
                      VectorModule vectors = VectorModule::Register);
    ~Database();
    void init();
    bool supportsVectors() const { return vectorsAvailable; }
    bool privateVoices() const { return !privateVoiceFile.empty(); }
    void exec(const char *sql);
    J query(const char *sql, Bindings params = {});
    string uuid();
    J timeline(const string &id, string run = "", string tr = "", const string &target = "zh-CN");
    void choose(const string &media, const string &run, const string &tr);
    int64_t append(const string &run, int seq, const J &row, const string &tr = "");
};
} // namespace kt
