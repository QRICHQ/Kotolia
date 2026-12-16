#pragma once
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
// UTF-8 JSON, owned by the caller. Each request opens its own SQLite connection.
char *kt_call(const char *app_support, const char *request);
// The caller retains the readable descriptor until this synchronous call returns.
char *kt_call_media(const char *app_support, const char *request, int fd, int64_t offset, int64_t length);
void kt_free(char *result);
/* Feed online media off the UI thread. 1 accepted, 0 retry, -1 stale. Zero bytes marks EOF. */
int kt_stream_push(const char *session,const unsigned char *bytes,int count);
#ifdef __cplusplus
}
#endif
