# Kotolia 更新日志

## [Unreleased]

- Android 和 iOS 新增「设置 → 检查更新」。手动检查时访问 GitHub，确认后打开对应版本的发布页。默认只检查正式版，打开「接收预发布版本」可同时检查 Alpha、Beta 和 RC。
- iOS 16.4 及以上的 iPhone 和 iPad 可使用 `-unsigned.ipa`，安装前需自行签名。
  The iOS IPA is unsigned and requires signing before installation.
  iOS 用 IPA は未署名です。インストール前にご自身で署名してください。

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
