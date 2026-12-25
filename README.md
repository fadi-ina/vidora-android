# Vidora — video & music downloader for Android

Search videos, paste or share a link, or browse a site — then save the video as **MP4** in the quality you want,
or as **MP3** / original audio. No ads, no account, no tracking. English and Arabic.

**Website: https://fadi-ina.github.io/vidora-android/** — also at https://vidora-app.pages.dev/
(install steps, what's new, virus-scan results and file fingerprints).

## Download
- [`Vidora-1.13.0-arm64-v8a.apk`](apk/Vidora-1.13.0-arm64-v8a.apk) — almost every phone made since 2017.
- [`Vidora-1.13.0-armeabi-v7a.apk`](apk/Vidora-1.13.0-armeabi-v7a.apk) — older phones.

On GitHub, open the file and tap **Download raw file**. Open it on the phone; the first time, Android asks you to
allow installs from this source. If Play Protect warns about an unknown app, tap **More details › Install anyway**.
After that, Vidora updates itself from inside the app.

Since 1.12.0 Vidora's package name is `dev.pages.vidora_app`. Phones with the earlier Vidora (`com.vidora.app`)
get the update `Vidora-1.11.9` inside the app, which installs the new one and moves your data over.

## Source code
Vidora is free software under the GNU General Public License v3.0 (see [LICENSE](LICENSE)).
The complete source code of each released version is in [`source/`](source/), e.g.
[`vidora-1.13.0-source.zip`](source/vidora-1.13.0-source.zip); the bridge 1.11.9 is built from
[`vidora-1.12.0-source.zip`](source/vidora-1.12.0-source.zip) with `-Plegacy`.
