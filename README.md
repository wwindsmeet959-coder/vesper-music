# Vesper — Liquid Glass Music Player (Web + Native Android)

A dual-source music player crafted in **Liquid Glass** with curved-edge Fresnel refraction, sandblasted frosted glass **Lyrics & Queue** panels, orientation-driven **Vertical / Horizontal** player stages, **JioSaavn + Audius** live catalog merging, **LRCLIB** synced karaoke lyrics, and offline audio storage.

## Features
- **Real Liquid Glass Physics**: Curved prismatic Fresnel rims, zenith top specular highlights, opposite-side bounce reflections, live light-source response (cursor & gyroscope on Web).
- **Highly Frosted Roughed Glass Panels**: Heavy background scattering, procedural sandblasted micro-grain texture, broad GGX diffuse light lobes, and scroll-edge alpha dissolve on both **Lyrics** and **Queue**.
- **Floating Glass Navigation + iOS Morphing Slider**: Tap, drag left ↔ right, magnified soft-glass lens while sliding, and **stand/dwell auto-switch** (`160ms`).
- **Orientation-Driven Full Player** (no manual toggle):
  - **Portrait (Vertical)**: Ghost carousel artwork deck, swipe left/right song switching, live single-line lyric pill, visualizer bars, and 5-button glass dock (`Lyrics` · `EQ` · `Speed` · `Timer` · `Queue`).
  - **Landscape (Horizontal)**: Real Liquid Glass Square with **spinning vinyl disc & animated turntable tonearm** on the left; **4-tab frosted panel** (`Lyrics` · `Controls` · `Queue` · `EQ`) on the right (auto-falls back to Controls when lyrics aren't available).
- **Dual-Source Streaming**: Queries **JioSaavn** and the **Audius Public API** in parallel with smart deduplication, plus **LRCLIB** synced lyrics.
- **Offline Vault**: Import local MP3, M4A, WAV, FLAC, or OGG files (IndexedDB on Web, SAF persisted URIs on Android).
- **Profile & Streaks**: Big artist poster of your #1 most-listened artist, daily streak counter, 7-day listening pulse chart, Top Artists, Mostly Listened Songs, and editable listener name.
- **Launch Splash Animation**: Concentric glass rings, orbiting orbs, animated waveform prism, and tap-to-skip.

## Web App
Requires Node 18+. Zero dependencies.

```bash
node server.mjs
# Open http://localhost:4321
```

## Native Android App (`android/`)
Built with **Kotlin + Jetpack Compose + Media3 ExoPlayer**.
- Open `android/` in Android Studio or build via CLI:
  ```bash
  cd android
  ./gradlew assembleDebug
  ```
- GitHub Actions automatically builds `vesper-music-debug-apk` on every push (`.github/workflows/android-build.yml`).

> Disclaimer: JioSaavn's website endpoint is unofficial and intended for personal/educational use. Audius tracks stream from the public Audius API.
