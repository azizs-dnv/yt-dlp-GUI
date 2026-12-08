# YT Downloader Pro for Android

The Android app is a separate Tauri project. Its Android plugin uses the
`youtubedl-android` library, which bundles the Python runtime and yt-dlp, plus
the companion FFmpeg library. The APK therefore does not require the person
installing it to set up Python, yt-dlp, or FFmpeg separately. The app still
needs an internet connection to fetch media.

The bundled runtime and temporary download files use the app's private data.
Completed media is saved to `Download/YT Downloader Pro` by default. Use
**Choose folder** in the app to select and remember another Android folder.
Android 10 and newer use MediaStore for the default folder and the Storage
Access Framework for a selected folder; older Android versions ask for storage
permission when the first download starts unless a folder was selected.

## Build

Install Node.js, Rust, JDK 17 or newer, and Android SDK command-line tools on
the build computer. Then from this directory run:

```bash
npm install
npm run android:init
npm run android:apk
```

The Android build uses the Android SDK platform/build tools selected by the
Tauri project and the `arm64-v8a` and `x86_64` ABIs. The Gradle build downloads
its build-time dependencies on the build computer. These are not separate
installations required by people who install the resulting APK.

The generated APK is placed in the Android Gradle output directory under
`src-tauri/gen/android/app/build/outputs/apk/`.
`npm run android:apk` creates an unsigned Release APK. To build an APK that
can be installed for testing without a developer keystore, run:

```bash
npm run tauri -- android build --debug --apk --target aarch64 x86_64
```

This creates the debug-signed
`src-tauri/gen/android/app/build/outputs/apk/universal/debug/app-universal-debug.apk`.
For distribution, sign a Release APK with your own private Android signing key;
do not include the keystore in the source tree.

## Included functionality

- Multiple URLs in one queue, with progress and cancellation
- Single-video and playlist modes
- MP4 video, MP3 audio, and quality selection
- Optional proxy and video information preview
- Manual update to the latest stable yt-dlp runtime
- Download history, counters, theme selection, and completion toast

The app's Android plugin uses a GPL-3.0-licensed downloader library. Review its
license and redistribution requirements before publishing APKs. Site support
and access restrictions are determined by the bundled yt-dlp build; use the
app only for content you are authorized to download.
