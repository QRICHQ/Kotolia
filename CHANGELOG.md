# Kotolia 更新日志

## [Unreleased]

## [0.1.1] - 2026-12-16

### 关于 Kotolia 与版本检查

- 在「设置 → 关于 Kotolia」查看当前版本、访问 GitHub 项目主页或手动检查更新。
- 只提示适用于当前平台的正式版。启动时不检查，发现新版后可前往 GitHub 查看发布说明，不会自动下载或安装。

### 安装与升级

- **Android 7.0+ · arm64-v8a** 请下载 `Kotolia-v0.1.1-arm64-v8a.apk`。从 0.1.0 正式版升级时，直接覆盖安装即可。
- **iOS / iPadOS 16.4+** 构建成功后，`Kotolia-v0.1.1-unsigned.ipa` 和对应的 `.sha256` 文件会补充到本页。IPA 安装前需自行签名。
- `SHA256SUMS` 包含 Android 附件校验值，`Kotolia-v0.1.1-relink.tar.gz` 提供 FFmpeg 源码、Android 重新链接材料和许可声明。

**English** — Open Settings → About Kotolia to check for stable updates manually. Android users can install the APK over the previous official release. The unsigned iOS IPA will appear here after its build succeeds. Sign it before installation.

**日本語** — 「設定 → Kotolia について」から正式版の更新を手動で確認できます。Android の旧正式版には APK を上書きインストールできます。iOS 用 IPA はビルド成功後に追加されます。インストール前にご自身で署名してください。

## [0.1.0] - 2026-12-16

### Kotolia 首个公开版本

**Android 7.0 及以上的 64 位 ARM 手机，请下载 `Kotolia-v0.1.0-arm64-v8a.apk`。**

- 本地视频可离线听写、翻译和显示双语字幕。首次使用请在「设置 → 模型与服务」按需下载模型。
- 在内置浏览器中发现视频和字幕资源，支持在兼容的网页上边看边生成字幕。
- 在媒体库中管理剧集、封面和播放进度，逐句校对、重译并导出字幕。

使用调试版的用户请先备份重要数据。正式版签名与调试版不同，无法直接覆盖同包名的调试版。卸载应用会删除其私有数据。

**Android 7.0+ · arm64-v8a** — Download the APK below. Models are downloaded separately. Back up your data before switching from a debug build.

**Android 7.0 以上・arm64-v8a** — 下の APK をダウンロードしてください。モデルはアプリ内で取得できます。デバッグ版から移行する前にデータをバックアップしてください。

`SHA256SUMS` 提供文件校验值，`relink.tar.gz` 包含 FFmpeg 源码、重新链接材料和许可声明。iOS 用户可按 README 从源码构建。
