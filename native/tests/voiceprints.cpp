#include "database/voiceprints.hpp"
#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <limits>
using namespace kt;

namespace {
namespace fs = std::filesystem;

struct Library {
    fs::path root = fs::temp_directory_path() / ("kotolia-voices-" + Database(":memory:").uuid());
    string main = (root / "kotolia.sqlite").string();
    fs::path privateFile = root / "voices/voiceprints.sqlite";
    Library() { require(fs::create_directory(root), "Isolated test directory required"); }
    ~Library() {
        std::error_code ignored;
        fs::remove_all(root, ignored);
    }
};

void seed(Database &db, string run) {
    db.query("INSERT INTO media_assets(id,title,local_path,source_type) VALUES(?,'Fixture','x','imported')", {run});
    db.query("INSERT INTO transcription_runs(id,media_id,asr_model_id,status) VALUES(?,?,'test','partial')",
             {run,run});
    db.append(run,0,{{"text","Hello"},{"speaker","Speaker 1"},{"start",1},{"end",3000}});
}
void run_test(const string &path) {
    Voiceprint a{0,std::vector<float>(192,0.f),950,1,42,992};
    a.mean[10]=0.4f;
    Voiceprint b=a;
    b.weight=2000;
    b.mean[11]=0.5f;
    {
        Database db(path);
        db.init();
        seed(db, "a");
        seed(db, "b");
        require(load_voiceprints(db, "a").empty(), "First session must not have identities");
        db.exec("BEGIN IMMEDIATE");
        store_voiceprint(db, "a", a);
        store_voiceprint(db, "b", b);
        db.exec("COMMIT");
    }
    Database db(path);
    db.init();
    auto stored=load_voiceprints(db, "a");
    require(stored.size()==1 && stored[0].mean == a.mean && stored[0].weight==950 && stored[0].end==992,
            "Stored voice changed on re-open");
    require(load_voiceprints(db,"b").at(0).mean == b.mean, "Voice crossed media boundaries");
    require(db.query("SELECT 1 FROM native_voice_libraries").empty(), "Unexpected enrollment");
    db.exec("INSERT INTO native_voice_libraries VALUES(1,'Series A'),(2,'Series B');"
            "INSERT INTO native_voice_identities VALUES(1,1,'Guest'),(2,2,'Host');"
            "INSERT INTO native_voice_members SELECT 1,1,id FROM speakers");
    bool wrongLibrary = false;
    try {
        db.exec("INSERT INTO native_voice_members SELECT 2,1,id FROM speakers WHERE run_id='a'");
    } catch (const Failure &) { wrongLibrary = true; }
    require(wrongLibrary && load_voiceprints(db, "b").size() == 1, "Library scope bypassed");
    auto nearest=db.query("SELECT rowid FROM native_speaker_vec_1 WHERE embedding MATCH "
                          "(SELECT embedding FROM native_speaker_vec_1 WHERE rowid=2) AND k=1");
    require(nearest.at(0).at("rowid")==2, "Nearest speaker not found");
    db.exec("BEGIN IMMEDIATE");
    store_voiceprint(db, "a", b);
    require(load_voiceprints(db, "a").at(0).mean == b.mean, "Mean not updated");
    db.exec("ROLLBACK");
    require(load_voiceprints(db, "a").at(0).mean == a.mean, "Rollback left a partial voice");
    auto bad=b;
    bad.mean[4]=std::numeric_limits<float>::quiet_NaN();
    store_voiceprint(db,"a",bad);
    bad.mean.resize(48);
    store_voiceprint(db,"a",bad);
    require(load_voiceprints(db,"a").at(0).mean == a.mean,"Invalid voice replaced a valid one");
    db.exec("UPDATE native_embedding_spaces SET signature='old-model'");
    require(load_voiceprints(db,"a").empty(), "Mixed incompatible embedding models");
    db.exec("BEGIN IMMEDIATE");
    store_voiceprint(db, "a", b);
    db.exec("COMMIT");
    require(load_voiceprints(db,"a").at(0).mean==b.mean, "New space not created");
    db.exec("DELETE FROM media_assets WHERE id='a'");
    require(db.query("SELECT speaker_id FROM native_voice_members").size() == 1,
            "Removing one episode changed an unrelated source");
    require(db.query("SELECT rowid FROM native_speaker_vec_2").empty() &&
            db.query("SELECT rowid FROM native_speaker_vec_1").size()==1, "Orphan vectors survived media deletion");
    clear_voiceprints(db);
    require(db.query("SELECT 1 FROM native_voice_members").empty(), "Cleared speaker still linked");
    require(db.query("SELECT rowid FROM native_speaker_vec_1").empty() &&
            db.query("SELECT id FROM transcript_utterances").size()==1 &&
            db.query("SELECT id FROM speakers").size()==1, "Clear changed saved captions");
}
void cannot_clear(Database &db) {
    try {
        clear_voiceprints(db);
        require(false, "Reported successful cleanup of an unavailable vector store");
    } catch (const Failure &e) {
        require(string(e.code) == "voice_storage_unavailable", "Unexpected clear failure");
    }
}

void main_file_is_private(Database &db) {
    require(db.query("SELECT name FROM main.sqlite_master WHERE name LIKE '%voiceprints%' "
                     "OR name LIKE '%speaker_vec_%' OR name='native_embedding_spaces'").empty(),
            "Embedding storage leaked into the backed-up library");
}

void lifecycle(bool isolated) {
    Library library;
    if (isolated) fs::create_directory(library.privateFile.parent_path());
    auto vectors = string(isolated ? "voices.private_speaker_vec_" : "main.native_speaker_vec_");
    auto spaces = string(isolated ? "voices.native_embedding_spaces" : "main.native_embedding_spaces");
    auto count = [&](Database &db, int key) {
        auto sql = "SELECT count(*) AS n FROM " + vectors + std::to_string(key);
        return db.query(sql.c_str())[0]["n"].get<int>();
    };
    Voiceprint a{0, std::vector<float>(192, .03125f), 2200, 1, 0, 2200};
    Voiceprint b = a;
    b.mean[9] = .45f;
    {
        Database db(library.main, isolated);
        db.init();
        db.init(); // The same connection must not attach the private file twice.
        require(db.privateVoices() == isolated && db.supportsVectors(), "Unexpected storage mode");
        seed(db, "a");
        seed(db, "b");
        db.exec("BEGIN IMMEDIATE");
        store_voiceprint(db, "a", a);
        store_voiceprint(db, "b", b);
        db.exec("COMMIT");
        require(count(db, 1) == 2, "Initial vectors missing");
        const auto usage = voiceprint_usage(db);
        require(usage.at("vectorBytes") == 2 * 192 * 4 && usage.at("allocatedBytes") > 1536,
                "Incorrect live or allocated voiceprint space");
        db.exec("INSERT INTO native_voice_libraries VALUES(1,'Series');"
                "INSERT INTO native_voice_identities VALUES(1,1,'Person');"
                "INSERT INTO native_voice_members SELECT 1,1,id FROM speakers");
        if (isolated) {
            main_file_is_private(db);
            require(db.query("SELECT name FROM voices.sqlite_master WHERE name IN "
                             "('speakers','transcript_utterances','media_assets')").empty(),
                    "Private database received media or subtitle tables");
        }
        // Let the connection close inside an uncommitted, cross-file delete.
        db.exec("BEGIN IMMEDIATE; DELETE FROM media_assets WHERE id='a'");
        require(count(db, 1) == 1, "Owner deletion did not immediately delete its vector");
    }
    {
        Database db(library.main, isolated);
        db.init();
        require(count(db, 1) == 2 && load_voiceprints(db, "a").at(0).mean == a.mean &&
                load_voiceprints(db, "b").at(0).mean == b.mean, "Shutdown did not roll back both files");
        db.exec(("UPDATE " + spaces + " SET signature='older-model'").c_str());
        require(load_voiceprints(db, "a").empty(), "Old model used for matching");
        db.exec("BEGIN IMMEDIATE");
        store_voiceprint(db, "a", b);
        store_voiceprint(db, "b", a);
        db.exec("COMMIT");
        require(count(db, 1) == 2 && count(db, 2) == 2, "Model space overwritten");
    }
    if (isolated) {
        Library restored;
        fs::create_directory(restored.privateFile.parent_path());
        fs::copy_file(library.main, restored.main);
        Database backup(restored.main, true);
        backup.init();
        require(load_voiceprints(backup, "b").empty() && backup.timeline("b").at("rows").size() == 1,
                "Standalone library backup lost captions or retained vectors");
        Database hidden(library.main, false);
        hidden.init();
        require(hidden.privateVoices() && !hidden.supportsVectors(), "Unconfirmed storage was enabled");
        store_voiceprint(hidden, "a", a);
        main_file_is_private(hidden);
        cannot_clear(hidden);
    }
    {
        Database offline(library.main, isolated, VectorModule::Unavailable);
        offline.init();
        require(!offline.supportsVectors() && load_voiceprints(offline, "b").empty() &&
                offline.timeline("b").at("rows").size() == 1, "Missing module prevented caption access");
        store_voiceprint(offline, "b", b);
        cannot_clear(offline);
        require(offline.query("SELECT 1 FROM native_voice_members").size() == 2,
                "Unsuccessful cleanup partially removed user data");
        offline.exec("BEGIN IMMEDIATE; DELETE FROM media_assets WHERE id='a'; ROLLBACK");
        require(offline.query("SELECT 1 FROM native_voice_reap").empty(), "Rolled-back cleanup leaked");
        offline.exec("DELETE FROM media_assets WHERE id='a'");
        require(offline.query("SELECT 1 FROM native_voice_reap").size() == 1,
                "Missing deferred cleanup marker");
    }
    {
        Database db(library.main, isolated);
        db.init();
        require(db.supportsVectors() && db.query("SELECT 1 FROM native_voice_reap").empty(),
                "Could not recover the vector store");
        require(count(db, 1) == 1 && count(db, 2) == 1 && load_voiceprints(db, "b").at(0).mean == a.mean,
                "Lost unrelated voice or retained an orphan after recovery");
        db.exec("BEGIN IMMEDIATE; DELETE FROM transcription_runs WHERE id='b'");
        require(count(db, 1) == 0 && count(db, 2) == 0, "Source deletion left an orphan");
        db.exec("ROLLBACK");
        require(count(db, 1) == 1 && count(db, 2) == 1, "Delete rollback failed");
        require(voiceprint_usage(db).at("vectorBytes") == 1536, "Missed an older model space");
        clear_voiceprints(db);
        require(voiceprint_usage(db).at("vectorBytes") == 0, "Cleared voiceprints still counted");
        require(count(db, 1) == 0 && count(db, 2) == 0 &&
                db.query("SELECT 1 FROM native_voice_members").empty() &&
                db.timeline("b").at("rows").size() == 1, "Clear changed the saved source");
        if (isolated) main_file_is_private(db);
    }
}

void blocked_private_file() {
    Library library;
    {
        Database db(library.main, true);
        db.init();
        require(!db.supportsVectors() && !fs::exists(library.privateFile),
                "Unprepared directory accepted");
        seed(db, "a");
        main_file_is_private(db);
    }
    fs::create_directory(library.privateFile.parent_path());
    std::ofstream(library.privateFile) << "not an SQLite file";
    Database db(library.main, true);
    db.init();
    require(!db.supportsVectors() && db.timeline("a").at("rows").size() == 1,
            "Damaged private file made captions inaccessible");
    cannot_clear(db);
    main_file_is_private(db);
}

void late_space(bool isolated) {
    Library library;
    if (isolated) fs::create_directory(library.privateFile.parent_path());
    const auto table = string(isolated ? "voices.private_speaker_vec_1" : "main.native_speaker_vec_1");
    auto count = [&](Database &db) {
        return db.query(("SELECT count(*) AS n FROM " + table).c_str())[0]["n"].get<int>();
    };
    {
        Database early(library.main, isolated), writer(library.main, isolated);
        early.init();
        writer.init();
        seed(writer, "owner");
        auto insert = [&] {
            writer.exec("BEGIN IMMEDIATE");
            store_voiceprint(writer, "owner", {0, std::vector<float>(192, .1f), 2000, 1, 0, 2000});
            writer.exec("COMMIT");
            require(count(writer) == 1, "Late model space missing");
        };
        insert();
        clear_voiceprints(early);
        require(count(writer) == 0, "Clear missed a later model space");
        insert();
        early.exec("DELETE FROM media_assets WHERE id='owner'");
    }
    Database recovered(library.main, isolated);
    recovered.init();
    require(recovered.supportsVectors() && count(recovered) == 0 &&
            recovered.query("SELECT 1 FROM native_voice_reap").empty(),
            "Orphan survived its owner's deletion on an older connection");
}

void old_trigger() {
    Library library;
    {
        Database db(library.main);
        db.init();
        seed(db, "old");
        db.exec("BEGIN IMMEDIATE");
        store_voiceprint(db, "old", {0, std::vector<float>(192, .1f), 2000, 1, 0, 2000});
        db.exec("CREATE TRIGGER main.native_speaker_vec_1_cleanup AFTER DELETE ON native_voiceprints "
                "WHEN OLD.space=1 BEGIN DELETE FROM native_speaker_vec_1 WHERE rowid=OLD.id; END; COMMIT");
    }
    {
        Database db(library.main, false, VectorModule::Unavailable);
        db.init();
        db.exec("DELETE FROM media_assets WHERE id='old'");
        require(db.query("SELECT 1 FROM speakers").empty(), "Old trigger blocked media deletion");
    }
    Database db(library.main);
    db.init();
    require(db.query("SELECT 1 FROM native_speaker_vec_1").empty(), "Old vector not reclaimed");
}
} // namespace

int main() try {
    Library original;
    run_test(original.main);
    lifecycle(false);
    lifecycle(true);
    late_space(false);
    late_space(true);
    old_trigger();
    blocked_private_file();
    std::cout << "Voiceprint isolation and fallback passed\n";
} catch (const std::exception &e) {
    std::cerr << e.what() << '\n';
    return 1;
}
