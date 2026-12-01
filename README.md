# 网站TV伴侣 · WebTV Companion

> 为电视遥控器和家庭大屏而生的安卓浏览器。基于 [TV Bro](https://github.com/truefedex/tv-bro) 深度定制，保留成熟稳定的浏览内核，重做首页、播放和遥控器交互。

[![Build](https://github.com/chgy188/WebvideoOnTV/actions/workflows/build-release.yml/badge.svg)](https://github.com/chgy188/WebvideoOnTV/actions/workflows/build-release.yml)
[![Release](https://img.shields.io/github/v/release/chgy188/WebvideoOnTV)](https://github.com/chgy188/WebvideoOnTV/releases/latest)
![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84)

**中文** | [English](#english)

## 界面预览

<p align="center">
  <img src="docs/screenshots/home.png" width="49%" alt="首页卡片墙">
  <img src="docs/screenshots/browse.png" width="49%" alt="浏览网页">
</p>
<p align="center">
  <img src="docs/screenshots/player-panel.png" width="49%" alt="播放器与返回键快捷面板">
  <img src="docs/screenshots/settings.png" width="49%" alt="设置界面">
</p>
<p align="center">
  <img src="docs/screenshots/error-dialog.png" width="62%" alt="网页打不开时的错误提示">
</p>

## 为什么选择网站TV伴侣

- **遥控器真的能用**：方向键移动焦点，虚拟光标指哪点哪，不用外接鼠标。
- **打开视频少按键**：页面只有一路可播流时自动进入内置播放器；有多路时自动弹出播放器面板，不再让用户按返回键一层层找。
- **内置 ExoPlayer**：网页里的 MP4、HLS（m3u8）、DASH（mpd）可以直接播，不依赖网站自带播放器。
- **首页像电视桌面**：大图标卡片、彩色渐变背景，常用网站一屏直达。
- **轻量**：WebView 通用包约 4 MB，老电视、电视盒子也能装。
- **双内核可选**：系统 WebView 版兼容老设备；内置 GeckoView 版适合需要更新网页内核的设备。

## 支持的系统版本

| 安装包 | 最低安卓版本 | 渲染内核 | 说明 |
| --- | --- | --- | --- |
| WebView 通用包 | **Android 7.0（API 24）** | 系统 WebView | 体积小，兼容性最好，推荐大多数电视和手机使用 |
| Gecko 版 | **Android 8.0（API 26）** | 内置 GeckoView | 不依赖系统 WebView，按 arm64-v8a / armeabi-v7a / x86_64 分包 |

> 电视系统低于 Android 7.0 无法安装。部分厂商深度定制系统即使显示 Android 7 以上，也可能限制第三方 APK 安装，请确认已允许“未知来源应用”。

## 主要功能

### 电视与遥控器

- 完整方向键焦点导航，适配常见电视遥控器键值。
- 虚拟光标：光标模式与直接导航模式随时切换，长按 OK 打开光标菜单。
- 返回键快捷面板：主页、页面返回、播放器、加到首页，一屏完成常用操作。
- 页面缩放、翻页键、鼠标/手柄摇杆导航，支持台式机、平板、手机三种网页视图。
- 自动隐藏地址栏，浏览时把屏幕完整留给网页。

### 视频播放

- 自动识别页面中的视频文件、HLS 和 DASH 流。
- 单路视频自动切内置 ExoPlayer；多路视频自动弹播放器选择面板，焦点直接落在“播放器”。
- 内置播放器支持暂停/继续、快进快退、进度条、画质切换、音轨切换、字幕、倍速、循环播放和画中画（设备支持时）。
- 可从网页播放器无缝切到内置播放器，也能把视频交给 MX Player 等外部播放器。
- 返回上一页时清理旧页面的码流列表，避免把上一页的视频带到新页面。

### 浏览与效率

- 多标签页、书签、历史记录、下载管理。
- 语音搜索、页内查找、地址补全与搜索建议。
- 自定义搜索引擎、User-Agent、主页和首页卡片。
- HTTP / SOCKS5 代理，支持需要代理的网络环境。
- 网站加载提示、加载失败弹框；错误信息直接显示，不再停留在 WebView 的错误页。

### 隐私与家庭

- 无痕模式，退出后清理本次会话数据。
- 儿童模式：独立数据库与浏览数据，PIN 保护，可按分类过滤网站，也可只允许白名单站点。
- 广告拦截：内置过滤引擎，可按站点单独开关。
- 清除指定网站数据，不影响其他站点。

### 界面

- 电视 UI 与手机 UI 自动适配，也可在设置中强制切换。
- 全中文界面，统一的手机/TV 启动图标。
- 首页卡片墙，常用站点大图标直达，支持增删。

## 下载与安装

前往 [Releases](https://github.com/chgy188/WebvideoOnTV/releases/latest) 下载：

- 大多数设备：`WebTV-...-WebView-universal.apk`
- 新电视盒子/ arm64 设备：`WebTV-...-Gecko-arm64-v8a.apk`
- 老 32 位设备：`WebTV-...-Gecko-armeabi-v7a.apk`

ADB 安装：

```bash
adb install -r WebTV-*-WebView-universal.apk
```

也可以在电视上直接用文件管理器打开 APK 安装。覆盖安装不会清除书签和历史；从其他签名的旧版本升级时需要先卸载。

## 从源码构建

环境要求：JDK 21、Android SDK（compileSdk 37）。

```bash
# WebView 通用版
./gradlew assembleGenericGeckoExcludedRelease

# Gecko 版
./gradlew assembleGenericGeckoIncludedRelease

# 按 ABI 拆分 Gecko 包
./gradlew assembleGenericGeckoIncludedRelease -PenableAbiSplits
```

Windows 使用 `gradlew.bat`。推送 `master` 后，GitHub Actions 会自动读取 `versionName` / `versionCode`，构建 WebView 通用包和 Gecko 三个 ABI 包并发布 Release。

## 与 TV Bro 的关系

本项目基于 [truefedex/tv-bro](https://github.com/truefedex/tv-bro) 的浏览器核心与 WebView/GeckoView 双引擎架构，保留了标签页、书签、历史、下载、代理、站点设置等基础能力；首页、图标、中文界面、播放器自动识别、返回键面板、错误提示等为本项目定制。

原项目及本项目的许可证见 [LICENSE.md](LICENSE.md)。

---

<a id="english"></a>

# WebTV Companion

> An Android browser built for TV remotes and big screens. Based on [TV Bro](https://github.com/truefedex/tv-bro), with a redesigned home screen, video playback and remote-first interaction on top of its proven browsing core.

**English** | [中文](#网站tv伴侣--webtv-companion)

## Screenshots

The gallery above shows the home card wall, web browsing, the player shortcut panel and settings. The last screenshot shows the in-app error dialog used when a site cannot be opened.

## Why WebTV Companion

- **A remote that actually works**: D-pad focus navigation and a virtual cursor you can point and click without a mouse.
- **Fewer key presses for videos**: a single detected stream opens in the built-in player automatically; multiple streams open the player panel instead of making you walk back through menus.
- **Built-in ExoPlayer**: play MP4, HLS (m3u8) and DASH (mpd) streams directly, without relying on the site's own player.
- **A TV-style home screen**: large shortcut cards and a colorful gradient background for one-screen access to favourite sites.
- **Lightweight**: the universal WebView build is about 4 MB and runs on older TVs and TV boxes.
- **Two engines**: the system WebView build for maximum compatibility, or a bundled GeckoView build for devices that need a newer engine.

## Android requirements

| Build | Minimum Android | Engine | Notes |
| --- | --- | --- | --- |
| WebView universal | **Android 7.0 (API 24)** | System WebView | Smallest download, best compatibility; recommended for most TVs and phones |
| Gecko | **Android 8.0 (API 26)** | Bundled GeckoView | Independent of the system WebView; separate arm64-v8a, armeabi-v7a and x86_64 APKs |

> Devices below Android 7.0 cannot install the app. Some vendor ROMs also block sideloaded APKs even on newer Android versions; enable installation from unknown sources first.

## Features

### TV and remote control

- Full D-pad focus navigation tuned for common TV remote key codes.
- Virtual cursor with cursor/direct-navigation modes and a long-press OK cursor menu.
- Back-key shortcut panel: home, page back, player and add-to-home in one place.
- Page zoom, page-up/page-down keys, mouse and gamepad stick navigation, plus desktop/tablet/mobile site views.
- The address bar hides itself so the page gets the whole screen.

### Video playback

- Detects video files, HLS and DASH streams on the page.
- One stream → opens the built-in ExoPlayer automatically. Multiple streams → opens the player chooser with focus already on “Player”.
- The built-in player supports play/pause, seek, progress, quality, audio track, subtitles, playback speed, repeat and picture-in-picture where available.
- Switch from the site's player to the built-in player, or hand a video to MX Player and other external players.
- Clears the previous page's stream list when going back, so old streams do not leak into the next page.

### Browsing

- Multiple tabs, bookmarks, history and a download manager.
- Voice search, find in page, address completion and search suggestions.
- Custom search engine, User-Agent, home page and home shortcuts.
- HTTP and SOCKS5 proxy support.
- Page loading indicator and an in-app error dialog instead of a raw WebView error page.

### Privacy and family use

- Incognito mode with session data cleanup.
- Kids profile with a separate database and browsing data, PIN protection, category filters and an allow-only mode.
- Built-in ad blocking, switchable per site.
- Clear data for one site without touching the others.

### Interface

- Automatic TV/phone UI selection, with a manual override in settings.
- Chinese-first interface and one consistent launcher icon on phones and TVs.
- Home card wall with large icons, add/edit support.

## Download and install

Get the latest APK from [Releases](https://github.com/chgy188/WebvideoOnTV/releases/latest):

- Most devices: `WebTV-...-WebView-universal.apk`
- Modern arm64 TV boxes: `WebTV-...-Gecko-arm64-v8a.apk`
- Older 32-bit devices: `WebTV-...-Gecko-armeabi-v7a.apk`

```bash
adb install -r WebTV-*-WebView-universal.apk
```

You can also open the APK with a file manager on the TV. Upgrading in place keeps bookmarks and history; switching from a build signed with a different key requires uninstalling the old app first.

## Build from source

Requirements: JDK 21 and Android SDK (compileSdk 37).

```bash
# Universal WebView build
./gradlew assembleGenericGeckoExcludedRelease

# Gecko build
./gradlew assembleGenericGeckoIncludedRelease

# Per-ABI Gecko APKs
./gradlew assembleGenericGeckoIncludedRelease -PenableAbiSplits
```

On Windows use `gradlew.bat`. Pushing to `master` makes GitHub Actions read `versionName` / `versionCode`, build the universal WebView APK and three Gecko ABI APKs, and publish a GitHub Release.

## Relationship to TV Bro

This project builds on the browser core and WebView/GeckoView architecture of [truefedex/tv-bro](https://github.com/truefedex/tv-bro), keeping tabs, bookmarks, history, downloads, proxy and per-site settings. The home screen, launcher icon, Chinese UI, automatic video detection, back-key panel and error dialog are customisations of this project.

See [LICENSE.md](LICENSE.md) for the original and project licenses.

