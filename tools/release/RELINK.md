# Kotolia Android arm64 native link inputs

This archive includes the FFmpeg source used in this release, its configuration
in `build.sh`, static libraries, JNI object, export map and notices. FFmpeg is
statically linked under LGPL 2.1 or later. See `licenses/COPYING.LGPLv2.1`.

On macOS or Linux, install Android NDK 28.2.13676358 and set `ANDROID_NDK_HOME`.
Extract this archive into an empty directory. To use a modified FFmpeg, rebuild
its four archives with the Android arm64 configuration in the supplied build
script and replace them here. Run `bash relink.sh /path/to/Kotolia.apk` from
this directory using the APK from the same release. The script extracts the
other shared libraries and links a new `libkotolia_audio_jni.so`.

To package your replacement, check out the matching source tag, run
`native/scripts/build.sh android-arm64-v8a`, and copy the new shared library to
`native/build/jniLibs/arm64-v8a/`. In `android/`, run
`./gradlew :app:assembleRelease -x :app:buildAudio_arm64-v8a` and sign the
unsigned APK with your own key. Use a separate installation for testing.
