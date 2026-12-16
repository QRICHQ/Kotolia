#pragma once
#include "database/database.hpp"

namespace kt {
void initialize_series(Database &db);
// These two hooks run inside the caller's media transaction.
void infer_episode(Database &db, const string &media, const string &title);
void prune_series(Database &db);
J manage_series(Database &db, const J &q);
void toggle_favorite(Database &db, const string &id);
void move_media(Database &db, const string &id, const string &folder);
} // namespace kt
