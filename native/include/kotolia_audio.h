#ifndef KOTOLIA_AUDIO_H
#define KOTOLIA_AUDIO_H

#include <stdint.h>

#if defined(__GNUC__)
#define KT_API __attribute__((visibility("default")))
#else
#define KT_API
#endif

#ifdef __cplusplus
extern "C" {
#endif

typedef struct kt_audio kt_audio;

enum {
    KT_AUDIO_RATE = 16000,
    KT_AUDIO_MAX_PCM = 16384,
    KT_AUDIO_MAX_READ = 32768
};

enum kt_audio_format {
    KT_AUDIO_MP4 = 0, /* Also accepts fMP4 with its initialization segment. */
    KT_AUDIO_WEBM,
    KT_AUDIO_FLV,
    KT_AUDIO_MPEG_TS
};

enum kt_audio_event_kind {
    KT_AUDIO_READ = 1,
    KT_AUDIO_OPENED,
    KT_AUDIO_PCM,
    KT_AUDIO_EOF,
    KT_AUDIO_DISCONTINUITY, /* Input provider requests a new byte stream/session. */
    KT_AUDIO_CANCELED,
    KT_AUDIO_FAILED
};

enum kt_audio_input_status {
    KT_AUDIO_BYTES = 0,
    KT_AUDIO_INPUT_EOF,
    KT_AUDIO_INPUT_DISCONTINUITY,
    KT_AUDIO_INPUT_FAILED
};

enum kt_audio_result {
    KT_AUDIO_OK = 0,
    KT_AUDIO_TIMEOUT = 1,
    KT_AUDIO_STALE = 2,
    KT_AUDIO_INVALID = -1,
    KT_AUDIO_INTERNAL = -2
};

enum kt_audio_flag {
    KT_AUDIO_PCM_DISCONTINUOUS = 1
};

typedef struct {
    int32_t format;       /* enum kt_audio_format */
    int32_t audio_stream; /* Absolute container stream index, or -1 for best audio. */
    int32_t seekable;     /* 1 if the source can serve arbitrary absolute offsets, else 0. */
    int64_t byte_length;  /* -1 if unknown. */
} kt_audio_options;

typedef struct {
    int32_t kind;
    int32_t count;       /* READ byte limit or PCM frame count. */
    int32_t flags;       /* PCM flags. */
    int32_t detail;      /* FAILED FFmpeg error code. */
    uint64_t generation;
    uint64_t request;    /* READ reply token. */
    int64_t byte_offset; /* READ absolute offset. */
    int64_t pts_us;      /* PCM source PTS or OPENED source origin. May be negative. */
    int64_t first_frame; /* PCM delivered-frame index within this generation. */
    int64_t duration_us; /* OPENED duration, or -1 if unavailable. */
    int32_t audio_stream; /* OPENED selected container stream index. */
} kt_audio_event;

/* Starts generation 1. The caller owns the handle, and each handle has its own worker. */
KT_API int32_t kt_audio_create(const kt_audio_options *options, kt_audio **out);

/* One consumer per handle. Blocks for at most timeout_ms (0 polls). READ must be
   answered before the next event. PCM is copied into caller storage of at
   least KT_AUDIO_MAX_PCM floats, and stays valid until the caller reuses it.
   Each generation delivers at most one terminal event. Use off the UI thread. */
KT_API int32_t kt_audio_next(kt_audio *session, int32_t timeout_ms,
                             kt_audio_event *event, float *pcm, int32_t pcm_capacity);

/* Copies input before returning. For BYTES provide 1..event.count bytes.
   Other statuses require zero bytes. Late or duplicate replies return STALE. */
KT_API int32_t kt_audio_supply(kt_audio *session, uint64_t generation, uint64_t request,
                               int32_t status, const uint8_t *bytes, int32_t count);

/* Schedules a seek relative to OPENED source origin. Generation changes
   immediately. The worker reopens the source using absolute reads, seeks with
   preroll, then discards PCM before the target. Discard events whose generation
   predates this value, including results already copied by a concurrent next().
   Successful seek signals completion with OPENED, then the first PCM (or EOF). */
KT_API int32_t kt_audio_seek(kt_audio *session, int64_t position_us, uint64_t *generation);

/* Permanently cancels the session, waking worker I/O and event waiters.
   May race next, supply or seek. The caller must stop all API calls before
   destroy. Destroy cancels, joins the worker and releases the handle. */
KT_API void kt_audio_cancel(kt_audio *session);
KT_API void kt_audio_destroy(kt_audio *session);

/* Synchronous helper for local playback. Borrows the seekable descriptor, never
   changes its position. Pass the entire clip's byte range. The optional cancel
   check runs on the calling thread. Returns EOF on successful completion,
   CANCELED or FAILED otherwise. Only consume the peaks on success. */
KT_API int32_t kt_audio_waveform(int fd, int64_t offset, int64_t length,
                                int32_t format, float *peaks, int32_t bins,
                                int (*canceled)(void *), void *context);

#ifdef __cplusplus
}
#endif

#endif
