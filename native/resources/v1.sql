CREATE TABLE media_assets (
  id TEXT NOT NULL PRIMARY KEY,
  sampled_fingerprint TEXT, full_sha256 TEXT UNIQUE, title TEXT NOT NULL,
  source_url TEXT, page_url TEXT, local_path TEXT NOT NULL, thumbnail_path TEXT,
  duration_ms INTEGER NOT NULL DEFAULT 0 CHECK(duration_ms >= 0),
  file_size_bytes INTEGER NOT NULL DEFAULT 0 CHECK(file_size_bytes >= 0),
  mime_type TEXT NOT NULL DEFAULT 'video/mp4', width INTEGER, height INTEGER,
  source_type TEXT NOT NULL CHECK(source_type IN ('downloaded','imported','online_stream')),
  created_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER)),
  updated_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER))
);

CREATE TABLE download_tasks (
  id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, page_url TEXT,
  selected_variant_url TEXT, selected_variant_label TEXT, playlist_fingerprint TEXT,
  etag TEXT, last_modified TEXT,
  stream_type TEXT NOT NULL CHECK(stream_type IN ('direct','hls')),
  status TEXT NOT NULL CHECK(status IN ('queued','downloading','merging','paused','completed','failed','canceled')),
  total_bytes INTEGER CHECK(total_bytes >= 0),
  downloaded_bytes INTEGER NOT NULL DEFAULT 0 CHECK(downloaded_bytes >= 0),
  total_segments INTEGER CHECK(total_segments >= 0),
  completed_segments INTEGER NOT NULL DEFAULT 0 CHECK(completed_segments >= 0),
  temp_dir_path TEXT, output_path TEXT,
  media_asset_id TEXT REFERENCES media_assets(id) ON DELETE SET NULL,
  error_code TEXT, error_message TEXT,
  created_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER)),
  updated_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER))
);

CREATE TABLE transcription_runs (
  id TEXT NOT NULL PRIMARY KEY, media_id TEXT NOT NULL REFERENCES media_assets(id) ON DELETE CASCADE,
  asr_model_id TEXT NOT NULL, asr_model_revision TEXT NOT NULL DEFAULT 'unknown',
  diarization_model_id TEXT, source_audio_track TEXT NOT NULL DEFAULT 'default',
  detected_lang TEXT NOT NULL DEFAULT 'auto', engine_config_json TEXT NOT NULL DEFAULT '{}',
  status TEXT NOT NULL CHECK(status IN ('pending','running','done','partial','failed')),
  processed_until_ms INTEGER NOT NULL DEFAULT 0 CHECK(processed_until_ms >= 0),
  time_offset_ms INTEGER NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER))
);

CREATE TABLE speakers (
  id TEXT NOT NULL PRIMARY KEY, run_id TEXT NOT NULL REFERENCES transcription_runs(id) ON DELETE CASCADE,
  label TEXT NOT NULL, custom_name TEXT, color_hex TEXT NOT NULL, UNIQUE(run_id,label)
);

CREATE TABLE speaker_activity_intervals (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, run_id TEXT NOT NULL REFERENCES transcription_runs(id) ON DELETE CASCADE,
  speaker_id TEXT NOT NULL REFERENCES speakers(id) ON DELETE CASCADE,
  start_ms INTEGER NOT NULL CHECK(start_ms >= 0), end_ms INTEGER NOT NULL CHECK(end_ms >= start_ms)
);

CREATE TABLE transcript_utterances (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, run_id TEXT NOT NULL REFERENCES transcription_runs(id) ON DELETE CASCADE,
  seq_index INTEGER NOT NULL, start_ms INTEGER NOT NULL CHECK(start_ms >= 0), end_ms INTEGER NOT NULL CHECK(end_ms >= start_ms),
  speaker_id TEXT REFERENCES speakers(id) ON DELETE SET NULL, overlap_group_id TEXT,
  is_overlapped BOOLEAN NOT NULL DEFAULT FALSE, raw_text TEXT NOT NULL, confidence REAL NOT NULL DEFAULT 1.0,
  timing_granularity TEXT NOT NULL DEFAULT 'segment' CHECK(timing_granularity IN ('segment','token_onset','word_aligned')),
  UNIQUE(run_id,seq_index)
);

CREATE TABLE transcript_words (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  utterance_id INTEGER NOT NULL REFERENCES transcript_utterances(id) ON DELETE CASCADE,
  start_ms INTEGER NOT NULL CHECK(start_ms >= 0), end_ms INTEGER NOT NULL CHECK(end_ms >= start_ms),
  token TEXT NOT NULL, granularity TEXT NOT NULL DEFAULT 'word_aligned' CHECK(granularity IN ('token_onset','word_aligned'))
);

CREATE TABLE translation_runs (
  id TEXT NOT NULL PRIMARY KEY, transcription_run_id TEXT NOT NULL REFERENCES transcription_runs(id) ON DELETE CASCADE,
  target_lang TEXT NOT NULL DEFAULT 'zh-CN', llm_model_id TEXT NOT NULL, llm_model_revision TEXT NOT NULL DEFAULT 'unknown',
  prompt_style TEXT NOT NULL DEFAULT 'natural', prompt_version TEXT NOT NULL DEFAULT 'v1',
  status TEXT NOT NULL CHECK(status IN ('pending','running','done','partial','failed')),
  created_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER))
);

CREATE TABLE translated_utterances (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, translation_run_id TEXT NOT NULL REFERENCES translation_runs(id) ON DELETE CASCADE,
  utterance_id INTEGER NOT NULL REFERENCES transcript_utterances(id) ON DELETE CASCADE,
  translated_text TEXT NOT NULL, is_user_edited BOOLEAN NOT NULL DEFAULT FALSE, UNIQUE(translation_run_id, utterance_id)
);

CREATE TABLE installed_models (
  model_id TEXT NOT NULL, revision TEXT NOT NULL, category TEXT NOT NULL, engine TEXT NOT NULL,
  local_dir_path TEXT NOT NULL, installed_size_bytes INTEGER NOT NULL CHECK(installed_size_bytes >= 0),
  verified_sha256_json TEXT NOT NULL, status TEXT NOT NULL CHECK(status IN ('staging','ready','corrupted')),
  installed_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER)), PRIMARY KEY(model_id,revision)
);

-- A preference selects a mirror of one artifact, never another required artifact.
CREATE TABLE model_mirror_preferences (
  model_id TEXT NOT NULL,
  artifact_id TEXT NOT NULL,
  mirror_name TEXT NOT NULL,
  PRIMARY KEY (model_id, artifact_id)
);

-- Filesystem unlink and the catalog transaction can be separated by a crash.
CREATE TABLE pending_media_deletions (
  local_path TEXT NOT NULL PRIMARY KEY
);

CREATE TABLE browser_bookmarks (
  id TEXT NOT NULL PRIMARY KEY, url TEXT NOT NULL UNIQUE, title TEXT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER))
);

CREATE TABLE browser_history (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL, title TEXT NOT NULL,
  visited_at DATETIME NOT NULL DEFAULT (CAST(strftime('%s','now') AS INTEGER))
);

CREATE INDEX idx_media_fingerprint ON media_assets(sampled_fingerprint);
CREATE INDEX idx_tasks_status_updated ON download_tasks(status,updated_at);
CREATE INDEX idx_trun_media_created ON transcription_runs(media_id,created_at);
CREATE INDEX idx_ttrun_trun_created ON translation_runs(transcription_run_id,created_at);
CREATE INDEX idx_speakers_run ON speakers(run_id);
CREATE INDEX idx_speaker_intervals_run_start ON speaker_activity_intervals(run_id,start_ms);
CREATE INDEX idx_utterances_run_start ON transcript_utterances(run_id,start_ms);
CREATE INDEX idx_words_utterance_start ON transcript_words(utterance_id,start_ms);
CREATE INDEX idx_translated_utterance ON translated_utterances(utterance_id);

CREATE TRIGGER immutable_speakers_owner BEFORE UPDATE OF run_id ON speakers
WHEN NEW.run_id <> OLD.run_id
BEGIN SELECT RAISE(ABORT, 'run ownership is immutable'); END;

CREATE TRIGGER immutable_transcript_utterances_owner BEFORE UPDATE OF run_id ON transcript_utterances
WHEN NEW.run_id <> OLD.run_id
BEGIN SELECT RAISE(ABORT, 'run ownership is immutable'); END;

CREATE TRIGGER immutable_translation_runs_owner BEFORE UPDATE OF transcription_run_id ON translation_runs
WHEN NEW.transcription_run_id <> OLD.transcription_run_id
BEGIN SELECT RAISE(ABORT, 'run ownership is immutable'); END;

CREATE TRIGGER transcript_utterances_insert_owner BEFORE INSERT ON transcript_utterances
WHEN NEW.speaker_id IS NOT NULL AND (SELECT run_id FROM speakers WHERE id = NEW.speaker_id) <> NEW.run_id
BEGIN SELECT RAISE(ABORT, 'cross-run reference'); END;

CREATE TRIGGER transcript_utterances_update_owner BEFORE UPDATE ON transcript_utterances
WHEN NEW.speaker_id IS NOT NULL AND (SELECT run_id FROM speakers WHERE id = NEW.speaker_id) <> NEW.run_id
BEGIN SELECT RAISE(ABORT, 'cross-run reference'); END;

CREATE TRIGGER speaker_activity_intervals_insert_owner BEFORE INSERT ON speaker_activity_intervals
WHEN (SELECT run_id FROM speakers WHERE id = NEW.speaker_id) <> NEW.run_id
BEGIN SELECT RAISE(ABORT, 'cross-run reference'); END;

CREATE TRIGGER speaker_activity_intervals_update_owner BEFORE UPDATE ON speaker_activity_intervals
WHEN (SELECT run_id FROM speakers WHERE id = NEW.speaker_id) <> NEW.run_id
BEGIN SELECT RAISE(ABORT, 'cross-run reference'); END;

CREATE TRIGGER translated_utterances_insert_owner BEFORE INSERT ON translated_utterances
WHEN (SELECT transcription_run_id FROM translation_runs WHERE id = NEW.translation_run_id) <> (SELECT run_id FROM transcript_utterances WHERE id = NEW.utterance_id)
BEGIN SELECT RAISE(ABORT, 'cross-run reference'); END;

CREATE TRIGGER translated_utterances_update_owner BEFORE UPDATE ON translated_utterances
WHEN (SELECT transcription_run_id FROM translation_runs WHERE id = NEW.translation_run_id) <> (SELECT run_id FROM transcript_utterances WHERE id = NEW.utterance_id)
BEGIN SELECT RAISE(ABORT, 'cross-run reference'); END;
