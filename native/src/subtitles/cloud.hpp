#pragma once
#include "database/database.hpp"

namespace kt {
// Transport and key storage are platform-owned. These calls never need a key.
J cloud_message(const J &q);
J cloud_translation(Database &db, const J &q);
} // namespace kt
