package com.siulyn.kotolia.core

import androidx.annotation.StringRes
import com.siulyn.kotolia.R

// Only map messages owned by the shared core. Never translate user text or file names.
@StringRes
private fun coreResource(raw: String): Int? = when (raw) {
    "Check the service URL and model name." -> R.string.core_cloud_profile
    "Use a JSON object without reserved request fields." -> R.string.core_cloud_options
    "The service did not return a complete translation." -> R.string.core_cloud_reply
    "Invalid video range" -> R.string.core_invalid_video_range
    "This video can’t be read at arbitrary positions." -> R.string.core_this_video_can_t_be_read_at_arbitrary_positions
    "Unable to read the video size" -> R.string.core_unable_to_read_the_video_size
    "Model not found" -> R.string.core_model_not_found
    "Choose 0–20 previous lines." -> R.string.core_choose_0_20_previous_lines
    "Unsupported translation hardware" -> R.string.core_unsupported_translation_hardware
    "The prompt is too long or contains invalid characters." -> R.string.core_the_prompt_is_too_long_or_contains_invalid_characters
    "Unable to open library" -> R.string.core_unable_to_open_library
    "Update Kotolia to open this library." -> R.string.core_update_kotolia_to_open_this_library
    "Check the subtitle text and timing." -> R.string.core_check_the_subtitle_text_and_timing
    "Wait for the current task to finish." -> R.string.core_wait_for_the_current_task_to_finish
    "Use a URL without a username or password." -> R.string.core_use_a_url_without_a_username_or_password
    "Subtitle file is too large" -> R.string.core_subtitle_file_is_too_large
    "No valid SRT subtitles found" -> R.string.core_no_valid_srt_subtitles_found
    "Invalid on-demand video" -> R.string.core_invalid_on_demand_video
    "Subtitles are unavailable for encrypted live streams." -> R.string.core_encrypted_live_subtitles
    "No readable audio segments" -> R.string.core_no_readable_audio_segments
    "The live stream skipped a segment. Restart subtitles." -> R.string.core_the_live_stream_skipped_a_segment_restart_subtitles
    "Invalid download ID" -> R.string.core_invalid_download_id
    "Invalid video reference" -> R.string.core_invalid_video_reference
    "Invalid media path" -> R.string.core_invalid_media_path
    "Enter a valid folder name." -> R.string.core_enter_a_valid_folder_name
    "Folder name already in use" -> R.string.core_folder_name_already_in_use
    "Series not found" -> R.string.core_series_missing
    "Enter a valid series name." -> R.string.core_invalid_series_name
    "Series name already in use" -> R.string.core_series_name_conflict
    "Choose an episode number from 1 to 9999." -> R.string.core_invalid_episode
    "That episode number is already in use." -> R.string.core_episode_conflict
    "The episode list changed. Please try again." -> R.string.core_series_changed
    "Choose an episode from this series as the cover." -> R.string.core_invalid_series_cover
    "Folder not found" -> R.string.core_folder_not_found
    "A folder can’t be moved into itself or one of its subfolders." -> R.string.core_bookmark_folder_cycle
    "Only web links are supported" -> R.string.core_only_web_links_are_supported
    "Invalid download URL" -> R.string.core_invalid_download_url
    "Video not found" -> R.string.core_video_not_found
    "Select the original video again." -> R.string.core_select_the_original_video_again
    "The video changed. Import it again." -> R.string.core_the_video_changed_import_it_again
    "No subtitles to save" -> R.string.core_no_subtitles_to_save
    "Edited manually" -> R.string.core_edited_manually
    "Imported subtitles" -> R.string.core_imported_subtitles
    "Invalid local video" -> R.string.core_invalid_local_video
    "Select online media" -> R.string.core_select_online_media
    "Invalid playback interval" -> R.string.core_invalid_playback_interval
    "No speech detected" -> R.string.core_no_speech_detected
    "Invalid local file" -> R.string.core_invalid_local_file
    "Turn on speaker identification before separating voices." -> R.string.core_turn_on_speaker_identification_before_separating_voices
    "Download the voice separation model first." -> R.string.core_download_the_voice_separation_model_first
    "Voices could not be separated. Mixed subtitles were kept. Check the separation model." -> R.string.core_voices_could_not_be_separated_mixed_subtitles_were_kept_check_the_separation_model
    "Select a subtitle version" -> R.string.core_select_a_subtitle_version
    "Unknown action" -> R.string.core_unknown_action
    "Unable to complete action" -> R.string.core_unable_to_complete_action
    "Unable to read downloaded segment" -> R.string.core_unable_to_read_downloaded_segment
    "Not enough memory" -> R.string.core_not_enough_memory
    "Unable to merge video" -> R.string.core_unable_to_merge_video
    "Invalid video segment" -> R.string.core_invalid_video_segment
    "Invalid media tracks" -> R.string.core_invalid_media_tracks
    "Missing media tracks" -> R.string.core_missing_media_tracks
    "Unable to read segment" -> R.string.core_unable_to_read_segment
    "Invalid media timestamps" -> R.string.core_invalid_media_timestamps
    "Unable to create MP4" -> R.string.core_unable_to_create_mp4
    "Unable to package video" -> R.string.core_unable_to_package_video
    "Incomplete file" -> R.string.core_incomplete_file
    "Unable to write. Check available storage." -> R.string.core_unable_to_write_check_available_storage
    "Invalid playlist" -> R.string.core_invalid_playlist
    "Invalid segment length" -> R.string.core_invalid_segment_length
    "Protected video can’t be downloaded" -> R.string.core_protected_video_can_t_be_downloaded
    "Missing key URL" -> R.string.core_missing_key_url
    "Unsupported initialization segment" -> R.string.core_unsupported_initialization_segment
    "Changing initialization segments is unsupported" -> R.string.core_changing_initialization_segments_is_unsupported
    "This video can only be streamed" -> R.string.core_this_video_can_only_be_streamed
    "Missing audio playlist" -> R.string.core_missing_audio_playlist
    "Live video can only be streamed" -> R.string.core_live_video_can_only_be_streamed
    "Invalid segment count" -> R.string.core_invalid_segment_count
    "Invalid segment size" -> R.string.core_invalid_segment_size
    "Missing segment" -> R.string.core_missing_segment
    "Invalid segment encryption settings" -> R.string.core_invalid_segment_encryption_settings
    "Invalid segment key" -> R.string.core_invalid_segment_key
    "Decryption failed" -> R.string.core_decryption_failed
    "Segment verification failed" -> R.string.core_segment_verification_failed
    "Not enough storage" -> R.string.core_not_enough_storage
    "Timeline changes are unsupported for separate tracks" -> R.string.core_timeline_changes_are_unsupported_for_separate_tracks
    "Speaker " -> R.string.core_speaker
    "Check model files and available memory." -> R.string.core_check_model_files_and_available_memory
    "Download this model first — " -> R.string.core_download_this_model_first
    "Video not saved locally" -> R.string.core_video_not_saved_locally
    "Invalid time range" -> R.string.core_invalid_time_range
    "Unable to initialize audio" -> R.string.core_unable_to_initialize_audio
    "Unable to read audio" -> R.string.core_unable_to_read_audio
    "Unable to read online audio" -> R.string.core_unable_to_read_online_audio
    "Unable to read video" -> R.string.core_unable_to_read_video
    "Unable to seek audio" -> R.string.core_unable_to_seek_audio
    "Invalid video timestamps" -> R.string.core_invalid_video_timestamps
    "Turn off speaker identification for videos over an hour." -> R.string.core_turn_off_speaker_identification_for_videos_over_an_hour
    "No recognizable audio track" -> R.string.core_no_recognizable_audio_track
    "Translation accelerator unavailable" -> R.string.core_translation_accelerator_unavailable
    "Translation accelerator not found" -> R.string.core_translation_accelerator_not_found
    "Invalid model timeout" -> R.string.core_invalid_model_timeout
    "Split this long subtitle into shorter lines." -> R.string.core_split_this_long_subtitle_into_shorter_lines
    "Shorten the prompt or split the subtitle." -> R.string.core_shorten_the_prompt_or_split_the_subtitle
    "No valid translation generated" -> R.string.core_no_valid_translation_generated
    "Unable to prepare subtitle input" -> R.string.core_unable_to_prepare_subtitle_input
    "Unable to prepare translation output" -> R.string.core_unable_to_prepare_translation_output
    "Translation interrupted" -> R.string.core_translation_interrupted
    "Incomplete translation. Try again." -> R.string.core_incomplete_translation_try_again
    "Unable to load CPU translation backend" -> R.string.core_unable_to_load_cpu_translation_backend
    "Acceleration library unavailable" -> R.string.core_acceleration_library_unavailable
    "Translation requires a 64-bit device" -> R.string.core_translation_requires_a_64_bit_device
    "Incomplete model file" -> R.string.core_incomplete_model_file
    "Unable to read model" -> R.string.core_unable_to_read_model
    "Unable to read model archive" -> R.string.core_unable_to_read_model_archive
    "Incomplete model archive" -> R.string.core_incomplete_model_archive
    "Invalid model file" -> R.string.core_invalid_model_file
    "Not enough storage to extract model" -> R.string.core_not_enough_storage_to_extract_model
    "Unable to create model folder" -> R.string.core_unable_to_create_model_folder
    "Verification failed. Download the model again." -> R.string.core_verification_failed_download_the_model_again
    "Unable to install model" -> R.string.core_unable_to_install_model
    "Model file verification failed" -> R.string.core_model_file_verification_failed
    "Unable to save model" -> R.string.core_unable_to_save_model
    "Invalid segment duration" -> R.string.core_invalid_segment_duration
    "Invalid download session" -> R.string.core_invalid_download_session
    "Unexpected video size" -> R.string.core_unexpected_video_size
    "Unsupported format" -> R.string.core_unsupported_format
    "Unable to create download file" -> R.string.core_unable_to_create_download_file
    "Unable to reset download file" -> R.string.core_unable_to_reset_download_file
    "Unable to start playback cache" -> R.string.core_unable_to_start_playback_cache
    "Unexpected segment order" -> R.string.core_unexpected_segment_order
    "Invalid download segment" -> R.string.core_invalid_download_segment
    "Cache write failed" -> R.string.core_cache_write_failed
    "Finish the previous download and playback first." -> R.string.core_finish_the_previous_download_and_playback_first
    "Playback cache closed" -> R.string.core_playback_cache_closed
    "Unable to load voiceprint model" -> R.string.core_unable_to_load_voiceprint_model
    "Audio session unavailable" -> R.string.core_audio_session_unavailable
    "Invalid online audio position" -> R.string.core_invalid_online_audio_position
    "Incomplete audio range" -> R.string.core_incomplete_audio_range
    "Canceled" -> R.string.core_canceled
    else -> null
}

internal fun localizedCoreMessage(raw: String, message: (Int) -> String): String {
    if (raw == message(R.string.legacy_edited)) return message(R.string.core_edited_manually)
    if (raw == message(R.string.legacy_imported)) return message(R.string.core_imported_subtitles)
    val speaker = if (raw.startsWith("Speaker ")) "Speaker " else message(R.string.legacy_speaker)
    if (raw.startsWith(speaker)) {
        val number = raw.removePrefix(speaker)
        if (number.toIntOrNull() != null) return message(R.string.core_speaker) + number
    }
    val prefix = "Download this model first — "
    if (raw.startsWith(prefix)) return message(R.string.core_download_this_model_first) + raw.removePrefix(prefix)
    return coreResource(raw)?.let(message) ?: raw
}

// Only error paths use a fallback. Speaker and version labels may be user-authored.
internal fun coreErrorMessage(code: String, raw: String, message: (Int) -> String): String = when {
    code == "database_too_new" -> message(R.string.core_update_kotolia_to_open_this_library)
    code.startsWith("database_") -> message(R.string.core_database_failed)
    code == "model_required" && raw.startsWith("Download this model first — ") ->
        localizedCoreMessage(raw, message)
    else -> message(coreResource(raw) ?: R.string.core_operation_failed)
}

internal class UserFailure(val label: String) : IllegalStateException(label)

internal inline fun checkForUser(condition: Boolean, label: () -> String) {
    if (!condition) throw UserFailure(label())
}

internal fun failureMessage(error: Exception, message: (Int) -> String): String = when (error) {
    is CoreFailure -> error.message ?: message(R.string.core_operation_failed)
    is UserFailure -> error.label
    is java.net.SocketException, is java.net.UnknownHostException, is java.net.SocketTimeoutException,
    is javax.net.ssl.SSLException -> message(R.string.core_network_failed)
    is java.io.FileNotFoundException, is SecurityException -> message(R.string.core_file_access_failed)
    else -> message(R.string.core_operation_failed)
}

internal class CoreFailure(val code: String, label: String, val field: String? = null) : IllegalStateException(label)

@StringRes
internal fun modelDescription(id: String): Int? = when (id) {
    "silero-vad-6.3-16k" -> R.string.model_silero_vad_63
    "silero-vad-16k-2025" -> R.string.model_silero_vad_16k_2025
    "sensevoice-small-int8" -> R.string.model_sensevoice_small_int8
    "whisper-turbo-int8" -> R.string.model_whisper_turbo_int8
    "qwen3-asr-0.6b-int8" -> R.string.model_qwen3_asr_0_6b_int8
    "funasr-nano-int8" -> R.string.model_funasr_nano_int8
    "pyannote-campplus-bundle" -> R.string.model_pyannote_campplus_bundle
    "convtasnet-sepclean-16k" -> R.string.model_convtasnet_sepclean_16k
    "hy-mt3-1.8b-q4_k_m" -> R.string.model_hy_mt3_1_8b_q4_k_m
    "qwen3.5-0.8b-q4_k_m" -> R.string.model_qwen3_5_0_8b_q4_k_m
    "qwen3.5-2b-q4_k_m" -> R.string.model_qwen3_5_2b_q4_k_m
    "qwen3.5-4b-q4_k_m" -> R.string.model_qwen3_5_4b_q4_k_m
    else -> null
}
