# Kotolia Project Agent Rules

These rules apply throughout this repository. See [README.md](README.md) for build and test commands.

## Architecture and file ownership

Android uses Kotlin, Jetpack Compose and Media3. iOS uses Swift, SwiftUI and AVPlayer.
Both clients use the same C++17 core. Keep the clients independently buildable with their native toolchains.

The platform paths below are relative to [the Android package](android/app/src/main/kotlin/com/siulyn/kotolia/)
and [the iOS target](ios/Kotolia/). Shared implementations live in [native/src/](native/src/).

| Responsibility | Android | iOS | Shared C++ |
| --- | --- | --- | --- |
| Entry, navigation and app state | `MainActivity.kt`, `app/` | `App/KotoliaApp.swift`, `App/` | `bridge/work.cpp` owns shared task coordination |
| Reusable UI and formatting | `shared/` | `Shared/` | — |
| Core calls and error handling | `core/CoreClient.kt`, `AudioCore.kt` | `Core/Core.swift`, `Playback/AudioCore.swift` | `bridge/` |
| Media library and file access | `library/` | `Library/` | `media/`, `database/` |
| Browsing, downloads and streaming | `browser/`, `downloads/` | `Browser/`, `Downloads/`, `Core/Network/` | `network/` |
| Player and subtitles | `playback/`, `subtitles/` | `Playback/`, `Subtitles/` | `audio/`, `subtitles/` |
| Model management and settings | `models/`, `settings/` | `Models/`, `Settings/` | `models/`, `inference/` |
| Diagnostics and export | `diagnostics/`, `settings/DiagnosticExport.kt` | `Diagnostics/`, `Settings/DiagnosticExport.swift` | `diagnostics/` |

- Keep each file focused on one responsibility. Split unrelated screens, network transfers,
  persistence and inference into independently testable units. Use cohesion to decide when to split.
- Keep each platform's `LibraryStore` focused on shared UI state, selection and task lifecycles.
  Views render state and send actions. Keep feature workflows out of app entry points and view bodies.
- Platforms own file permissions, networking, OS lifecycle and playback. Share database rules,
  media identity, HLS processing, audio decoding, inference and subtitle versioning in C++.
- Keep command routing in `bridge/dispatch.cpp` and implementation in the owning module.
  Preserve the [C ABI](native/include/kotolia_core.h), UTF-8 JSON contract and caller-owned
  descriptor lifetimes. Android uses [JNI](native/android/jni.cpp). Swift uses the C module.
  Run blocking calls off the UI thread and release returned buffers with `kt_free`.
- Preserve UI behavior, saved preferences, existing databases, subtitle versions and original
  media during refactors. Keep model versions and hashes in [the manifest](native/resources/MODELS_MANIFEST.json).

## State ownership and asynchronous work

- Keep one writable owner for each value. `LibraryStore` exposes state and actions to existing
  views. Use Compose snapshot state on Android and main-actor publication on iOS. Keep frequent
  position samples in `PlaybackClock` and automatic-start decisions in `PlaybackCaptions`.
- Route foreground imports, copies, model setup, recognition and translation through
  `LibraryTasks` and `TaskCoordinator`. Use the task kind, phase and owner for admission and
  cancellation. Labels are display text. Wait for polling, the worker and any global core
  cancellation to finish before admitting a successor. Release ownership even if refresh fails.
- `SubtitleSession` owns the timeline, source tracks and read tokens. Invalidate outstanding
  reads on selection, edits and version changes. A confirmed read supersedes a poll. Preserve
  the difference between a missing `rows` field and an empty array. Keep the same session when
  handing the current web timeline to the native player.
- Capture the session revision before loading tracks. Recheck it before trying another track
  or saving a network result. For manual choices in the player, send the snapshot's
  `selectionGeneration` even when it is zero. Check it inside the core write transaction
  before selecting a cached version or inserting a new one. Support callers that omit it.
- Keep wire conversions in `CaptionContracts`. `OnlineCaptions` connects the job to
  `CaptionSource` through `CaptionInput`. `CaptionRecovery` checks retry and resume conditions.
  `CaptionWorker` owns each reader and producer. Give each attempt a fresh session token.
  A seek interrupts only that attempt. A cache hit can finish before the stream opens.
- When preparing local files, read fresh size and modification time off the UI thread.
  Reusing a Swift URL can also reuse cached attributes. Test a same-size timestamp change
  and a size change at the same timestamp. Preserve the existing platform validator units.
- Keep window choice, prefetch, deferred work and cache completion in
  [the shared scheduler](native/src/subtitles/schedule.cpp). Pass the ordered half-open
  millisecond intervals once, then send completion deltas. Each task owns one
  [schedule handle](native/include/kotolia_schedule.h). Release it on every exit, including
  cancellation. Apply subtitle offsets once. Count recognized time independently of translation.
- When regenerating one side of an existing separated pair, use the saved overlap interval
  and validate the separated signals. Keep the other line, its translation, the surrounding
  speech and the previous version intact. Single-speaker portions may flank the pair.
- `DownloadManager` owns background saves and the disposable preview. Preserve promoted saves
  when playback closes. Keep transport orchestration in `VideoTransfers` and per-video state
  in `PlaybackDownload`. Preserve playback request slots during queue changes.
- `ModelManager` tracks download progress and checkpoints. Use Android `AppPreferences` and
  iOS `SubtitlePreferences` for subtitle defaults. Preserve stored keys, explicit empty prompts,
  legacy selections and the recognition settings of unfinished versions.

## English source and multilingual UI

- Use English for identifiers, comments, internal messages, error descriptions, event names and logs.
  Use stable machine-readable codes such as `errorCode` for recovery and branching.
- Display UI text, errors, accessibility labels and system-generated labels in English, Simplified
  Chinese and Japanese. Support the system language and manual selection, with English fallback.
  Keep interface language independent of speech recognition and translation targets.
- Update Android `res/values/`, `values-zh/` and `values-ja/` together, including `strings.xml`
  and `core.xml` as applicable. Use `Localizable.xcstrings` and `CoreMessages.xcstrings` on iOS.
  Keep placeholders and plural forms compatible. Preserve legacy labels needed to read saved data.
- Preserve user text and data whose literal spelling affects behavior. Use actual characters for
  script detection and matching, such as `一`, `ぁ` and `ァ`. Escape ambiguous whitespace when useful.
  Multilingual fixtures and [model prompts](native/resources/translation.json) retain their original
  language. Review translation cache compatibility before changing prompt content.

## Native UI and browser

- Preserve the iOS 27 Liquid Glass design, adaptive light and dark appearances, readable contrast,
  safe areas and folded or wide layouts. Use native SwiftUI controls on iOS and the existing
  Compose theme and components on Android. Provide legible frosted or opaque fallbacks over web views.
- Keep the player frame finite and nonnegative while a pane is smaller than its insets.
  Check the normal geometry in portrait, landscape and both fold directions.
- Use platform pickers, menus and the existing selection components. Route transient messages
  through `LibraryStore.note` and the top overlay. Keep bottom controls clear of snackbars.
- Keep the level-2 browser aligned with iOS 27 Safari Compact. Use an edge-to-edge WebView or
  WKWebView, a detached floating bottom bar and minimization driven by confirmed scrolling.
  Check expansion on upward scroll and preserve browsing state during layout changes.

## Diagnostics and privacy

- Use the platform `Diagnostics` helpers and [shared log writer](native/src/diagnostics/log.cpp).
  Initialize with `diagnosticStart`, submit platform events with `diagnosticEvent` and read a
  chronological snapshot with `diagnosticExport`. Keep logging off the UI thread.
- Record UTC timestamps, severity and English event names. Correlate core operations with
  process-local request numbers. Include duration, outcome, relevant model/backend configuration
  and stable failure codes. Log only failures for high-frequency polling and position updates.
- Allowlist events and fields in the shared writer. Never log raw requests, responses or exceptions,
  URLs, paths, titles, media identifiers, credentials, cookies, subtitle text, prompts or scripts.
  Logging failures must not interrupt playback or change task results.
- Keep at most **5 MiB** in private cache storage across two rotating files of **2.5 MiB** each.
  Support explicit export from Settings as `Kotolia-diagnostics.txt` through the system file picker.
  Include app, OS and device information. Let the user review and share the file. Never auto-upload.

## Verification

- Run checks relevant to the change. `make test` covers host core tests, diagnostics and localization.
  Use `python3 native/tests/diagnostics.py` after building the host CLI for targeted privacy and
  rotation checks, and `python3 native/tests/localization.py` for resource parity.
- Build Android with `make android` or `make android-all` for all supported ABIs and lint.
  Build iOS with `make ios-simulator`. Edit `ios/project.yml` and regenerate the Xcode project.
  Rebuild both clients after shared native changes.
- Verify changed screens, themes and flows on the relevant targets. For export changes, check
  the saved file, ordering and privacy. Report builds, automated checks and device observations
  separately, including anything left unverified.
- On this workstation run only one build or one simulator at a time across both platforms.
  Check `adb devices` and `xcrun simctl list devices booted` before switching. Build with
  simulators shut down. Use one build worker with `KOTOLIA_JOBS=1`,
  Gradle `--max-workers=1 --no-parallel` and Xcode `-jobs 1`.
  Run the built APK on an isolated emulator. For iOS, use
  `build-for-testing` with a generic simulator destination, then `test-without-building` on one
  UDID with parallel testing disabled. Run `native/scripts/test-mobile.sh android` or
  `native/scripts/test-mobile.sh ios` using prebuilt binaries and fixtures. Preserve existing
  devices, libraries and server accounts.
- For iOS UI comparisons, pair screenshots by test identifier and attachment name. Both
  players use the same zoom screenshot names. Match the language, theme and model selection
  as well as the media fixture. Each `-viewingTest` launch gets a fresh library. Standard
  preferences can persist across launches.
  Keep each build in its own products directory. When reusing a UI runner, resolve both
  `UITargetAppPath` and `DependentProductPaths` against that directory. Compare the installed
  app binary with the intended build during the run, including the debug dylib when present.
  For compact layouts, scroll offscreen controls into view and check the selected value
  after a tap. When diagnosing a missed tap, sort XCTest events by timestamp within that
  test, match them to logged actions and account for rotation. Verify cropped landscape
  attachments against a full simulator screenshot.
- Test browser history with two local pages. Record whether WebKit completed the edge
  gesture and verify the tab stayed open. From the second page check that the toolbar
  goes back one page. From the first page check a single swipe from one point inside
  the left edge returns to the browser home. Report a cancelled history gesture separately.
- Exercise the [shared scheduling cases](native/tests/contracts/caption-scheduling.json)
  in Android JVM tests, iOS unit tests and native audio tests. For subtitle changes check a
  seek, pause and resume, late reads, cached windows, partial translations and version reuse.
  Compare fixed media, models, settings and devices against the baseline. Report sample counts,
  timing and memory separately for scheduler measurements, inference and app startup.
- For single-line regeneration, use the host CLI and
  [the real overlap test](native/tests/regenerate.py) with an installed model directory and
  the Station-EN-JA fixture. Check each speaker independently, including the selected language,
  the untouched translation and the original offset. These optional fixtures are local.
- When changing track selection, switch from text to a picture track and back to a second
  language. Reopen the original track and check its version and cues. Use playable media to
  verify seeking and highlighting separately if the system player cannot decode a container.
  Run [text track tests](native/tests/text_tracks.py) against the rebuilt host CLI. Include a
  delayed choice after switching away and back, for both cached and new tracks.
- For HLS changes, exercise the [merge tests](native/tests/check.py) and reopen a saved
  stream with the source offline. Compare the first audio and video timestamps, relative
  track delay, player duration and selected subtitle version against the online timeline.
  For live events, test startup before EOF, a growing playlist with a finite page duration,
  and new segments delivered together with ENDLIST. A fresh replay should use VOD windows.
- During large refactors, make descriptive local commits at tested milestones. Keep unrelated
  changes, generated test data and personal device settings out of those commits.
