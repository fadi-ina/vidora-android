# Vidora — video & music downloader for Android

An original Android app with SnapTube-style features. You can search videos,
paste or share a link, or browse a site, then save the video as **MP4** at
your chosen quality, or as **MP3** audio.

| Home | Search results | Download options | Downloads | Settings |
|---|---|---|---|---|
| ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_home.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_searchResults.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_downloadOptions.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_downloads.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_settings.png) |

(Screenshots are rendered on the JVM with sample data, so thumbnails show as grey boxes.)

## Download
Get the APK from the [`apk/`](apk/) folder:
- [`Vidora-1.0.0-arm64-v8a.apk`](apk/Vidora-1.0.0-arm64-v8a.apk) for almost every phone made since 2017.
- [`Vidora-1.0.0-armeabi-v7a.apk`](apk/Vidora-1.0.0-armeabi-v7a.apk) for older phones.

On GitHub, open the file and tap **Download raw file**. Then open the APK on
the phone and allow "Install unknown apps" when asked.

## Features
- **Search**: searches YouTube in the app, with thumbnails, duration, channel and views.
- **Paste a link** from YouTube, Facebook, Instagram, TikTok, X, Vimeo,
  Dailymotion, SoundCloud and 1,000+ other sites (anything yt-dlp supports).
- **Share to Vidora**: in any app, tap *Share → Vidora* and the download sheet opens.
- **In-app browser**: shortcut tiles for the main sites, with a floating
  **Download** button for the page you are on.
- **MP4** in every quality the source offers (4K/2K/1080p/720p/…), with size estimates.
- **MP3** at 320 / 192 / 128 kbps, converted on the phone with FFmpeg.
- **Downloads list**:
  - Live progress and time left, with a notification while downloading.
  - Two downloads run at once; the rest wait their turn.
  - Cancel, retry, play, share and delete; filter by Videos or Music.
- Files are saved to **Movies/Vidora** (MP4) and **Music/Vidora** (MP3), so
  they appear in the Gallery and in music players. No storage permission is
  needed on Android 10 and later.
- The download engine **updates itself** every 2 days, and from Settings on demand.
- Light and dark theme.

## How it works
| Layer | Files |
|---|---|
| Engine: yt-dlp + Python + FFmpeg + QuickJS, bundled by [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) 0.18.1 | `engine/Engine.kt`, `engine/Commands.kt`, `engine/Parsers.kt` |
| Download queue: a foreground service, with the list kept in a JSON file | `data/DownloadService.kt`, `data/DownloadRepository.kt`, `data/DownloadTask.kt` |
| Saving to the phone's public Movies and Music folders | `data/MediaSaver.kt` |
| UI: Jetpack Compose and Material 3 | `MainActivity.kt`, `MainViewModel.kt`, `ui/*` |

The yt-dlp commands are in `engine/Commands.kt`. They were checked against
real YouTube downloads with desktop yt-dlp:
- **MP4** uses the format string `bv*[height<=H][ext=mp4]+ba[ext=m4a]/…` with `--merge-output-format mp4`.
- **MP3** uses `-x --audio-format mp3 --audio-quality 192K`.

## Build
Requirements: JDK 17+ and an Android SDK with platform 35 (and platform 34
for the screenshot tests).
```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleRelease            # APKs in app/build/outputs/apk/release/
./gradlew testReleaseUnitTest        # logic tests (real yt-dlp JSON fixtures)
./gradlew verifyPaparazziDebug       # screenshot tests
```
The build makes one APK per CPU type (about 60–70 MB each, because Python and
FFmpeg are bundled):
- `arm64-v8a` for almost every phone made since 2017.
- `armeabi-v7a` for older phones.
- `x86_64` for emulators.

The release build is signed with the **debug key** so it installs directly
for testing. Use your own key before you publish it.

## Limits
- Video sites change often. If downloads from a site start failing, use
  **Settings → Update engine now**.
- Private, members-only, age-restricted and DRM-protected videos (for example
  Netflix or Spotify) cannot be downloaded.
- Live streams can be saved only after they end.
- Apps like this are not allowed on Google Play. Install the APK directly
  ("Install unknown apps").

## Use responsibly
Download only content you own, content that is free to share, or content you
have permission to save. Some sites forbid downloading in their terms of
service. Vidora is not affiliated with SnapTube or with any of the sites it
supports.
