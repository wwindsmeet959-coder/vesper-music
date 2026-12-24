# Build notes — building the extracted core

The extraction is a **verbatim copy**, not a trimmed repackage: internal APIs, package names
(`io.ymusic.*`, `kmphttp.*`, `kmpcommon.*`, `projectcommon.*`) and inter-module deps are unchanged.
To build `shared-streaming-core/` alone:

1. Put the repo-root build files next to the modules (already copied to
   `shared-streaming-core/_repo-root/`): `build.gradle.kts`, `gradle.properties`, `buildSrc/`, `gradle/`.
2. Rename `settings.streaming.gradle.kts` → `settings.gradle.kts` (it includes only the shared
   modules; the original full list is `_repo-root/settings.gradle.kts.orig`).
3. Prerequisites (from upstream `README.md`): JDK 17+ (CI uses 21), Node.js (CI 22), CMake 3.20+,
   and **`ymusic-io/ffmpeg-build` checked out next to the repo root** (`../ffmpeg-build`) at the
   `FFMPEG_BUILD_REF` pinned in upstream `.github/workflows/release.yml`, built per target:
   `scripts/build-desktop.sh`, `scripts/build-android.sh <abi>`, `scripts/build-ios.sh`.
   Nothing ffmpeg is downloaded; a missing build fails with the command that produces it.
4. Engine bundles: `./gradlew :engine-js:closureJs :engine-js:closurePlayerJs`
   (produces the `engine.js` / `player.js` both engines eval at create).
5. Android needs the SDK + NDK r28; iOS needs Xcode (Apple-silicon Mac) + `../ffmpeg-build/out/ios-*`.

Vesper's Android GitHub workflow checks out `ymusic-io/ffmpeg-build` at
`cb44062ba24d9039fc4f04089711e8bdadbcf302` with recursive submodules, then builds
`armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64` using NDK `28.2.13676358`. The workflow is the
reproducible build path for the native SABR audio libraries and the APK that ships them.

## What is NOT buildable from this extraction alone

- The **apps** (`:androidApp`, `:desktopApp`, iOS shell, Rust desktop) — only their
  engine-wiring files are included (`_shell-wiring/`), as the reference for constructing
  `MsePlayer`/`LocalPlayer`/`createPlayer` on each platform.
- `:commonUi` screens beyond the copied player files.
- Anything needing the private `secrets.properties` (signing, Sentry DSN) or a signed-in
  YouTube session (cookies/PO token) at runtime — the shells own login; playback itself
  presents the WebView session's cookie/UA identity through `:kmpHttp`.

## Versioning warning (upstream rule, keep it)

`engine.js`/`player.js` are remotely replaceable and run on **every shipped host**.
Any change crossing the JS↔host boundary must stay backward-compatible with older hosts
(additive changes, `versions.app >= N` guards) and bump `Versions.engineJsVersion` /
`Versions.playerJsVersion` in `buildSrc/.../Dependencies.kt`. Checklist:
`shared-streaming-core/engine-js/README.md` §"Backward compatibility checklist".
