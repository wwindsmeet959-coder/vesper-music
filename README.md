# Vesper — Liquid Glass Music Player (Android + Windows + Linux + Web)

Vesper is licensed under the GNU GPL, version 3. See [LICENSE](LICENSE).

A triple-source music player crafted in **Liquid Glass** with curved-edge Fresnel refraction, sandblasted frosted glass **Lyrics & Queue** panels, orientation-driven **Vertical / Horizontal** player stages, **JioSaavn + Audius + YMusic Audio** live catalog merging (a song missing from one source still shows from another, and playback falls back to the same song on a working source), **LRCLIB** synced karaoke lyrics, and offline audio storage.

## Features
- **Real Liquid Glass Physics**: Curved prismatic Fresnel rims, zenith top specular highlights, opposite-side bounce reflections, live light-source response (cursor & gyroscope on Web).
- **Highly Frosted Roughed Glass Panels**: Heavy background scattering, procedural sandblasted micro-grain texture, broad GGX diffuse light lobes, and scroll-edge alpha dissolve on both **Lyrics** and **Queue**.
- **Floating Glass Navigation + iOS Morphing Slider**: Tap, drag left ↔ right, magnified soft-glass lens while sliding, and **stand/dwell auto-switch** (`160ms`).
- **Orientation-Driven Full Player** (no manual toggle):
  - **Portrait (Vertical)**: Ghost carousel artwork deck, swipe left/right song switching, live single-line lyric pill, visualizer bars, and 5-button glass dock (`Lyrics` · `EQ` · `Speed` · `Timer` · `Queue`).
  - **Landscape (Horizontal)**: Real Liquid Glass Square with **spinning vinyl disc & animated turntable tonearm** on the left; **4-tab frosted panel** (`Lyrics` · `Controls` · `Queue` · `EQ`) on the right (auto-falls back to Controls when lyrics aren't available).
- **Dynamic Music Sources**: JioSaavn, Audius, and **YMusic Audio** search in parallel. Search results are interleaved by provider so one large catalog response cannot hide the others; provider variants remain selectable. YMusic results are audio-only: Android and web choose audio MIME streams, reject unknown-duration search items, and pass `audioOnly=true` to an optional resolver. Failed YMusic playback falls back to a matching audio track from another music source. The video provider slot is separate and empty; video playback is disabled.
- **Offline Vault**: Import local MP3, M4A, WAV, FLAC, or OGG files (IndexedDB on Web, SAF persisted URIs on Android).
- **Profile & Streaks**: Big artist poster of your #1 most-listened artist, daily streak counter, 7-day listening pulse chart, Top Artists, Mostly Listened Songs, and editable listener name.
- **Launch Splash Animation**: Concentric glass rings, orbiting orbs, animated waveform prism, and tap-to-skip.

## Web App
Requires Node 18+. Zero dependencies.

```bash
node server.mjs
# Open http://localhost:4321
```

## Desktop Apps (Windows, Debian, and Arch Linux)

The desktop editions wrap the existing player and local music API in a native window. They use the wide artwork-and-controls player layout at every window shape, and keep the normal streaming, search, lyrics, and library features.

Every push to `main` creates desktop release assets alongside the Android APK:

- **Windows:** Vesper setup `.exe` plus a portable `.zip`
- **Debian and Ubuntu:** `.deb` package
- **Arch Linux:** `.pacman` package
- **Other x64 Linux systems:** portable `.AppImage`

Open the latest [GitHub release](https://github.com/wwindsmeet959-coder/vesper-music/releases/latest) and download the file for your system. For Arch, install the package with `sudo pacman -U Vesper-*.pacman`. For Debian, use `sudo apt install ./Vesper-*.deb`. To run the AppImage, mark it executable and open it.

For local desktop development, install Node.js 24+ and pnpm 12, then run:

```bash
pnpm install
pnpm desktop
```

The desktop release jobs run on GitHub Actions; Windows and Linux packages are built on their matching hosted runners.

## Native Android App (`android/`)
Built with **Kotlin + Jetpack Compose + Media3 ExoPlayer**.
- Open `android/` in Android Studio or build via CLI:
  ```bash
  cd android
  ./gradlew assembleDebug
  ```
- GitHub Actions automatically builds `vesper-music-debug-apk` on every push (`.github/workflows/android-build.yml`).
- GitHub Actions publishes a signed release APK on pushes to `main` after the release signing secrets are configured. Vesper checks the latest GitHub release at startup, shows its notes, and supports optional delayed auto-download. Android asks the listener to approve installation.

### Signed Android updates

Create one upload keystore and keep a secure backup. Do not commit it or send it in chat. In the repository's **Settings → Secrets and variables → Actions**, add these secrets:

- `VESPER_KEYSTORE_BASE64`: base64-encoded keystore file
- `VESPER_KEYSTORE_PASSWORD`
- `VESPER_KEY_ALIAS`
- `VESPER_KEY_PASSWORD`

With all four secrets present, GitHub Actions builds and publishes a signed APK. The first install from the signed release must replace any debug-signed install; back up local data first. Later releases use the same keystore so Android can update the installed app.

> Disclaimer: JioSaavn's website endpoint is unofficial and intended for personal/educational use. Audius tracks stream from the public Audius API.
