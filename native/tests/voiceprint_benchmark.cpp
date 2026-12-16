// Opt-in host benchmark. This executable never opens an existing library.
#include "database/voiceprints.hpp"
#include "inference/separation.hpp"
#include <algorithm>
#include <charconv>
#include <chrono>
#include <cmath>
#include <filesystem>
#include <iostream>
#include <random>

namespace {
using namespace kt;
namespace fs = std::filesystem;
using Clock = std::chrono::steady_clock;
using Vector = std::vector<float>;

struct TemporaryLibrary {
    const fs::path directory = fs::temp_directory_path() / ("kotolia-voices-" + Database(":memory:").uuid());
    TemporaryLibrary() {
        require(fs::create_directory(directory), "Cannot create isolated library");
    }
    ~TemporaryLibrary() {
        std::error_code ec;
        fs::remove_all(directory, ec);
    }
};

double elapsed_ms(Clock::time_point start) {
    return std::chrono::duration<double, std::milli>(Clock::now() - start).count();
}

Vector sample(std::mt19937 &rng) {
    Vector vector(192);
    double power = 0;
    for (auto &v : vector) {
        v = float(double(rng()) / rng.max() * 2 - 1);
        power += v * v;
    }
    for (auto &v : vector) v /= std::sqrt(power);
    return vector;
}

J blob(const Vector &vector) {
    auto data = reinterpret_cast<const uint8_t *>(vector.data());
    return J::binary(std::vector<uint8_t>(data, data + vector.size() * sizeof(float)));
}

void seed(Database &db, const string &run, int count) {
    db.exec("BEGIN IMMEDIATE");
    db.query("INSERT INTO media_assets(id,title,local_path,source_type) VALUES(?,'Test','file','imported')", {run});
    db.query("INSERT INTO transcription_runs(id,media_id,asr_model_id,status) VALUES(?,?,'test','done')", {run, run});
    for (int i = 0; i < count; ++i) {
        // The profiles represent a library of identities, never simultaneous speech.
        const int64_t start = int64_t(i) * 3000;
        db.append(run, i, {{"text", "Test"}, {"speaker", "Speaker " + std::to_string(i + 1)},
                           {"start", start}, {"end", start + 2000}});
    }
    db.exec("COMMIT");
}

J latency(std::vector<double> times) {
    std::sort(times.begin(), times.end());
    auto us = [&](double p) {
        return std::round(times[size_t(std::ceil(times.size() * p)) - 1] * 1e4) / 10;
    };
    return {{"p50_us", us(.50)}, {"p95_us", us(.95)}};
}

void compare(Database &db, const std::vector<Voiceprint> &voices, int queries, J &result) {
    // This fresh database has exactly one compatible space and one run.
    // Never issue an unrestricted MATCH query against a real user library.
    const auto records = db.query("SELECT id,ordinal FROM native_voiceprints ORDER BY ordinal");
    require(voices.size() == records.size(), "Unexpected profile count");
    std::vector<double> ram, sql;
    std::mt19937 rng(20261215);
    for (int i = -5; i < queries; ++i) {
        const size_t target = rng() % voices.size();
        auto probe = sample(rng);
        for (size_t d = 0; d < probe.size(); ++d)
            probe[d] = voices[target].mean[d] + .2f * probe[d];
        auto start = Clock::now();
        int best = -1;
        double high = -2, second = -2;
        for (const auto &voice : voices) {
            double score = cosine(probe, voice.mean);
            if (score > high) {
                second = high;
                high = score;
                best = voice.speaker;
            } else second = std::max(second, score);
        }
        double scan = elapsed_ms(start);
        start = Clock::now();
        auto nearest = db.query("SELECT rowid FROM native_speaker_vec_1 WHERE embedding MATCH ? "
                                "AND k=2 ORDER BY distance", {blob(probe)});
        double search = elapsed_ms(start);
        require(high - second > .08 && best == int(target) && nearest.size() == 2 &&
                nearest[0].at("rowid") == records[target].at("id") && records[target].at("ordinal") == best,
                "Mismatched nearest candidate");
        if (i >= 0) {
            ram.push_back(scan);
            sql.push_back(search);
        }
    }
    result["memory"] = latency(std::move(ram));
    result["vec0"] = latency(std::move(sql));
}

void check_isolation(Database &db, const std::vector<Voiceprint> &voices) {
    // Recreate a same-dimension model update, then switch back to the original signature.
    const auto signature = db.query("SELECT signature FROM native_embedding_spaces WHERE id=1")[0].at("signature");
    db.exec("UPDATE native_embedding_spaces SET signature='prior-model' WHERE id=1");
    require(load_voiceprints(db, "library").empty(), "Mixed vectors from different model revisions");
    auto changed = voices.front();
    changed.mean = voices.back().mean;
    db.exec("BEGIN IMMEDIATE");
    store_voiceprint(db, "library", changed);
    db.exec("COMMIT");
    auto fresh = load_voiceprints(db, "library");
    require(fresh.size() == 1 && fresh.front().mean == changed.mean, "Missing second embedding space");
    db.exec("UPDATE native_embedding_spaces SET signature='other-model' WHERE id=2");
    db.query("UPDATE native_embedding_spaces SET signature=? WHERE id=1", {signature});
    auto restored = load_voiceprints(db, "library");
    require(restored.size() == voices.size() && restored.front().mean == voices.front().mean,
            "Model rollback lost the original vector");

    seed(db, "control", 1);
    db.exec("BEGIN IMMEDIATE");
    store_voiceprint(db, "control", changed);
    db.exec("COMMIT");
    require(load_voiceprints(db, "control").size() == 1, "Run isolation failed");
    db.exec("DELETE FROM media_assets WHERE id='control'");
    require(db.query("SELECT count(*) AS n FROM native_speaker_vec_1")[0]["n"] == voices.size(),
            "Media deletion left an orphan vector");
}

J benchmark(int count, int queries) {
    TemporaryLibrary temp;
    const auto path = temp.directory / "synthetic.sqlite";
    J result{{"profiles", count}, {"queries", queries}};
    {
        Database db(path.string());
        db.init();
        require(db.supportsVectors(), "sqlite-vec unavailable");
        seed(db, "library", count);
        auto baseline = fs::file_size(path);
        std::mt19937 rng(20261214);
        const auto start = Clock::now();
        db.exec("BEGIN IMMEDIATE");
        for (int i = 0; i < count; ++i) {
            const int64_t from = int64_t(i) * 3000;
            store_voiceprint(db, "library", {i, sample(rng), 2000, 1, from, from + 2000});
        }
        db.exec("COMMIT");
        result["insert_ms"] = elapsed_ms(start);
        result["baseline_bytes"] = baseline;
        result["increment_bytes"] = fs::file_size(path) - baseline;
    }
    Database db(path.string());
    db.init();
    auto start = Clock::now();
    const auto voices = load_voiceprints(db, "library");
    result["load_ms"] = elapsed_ms(start);
    require(int(voices.size()) == count, "Load after restart changed count");
    result["payload_bytes"] = voices.size() * voices.front().mean.size() * sizeof(float);
    compare(db, voices, queries, result);
    check_isolation(db, voices);
    result["before_clear_bytes"] = fs::file_size(path);
    start = Clock::now();
    clear_voiceprints(db);
    result["clear_ms"] = elapsed_ms(start);
    result["after_clear_bytes"] = fs::file_size(path);
    const auto free = db.query("PRAGMA freelist_count")[0].at("freelist_count").get<int64_t>();
    const auto page = db.query("PRAGMA page_size")[0].at("page_size").get<int64_t>();
    result["reusable_bytes"] = free * page;
    require(db.query("SELECT id FROM native_voiceprints LIMIT 1").empty() &&
            db.query("SELECT rowid FROM native_speaker_vec_1 LIMIT 1").empty() &&
            db.query("SELECT rowid FROM native_speaker_vec_2 LIMIT 1").empty() &&
            db.query("SELECT count(*) AS n FROM speakers")[0]["n"] == count &&
            db.query("SELECT count(*) AS n FROM transcript_utterances")[0]["n"] == count &&
            db.query("PRAGMA foreign_key_check").empty(), "Cleanup damaged captions or left vectors");
    db.exec("BEGIN IMMEDIATE");
    store_voiceprint(db, "library", voices.front());
    db.exec("COMMIT");
    require(load_voiceprints(db, "library").at(0).mean == voices.front().mean,
            "Failed to reuse a cleared vector space");
    clear_voiceprints(db);
    // Measure physical space separately. Production clear does not run VACUUM.
    db.exec("VACUUM");
    result["after_vacuum_bytes"] = fs::file_size(path);
    require(db.query("PRAGMA quick_check")[0]["quick_check"] == "ok", "SQLite consistency check failed");
    return result;
}

int number(const string &value) {
    int n = 0;
    auto parsed = std::from_chars(value.data(), value.data() + value.size(), n);
    require(parsed.ec == std::errc{} && parsed.ptr == value.data() + value.size() && n > 0,
            "Expected a positive integer");
    return n;
}
} // namespace

int main(int argc, char **argv) try {
    int queries = 100;
    std::vector<int> sizes;
    for (int i = 1; i < argc; ++i) {
        if (std::string(argv[i]) == "--queries") {
            kt::require(++i < argc, "Expected a query count");
            queries = number(argv[i]);
        } else {
            int count = number(argv[i]);
            kt::require(count >= 2 && count <= 1000000, "Expected 2 to 1000000 profiles");
            sizes.push_back(count);
        }
    }
    if (sizes.empty()) sizes = {10, 100, 1000, 10000};
    for (int n : sizes) std::cout << benchmark(n, queries).dump() << std::endl;
    return 0;
} catch (const std::exception &e) {
    std::cerr << e.what() << '\n';
    return 1;
}
