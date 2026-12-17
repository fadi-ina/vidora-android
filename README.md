# Vidora — video & music downloader for Android

An original Android app with SnapTube-style features. You can search videos,
paste or share a link, or browse a site, then save the video as **MP4** at
your chosen quality, or as **MP3** audio.

| Home | Search results | Download options | Downloads | Settings |
|---|---|---|---|---|
| ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_home.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_searchResults.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_downloadOptions.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_downloads.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_settings.png) |

| Copied link | Found on a web page | Instant quality buttons |
|---|---|---|
| ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_homeWithCopiedLink.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_foundOnPage.png) | ![](app/src/test/snapshots/images/com.vidora.app.ui_ScreenshotTest_quickOptions.png) |

(Screenshots are rendered on the JVM with sample data, so thumbnails show as grey boxes.)

## Download
Get the APK from the [`apk/`](apk/) folder:
- [`Vidora-1.6.0-arm64-v8a.apk`](apk/Vidora-1.6.0-arm64-v8a.apk) for almost every phone made since 2017.
- [`Vidora-1.6.0-armeabi-v7a.apk`](apk/Vidora-1.6.0-armeabi-v7a.apk) for older phones.

On GitHub, open the file and tap **Download raw file**. Then open the APK on
the phone and allow "Install unknown apps" when asked. Version 1.6.0 installs
over any earlier version and keeps your downloads.

## Features
- **Search**: searches YouTube in the app, with thumbnails, duration, channel and views.
- **Paste a link** from YouTube, Facebook, Instagram, TikTok, X, Vimeo,
  Dailymotion, SoundCloud and 1,000+ other sites (anything yt-dlp supports).
- **Share to Vidora**: in any app, tap *Share → Vidora* and the download sheet opens.
- **In-app browser**: shortcut tiles for the main sites, with a floating
  **Download** button for the page you are on.
  - **Finds videos on any page**: the browser notes the video files a page
    plays. Before listing them, each one is checked over the network. Only
    real video or audio is shown; web pages (HTML, PHP), files from ad servers,
    clips under 300 KB, short ad clips and duplicate stream parts are dropped.
    Each file is shown and saved under the video's own name (from the page's
    title data), with its size or best quality. The likely main video is
    listed first. Start playing the video, then tap Download.
  - **Uses your sign-in**: if you sign in to a site (Instagram, Facebook, …) in
    the browser, downloads from that site use your sign-in. You can turn this
    off in Settings. YouTube downloads never use account cookies.
  - **Download links**: a download link on a page is checked first. Video
    and audio are added to the Downloads list; anything else is ignored.
  - **Full-screen video**.
- **Ad blocker** (turn it on or off in Settings, or with the shield in the address bar):
  - Blocks about 90,000 ad and tracker sites, using the StevenBlack list
    (MIT licence). **Update list** in Settings downloads the newest version.
  - Hard for pages to notice:
    - A blocked request still gets a normal answer, never an error.
    - The common ad scripts (adsbygoogle, Google Publisher Tag, Google
      Analytics) get small stand-ins that act as if they loaded.
    - Requests to the page's own site are never blocked, and nothing on the
      page is hidden, so anti-adblock "bait" checks pass.
  - Also stops redirect and pop-under ads, and skips video ads in YouTube's
    player in the browser.
  - Some sites will still detect it. Turn it off for those with the shield.
- **Copied links**: when you open Vidora after copying a video link, it offers
  to download it. You can turn this off in Settings.
- **MP4** in every quality the source offers (4K/2K/1080p/720p/…), with size estimates.
  On YouTube, qualities and sizes are read with JavaScript switched off, so
  yt-dlp uses only its clients that need no JavaScript and skips the
  watch-page requests (2.8 s on a desktop test). If that fails, the normal
  mode is used. Search results are also pre-loaded as they scroll into view. Qualities are also **pre-loaded** for the top 3
  search results, for a copied link, and for the video page you are watching
  in the browser, so the sheet usually opens with sizes ready.
  The quality buttons appear **at once**. The exact list and sizes fill in
  while you look, and choosing a quality early gets the best version up to
  that height. Lookups are faster: the engine cache is kept, YouTube is read
  with lighter settings, and a link opened again within 30 minutes is instant.
- **MP3** at 320 / 192 / 128 kbps, converted on the phone with FFmpeg.
- **Fast downloads (many connections)**: on by default, with a switch in Settings.
  - Plain files are fetched over up to 16 connections at once with aria2c,
    and streams (HLS/DASH) 8 pieces at a time.
  - Files found on web pages are split across 8 connections by Vidora's own
    downloader.
  - Sites that allow only one connection still work, and if a
    multi-connection download fails it is retried once over a single
    connection. The Downloads list shows how many connections are in use.
- **Built-in player**: a full seek bar and 10 s back/forward buttons.
  - It **continues where you stopped**, with a "Start over" button, and the
    Downloads list shows how far you got ("stopped at 12:34").
  - It can also open the file in another app.
  - Every downloaded MP4 is rewritten as a normal file with its index at the
    front, not a "fragmented" one. Some websites serve fragmented files that
    players can't skip through.
  - **Fix for older downloads**: the Downloads tab reads a few bytes of each
    saved video. If players can't jump around in it (a fragmented file, the
    index at the end, or a stream saved as .mp4), the video is marked
    "can't skip through" with a **Fix** button. The fix rewrites the file in place. New downloads are
    checked the same way before they are saved.
- **Downloads list**:
  - Live progress and time left, with a notification while downloading.
  - Two downloads run at once; the rest wait their turn.
  - Cancel, retry, play, share and delete; filter by Videos or Music.
  - **Delete removes the file from the phone too**, not just from the list.
    If Android asks for permission (for example after reinstalling), a
    system prompt appears. "Clear list" only tidies the list; files stay.
- Files are saved to **Movies/Vidora** (MP4) and **Music/Vidora** (MP3), so
  they appear in the Gallery and in music players. No storage permission is
  needed on Android 10 and later.
- The download engine **updates itself** every 2 days, and from Settings on demand.
- Light and dark theme.

## How it works
| Layer | Files |
|---|---|
| Engine: yt-dlp + Python + FFmpeg + QuickJS + aria2c, bundled by [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) 0.18.1 | `engine/Engine.kt`, `engine/Commands.kt`, `engine/Parsers.kt` |
| Download queue: a foreground service, with the list kept in a JSON file | `data/DownloadService.kt`, `data/DownloadRepository.kt`, `data/DownloadTask.kt` |
| Saving to the phone's public Movies and Music folders | `data/MediaSaver.kt` |
| Browser: ad blocking, finding and checking videos on a page, sign-in for downloads | `browser/AdRules.kt`, `browser/AdBlocker.kt`, `browser/MediaRules.kt`, `browser/MediaProbe.kt`, `browser/CookieFile.kt`, `data/DirectDownloader.kt` |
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
./gradlew testReleaseUnitTest        # logic tests: engine, ad blocking, page videos, cookies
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
