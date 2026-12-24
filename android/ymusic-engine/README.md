# shared-streaming-core

Verbatim copies of the YMusicV4 modules that both the music and video platforms need.
Unmodified from `ymusic-io/YMusicV4@5a98844` — see `../docs/SOURCE-MANIFEST.md`.

| Module | Role in streaming |
|---|---|
| `player/` | `Player` facade + `MediaEngine` SPI; `MsePlayer` (YouTube) + `LocalPlayer` (ExoPlayer/AVPlayer/ffmpeg) |
| `mse/` | C MSE host (leftover+ffmpeg demux/decode, per-OS presenters, audio FX) + Kotlin surface API |
| `yt-media/` | googlevideo SABR/UMP protocol, segment cache, `LocalMediaProxy` |
| `dynamic-engine/` | QuickJS host: `DynamicEnginePlayer` pipes, http/cookie/cache/settings protocols, remote bundle swap |
| `engine-js/` | TypeScript `engine.js`/`player.js` sources (→ esbuild → Closure ADVANCED) |
| `quickjs/` | Vendored QuickJS binding + duplex pipe transport |
| `kmpHttp/` | OkHttp-shaped KMP HTTP (JVM OkHttp / Apple NSURLSession / desktop libcurl) — Apache-2.0 |
| `kmpCommon/` | KMP primitives: `Uri`, `AsyncSource/Sink`, `Logger` — Apache-2.0 |
| `kmpFfmpeg/` | ffmpeg metadata/mux wrapper (no-op iOS) |
| `projectCommon/` | JSON readers, `E#####` error codes, log plumbing |
| `settings/` | typed `SettingsStore` |
| `download/` | Offline SABR downloads (ffmpeg mux; audio-only stays `.m4a`) |
| `media-store/`, `media-scanner/` | SQLite media DB + library scanner (local files) |
| `log-store/`, `remote-config/` | app log DB; remote feature/bundle config |

Build: see `../docs/BUILD-NOTES.md` (`settings.streaming.gradle.kts` + `_repo-root/`).
Reference wiring (not part of the build): `_shell-wiring/`.
