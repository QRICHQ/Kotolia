#include "diagnostics/log.hpp"
#include "bridge/command.hpp"
#include "database/voiceprints.hpp"
#include "subtitles/cloud.hpp"
#include "subtitles/text_tracks.hpp"
#include "kotolia_core.h"
#include "network/hls_cipher.hpp"
#include "media/series.hpp"
#include <cstring>

namespace kt {
Command::Command(const string &root, const J &q, const MediaInput &source, Database &db)
    : root(root), q(q), source(source), db(db), op(q.at("op")), id(str(q, "id")),
      path(str(q, "path")), url(str(q, "url")), title(str(q, "title")), rawUrl(url) {
    if (!url.empty()) {
        url = stableUrl(url);
        if (title == rawUrl)
            title = url;
    }
}

J Command::execute() {
    if (op == "resumePlan") return resume_plan(db, q);
    if (op == "state") return state();
    if (op == "cloudPlan" || op == "cloudWrite" || op == "cloudFinish")
        return cloud_translation(db, q);
    if (op == "voiceprintUsage") return voiceprint_usage(db);
    if (op == "clearVoiceprints") {
        Work work;
        clear_voiceprints(db);
        return J::object();
    }
    if (op == "migrate" || op == "install" || op == "removeModel") return models();
    if (op == "add" || op == "linkMedia" || op == "delete") return media_command();
    if (op == "series" || op == "seriesAdd" || op == "seriesOrder" || op == "seriesDetach" ||
        op == "seriesDissolve" || op == "seriesFavorite")
        return manage_series(db, q);
    if (op == "played" || op == "saveMedia" || op == "renameMedia" || op == "renameBookmark" || op == "captionPolicy" || op == "forgetPlayback" || op == "clearPlayback" || op == "historyPolicy" ||
        op == "folder" || op == "bookmarkFolder" || op == "moveBookmarkFolder" || op == "removeFolder" ||
        op == "removeBookmarkFolder" || op == "removeBookmark" || op == "moveBookmark" ||
        op == "saveBookmark" || op == "moveMedia" || op == "position" || op == "favorite" ||
        op == "visit" || op == "bookmark" || op == "clearHistory" || op == "task")
        return organize();
    return subtitles();
}

static J call(const string &root, J &q, const MediaInput &source) {
    const bool privateVoicesReady = q.value("privateVoicesReady", false);
    q.erase("privateVoicesReady");  // Storage policy does not affect inference cache keys.
    const string op = q.at("op");
    if (op == "cloudProfile" || op == "cloudRequest" || op == "cloudReply")
        return cloud_message(q);
    if (op == "diagnosticStart" || op == "diagnosticEvent" || op == "diagnosticExport")
        return diagnostics::handle(root, q);
    if (op == "cancel" || op == "status" || op == "interruptWindow" || op == "translationPosition")
        return Work::control(op, q);
    if (op == "previewOpen" || op == "previewNext" || op == "previewRange" || op == "previewClose")
        return preview(root, q);
    if (op == "streamCipher") return stream_cipher(q);
    if (op == "streamRange")
        return stream_range(str(q, "session"));
    if (op == "rangePlan") {
        int64_t duration = q.at("duration"), length = q.at("length");
        require(length > 0 && duration > 0 && duration <= 86400000, "Invalid on-demand video");
        J windows = J::array();
        for (int64_t t = 0; t < duration; t += 30000)
            windows.push_back({{"anchor", t}, {"end", std::min<int64_t>(duration, t + 30000)}});
        auto key = hash_text(q.dump());
        return {{"windows", windows}, {"fingerprint", key}, {"length", length}};
    }
    if (op == "captionPlan") return caption_plan(q);
    if (op == "playlist") return plan_playlist(q);
    if (op == "merge") {
        const auto id = str(q, "id");
        require(valid_path(id) && id.find("/") == string::npos, "Invalid download ID");
        if (q.value("preview", false)) {
            Job download;
            merge_hls(root + "/incoming/" + id, q.at("plan"), download);
        } else {
            Work work;
            merge_hls(root + "/incoming/" + id, q.at("plan"), work.job());
        }
        return J::object();
    }
    if (op == "translationIdle") {
        set_translation_idle(q.at("minutes").get<int>());
        return J::object();
    }
    if (op == "releaseTranslation") {
        release_translation();
        return J::object();
    }
    Database db(root + "/kotolia.sqlite", privateVoicesReady);
    Command command(root, q, source, db);
    db.init();
    return command.execute();
}
} // namespace kt

static char *failure(const kt::diagnostics::Trace &trace, const char *code, const char *message,
                     const char *field = nullptr) noexcept {
    trace.fail(code);
    try {
        kt::J result = {{"error", message}, {"errorCode", code}};
        if (field) result["errorField"] = field;
        return strdup(result.dump(-1, ' ', false, kt::J::error_handler_t::replace).c_str());
    } catch (...) {
        return strdup("{\"error\":\"Unable to complete action\"}");
    }
}

char *kt_call(const char *root, const char *request) {
    return kt_call_media(root, request, -1, 0, 0);
}
char *kt_call_media(const char *root, const char *request, int fd, int64_t offset, int64_t length) {
    kt::diagnostics::Trace trace;
    try {
        auto q = kt::J::parse(request);
        trace.begin(q);
        auto result = kt::call(root, q, {fd, offset, length});
        trace.finish(result);
        return strdup(result.dump(-1, ' ', false, kt::J::error_handler_t::replace).c_str());
    } catch (const kt::Failure &e) {
        return failure(trace, e.code, e.what(), e.field);
    } catch (const kt::J::exception &e) {
        return failure(trace, "invalid_payload", e.what());
    } catch (const std::invalid_argument &e) {
        return failure(trace, "invalid_argument", e.what());
    } catch (const std::exception &e) {
        return failure(trace, "core_failure", e.what());
    } catch (...) {
        trace.fail("unknown_exception");
    }
    return strdup("{\"error\":\"Unable to complete action\"}");
}
void kt_free(char *result) {
    free(result);
}
