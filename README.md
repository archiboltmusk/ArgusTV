# ArgusTV

Standalone native **Kotlin + Jetpack Compose for TV + Media3 ExoPlayer** app engineered for low-RAM, 32-bit Android TV projectors like the **Portronics Beem 470** (`armeabi-v7a`, `938 MB` RAM, Android 11) — zero Mac dependency required.

## Design Choices
- **32-bit `armeabi-v7a` only** (`minSdk 24`, `targetSdk 35`) for fast, tiny APKs.
- **`android:largeHeap="true"`** and a **24 MB hard Coil RAM cap** so 1080p playback buffers never starve.
- **Zero WebView / Tauri / JS runtime** — instant cold start and smooth D-pad focus navigation.
- **Local `DataStore` Continue Watching** + **Media3 ExoPlayer** with auto-resume, ±10s D-pad seek, and high-contrast room-readable subtitles.
- **Family-safe Apps row** pinning `Nuvio`, `VLC`, `SmartTube/YouTube`, `Aerial Views`, and `Settings` first.

## Build via GitHub Actions (No local Gradle needed)
Push this folder to a new GitHub repo (e.g., `archiboltmusk/ArgusTV`). `.github/workflows/build-apk.yml` automatically builds and uploads `ArgusTV-armeabi-v7a.apk`.

## Sideload to Beem 470
```bash
~/Documents/ProjectorTools/platform-tools/adb connect 192.168.1.10:5555
~/Documents/ProjectorTools/platform-tools/adb -s 192.168.1.10:5555 install -r ArgusTV-armeabi-v7a.apk
```
