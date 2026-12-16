# 参与 Kotolia 开发

欢迎提交问题、改进翻译或贡献代码。构建环境和平台要求见 [简体中文](README.md)、[English](README.en.md)、[日本語](README.ja.md)。

[报告问题](#report) · [选择改动入口](#start) · [环境准备](#setup) · [验证改动](#checks) · [提交前](#submit) · [English](#english) · [日本語](#japanese)

<a id="report"></a>

## 报告问题

先搜索已有问题。如果现象相同，可以在原讨论下补充复现条件。新建问题时可复制下面的模板，删掉不适用的行。

```text
应用版本或提交号
设备与系统版本
复现步骤
预期结果
实际结果与出现频率
网页视频　点播或直播、是否已开始播放、资源列表显示了什么
字幕来源　内封轨、网页字幕、导入文件或语音识别
翻译设置　视频语言、目标语言、本地或云端模型
```

例如，反馈「视频播放后仍找不到字幕」时，请区分网页的 CC 能否显示原文、「网页视频」列表里有没有字幕链接，以及手动生成是否成功。这三步能帮助定位问题发生在网页、资源检测还是语音识别。

分享日志或截图前，请移除个人信息、视频标题、字幕正文、访问令牌、带签名的网址和本机路径。请勿上传私人视频、数据库、声纹或模型权重。报告可能影响用户安全的问题时，请先私下联系维护者。

<a id="start"></a>

## 从哪里开始改

| 想改什么 | 先看哪里 | 怎样验证 |
| --- | --- | --- |
| 网页视频和字幕识别 | [共享检测脚本](native/resources/web/media.js)、[站点脚本示例](native/resources/web/example.js) | `node native/tests/web_media.cjs` |
| 网页播放器控件 | [原位播放器](native/resources/web/inline.js) | `node native/tests/web_inline.cjs`，再检查两端实际网页 |
| 用户脚本匹配和权限 | [用户脚本运行逻辑](native/resources/web/userscripts.js) | `node native/tests/userscripts.cjs` |
| 字幕生成和翻译 | [Android 字幕模块](android/app/src/main/kotlin/com/siulyn/kotolia/subtitles/)、[iOS 字幕模块](ios/Kotolia/Subtitles/)、[共享字幕逻辑](native/src/subtitles/) | 在两端检查切换版本、停止和续跑，核心改动另跑 `make test-core` |
| 界面文案 | [Android 语言资源](android/app/src/main/res/)、[iOS 界面文案](ios/Kotolia/Localizable.xcstrings)、[iOS 核心提示](ios/Kotolia/CoreMessages.xcstrings) | `python3 native/tests/localization.py`，再检查实际显示 |

<details>
<summary>第一次贡献示例 · 让资源列表识别延迟加载的视频</summary>

1. 在 [web_media.cjs](native/tests/web_media.cjs) 里用虚构的域名和相对路径模拟页面。先让播放器没有视频地址，再模拟点击播放后出现地址的情况。
2. 分别断言播放前后的候选链接、当前视频和重复项数量。先运行测试，确认它能复现问题。
3. 如果只有特定站点使用这个属性，先试用站点脚本的 `detectVideos(api)`，保留 `api.defaults`。多站点通用的规则可放在 `media.js`。
4. 运行 `make test-web`，检查多播放器、切换视频和受保护内容仍按预期处理。不要把真实网页、Cookie 或带签名的链接放进测试。

</details>

<a id="setup"></a>

## 准备开发环境

从最新的 `main` 创建工作分支。浏览器测试使用 Node.js 22 和 npm，无需安装移动端 SDK。从仓库根目录运行以下命令。

```sh
npm ci --ignore-scripts
npm run install-browser
make check
```

首次安装会下载锁文件指定的 Playwright 及匹配的无头 Chromium。在 Linux 上缺少系统库时，可运行 `npm run install-browser -- --with-deps`。已有兼容的 Chromium 时，可用 `CHROMIUM_BIN` 指定可执行文件路径。升级 Playwright 时请同时提交 `package.json` 与 `package-lock.json`，重新安装浏览器并验证三组测试。

<a id="checks"></a>

## 选择检查范围

| 命令 | 覆盖内容 |
| --- | --- |
| `make format-check` | 只读检查 Git 跟踪的项目源码与文档，检查 UTF-8、换行、行尾空格和制表符缩进 |
| `make format` | 就地规范换行、文件末尾换行和行尾空白。请检查差异，手动处理缩进和多行文本 |
| `make test-web` | 用户脚本、资源发现、网页原位播放与控件。使用合成页面 |
| `make check` | 格式检查、浏览器测试、发布说明提取测试、Android 与 iOS 三语资源校验 |
| `make test-core` | Linux 或 macOS 主机上的共享核心、迁移、字幕、HLS、翻译与诊断回归，需要支持 libx264 和 libopus 的 FFmpeg |
| `make test-ios-unit` | 在一个 iPhone 17 模拟器上串行运行 `KotoliaTests`，需要 Xcode 27.1+ 和 XcodeGen |
| `make test` | 依次运行 `make check` 和 `make test-core` |

在 Ubuntu 24.04 上可用以下命令验证核心，无需 Android SDK 或 Xcode。

```sh
sudo apt-get install build-essential cmake curl ca-certificates ffmpeg python3 zlib1g-dev libdigest-sha-perl
make test-core
```

改动 Android 时，在 `android/` 运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`。改动 iOS 时，运行 `make ios-simulator`，打开生成的工程并在 Xcode 中运行 KotoliaTests。修改共享核心时请验证两个客户端。界面修改还应在对应设备或模拟器上检查浅色、深色、窄屏与宽屏布局。

## 代码约定

- 按 [AGENTS.md](AGENTS.md) 的模块边界放置文件。平台负责授权、网络、播放与生命周期，跨端数据规则放在 [共享核心](native/src/)。
- 遵循 [.editorconfig](.editorconfig)。标识符、注释和内部错误使用英文。新增界面提示需覆盖简体中文、英语、日语，并保留用户输入的原文。
- 跨端错误通过稳定的 `errorCode` 分支。请为错误提供本地化提示，避免向用户直接展示系统异常或数据库报错。
- 修改主库结构时，在[迁移列表](native/src/database/migrations.cpp)末尾追加步骤。保留已发布的历史版本，补充[旧库升级、回滚和重试测试](native/tests/database_migrations.cpp)。
- 涉及模型时更新[模型清单](native/resources/MODELS_MANIFEST.json)，核对来源、版本、许可和哈希。新增网络请求时说明发送哪些数据，以及用户如何控制。

<a id="submit"></a>

## 提交前

1. 让一次提交聚焦一个问题。运行 `git diff --check` 和相应测试，再用 `git diff --cached` 检查暂存区中没有生成文件或私人数据。
2. 在拉取请求里说明改动目的、用户可见变化、验证结果和未测试范围。界面变化可附使用合成内容的截图。
3. 普通推送、新建或更新 PR 都不会启动测试。面向 `main` 的非草稿 PR 由仓库管理员或维护者（`admin` 或 `maintain`）批准后，仅对获批的提交运行版本校验和 `make check`。追加提交需要重新批准。其他评审可能在 Actions 中留下跳过的记录。

## 手动检查与缓存

在 GitHub 的 **Actions → Checks → Run workflow** 选择范围。默认是 `quick`，所有选项都包含轻量检查。云端各组检查独立并行，本地仍按顺序运行。

| 选项 | 额外执行内容 |
| --- | --- |
| `quick` | 无 |
| `android` | Android JVM 单元测试 |
| `core` | Ubuntu 24.04 共享核心回归 |
| `ios` | iPhone 17 模拟器单元测试 |
| `full` | 并行执行 Android JVM、Linux 共享核心和 iOS 单元测试。发版也会运行全部四组检查 |
| `warm-cache` | 仅限 `main`。在完整检查基础上构建 Android arm64 和 iOS 真机原生库，供后续发布复用，不签名或发布 |

如果准备连续发版或刚更新 NDK、FFmpeg 等依赖，可在 `main` 手动运行一次 `warm-cache`。不需要定时预热。检查可复用 npm、Gradle 依赖和 Gradle 构建缓存。原生构建按平台、架构、工具链及构建脚本隔离，复用依赖下载、FFmpeg 编译结果和 ccache 编译对象。标签构建只读取 Gradle 和原生缓存，未命中会重新构建。PR 不使用这些缓存。签名任务不使用构建缓存，密钥和 APK 不写入缓存。

iOS 模拟器与真机共用下载的依赖，分别缓存 FFmpeg 和 C/C++ 编译结果。Android 和 iOS 原生 UI 测试只在本地按需运行，GitHub Actions 不提供 UI 测试入口。请在 PR 中单独说明界面验证与真机运行结果。

<a id="english"></a>

## English

Start a branch from `main`. Follow [AGENTS.md](AGENTS.md), run the setup commands above, then use `make check` for formatting, browser tests and localization. On Linux or macOS, `make test` also exercises the shared core. PR checks run only for the current commit after maintainer approval. Full checks run manually or on release. Include reproduction steps, platform test results and any untested areas in your pull request. Keep private media, credentials and personal data out of reports.

<a id="japanese"></a>

## 日本語

`main` から作業ブランチを作成し、[AGENTS.md](AGENTS.md) の規約に従ってください。上記の準備後、`make check` で書式、ブラウザ、翻訳リソースを確認できます。Linux または macOS では `make test` で共通コアも検証できます。PR の軽量チェックは管理者またはメンテナーが承認したコミットに対してのみ行います。全体のテストは手動実行時とリリース時に行います。プルリクエストには再現手順、各端末での確認結果、未検証の項目を記載し、個人情報や認証情報を含めないでください。

## Android 和 iOS 版本发布

1. 开发时将用户可见的变化记在 [CHANGELOG.md](CHANGELOG.md) 的 `## [Unreleased]` 下。用三级标题区分新增、修复和升级注意事项。
2. 发版前在 `Unreleased` 下方插入版本标题，例如 `## [0.1.0] - 2026-12-16`。将本次内容放在这个标题下，保留顶部的 `Unreleased` 供下次使用。将完整版本写入 [VERSION.txt](VERSION.txt)，不含 `v`，例如 `0.2.0-rc.1`。Android 直接读取该值，iOS 将它打包为显示版本，[MARKETING_VERSION](ios/project.yml) 只填数字部分 `0.2.0`。每次发版（包括 RC 转正式版）都要同步递增 [versionCode](android/app/build.gradle.kts) 和 `CURRENT_PROJECT_VERSION`。
3. 在仓库根目录运行以下命令，校验版本并预览 GitHub Release 正文。将示例标签替换为实际版本，确认内容后再合入 `main` 并推送对应标签。

```sh
python3 tools/release/version.py v0.1.0
python3 tools/release/changelog.py v0.1.0
```

发布正文只取对应版本标题之后、下一个二级标题之前的内容。版本缺失、重复或正文为空时，工作流会在构建前停止。请将安装说明和升级提醒直接写入对应版本，跨页面链接使用完整网址。

支持 `vX.Y.Z` 和带 SemVer 预发布后缀的标签，例如 `v0.2.0-rc.1` 对应 `## [0.2.0-rc.1]`。带后缀的版本自动标记为 GitHub Pre-release，不会成为 Latest。正式版使用独立的无后缀标签和日志条目。暂不接受 `+build` 元数据。

推送对应标签会触发[自动发布](.github/workflows/release.yml)。标签与提交来源通过校验后，以下任务并行执行。

- Linux 运行轻量检查、Android JVM 测试和共享核心回归。三项全部通过后构建 arm64-v8a APK。
- [iOS 工作流](.github/workflows/ios.yml) 在一台 Mac 上先执行 `make test-ios-unit`，通过后在同一个任务内执行 `make ios-device` 和 `bash tools/release/ios.sh vX.Y.Z dist`，校验并打包未签名 IPA。

Android 打包成功后即独立签名，核对包名、证书、架构、版本和原生库，然后创建 GitHub Release，发布 APK、Android 附件校验文件 `SHA256SUMS` 和 [FFmpeg 重新链接材料](native/licenses/RELINK.md)。普通分支推送不会发布。

iOS 构建与 Android 发布都完成后，独立任务向同一个 Release 追加 `Kotolia-<完整标签>-unsigned.ipa` 和同名 `.sha256` 校验文件，不改动 Android 附件。iOS 构建机排队或测试失败不会阻塞 Android 发布。中间产物保留 7 天。可在原发布记录中选择 **Re-run failed jobs** 重试失败任务。已发布的标签不要移动，已有同名附件只有在摘要一致时才会跳过。

签名在 GitHub 的 `android-release` 环境中完成。仅允许版本标签部署，限制创建和修改发布标签的权限。该环境使用 `ANDROID_KEYSTORE_BASE64` 和 `ANDROID_KEYSTORE_PASSWORD`，密钥别名为 `kotolia`。仓库只保存[公开证书指纹](android/release-cert.sha256)。请单独安全备份签名材料，不要将其放进 Git、工作流日志或构建产物。
