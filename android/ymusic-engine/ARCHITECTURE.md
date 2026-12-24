# Architecture — how a YMusicV4 stream actually flows

Source: `ymusic-io/YMusicV4@5a98844`. Module docs quoted below are copied verbatim into
`docs/upstream-module-docs/` and into each module in `shared-streaming-core/`.

## 1. The shell builds two engines and one facade

Every platform shell (Android `YMusicApplication.kt`, desktop JVM `Main.kt`, iOS
`MainViewController.kt` — copied in `shared-streaming-core/_shell-wiring/`) does the same thing:

1. Create **one shared video container** (Android: a `FrameLayout`; JVM: a `DesktopVideoSurface`
   Canvas; iOS: a `UIView` hole).
2. `createLocalPlayer(LocalPlayerContext(container))` — the native-local engine. Each engine
   owns its own surface *inside* the container and shows/hides it by lifecycle.
3. `MsePlayer.create(client, appVersion, …, videoSurface = MseVideoSurface(), main = scrapeEngine, mediaProxy = …)`
   — the YouTube engine (`player/.../mse/MsePlayer.kt:908`).
4. `createPlayer(PlayerEngines(local = {…}, youtube = {…}))` → `PlayerImpl`, the facade the UI talks to.
   It routes `PlayableItem.LocalMedia` → local engine, `PlayableItem.YtMedia` → `YtEngine`, owns the
   queue, and re-exposes the active engine's flows (`status`, `progress`, `videoQuality`, `captions`, …).

Threading contract: **main-thread only** for creating/driving engines; flows may be collected anywhere.

## 2. A YouTube load (the streaming path)

```
Player.setQueue([YtMedia(videoId)])                       player/.../PlayerImpl.kt
  → MsePlayer.load()  (Session: own QuickJS thread, FIFO command queue)
    → DynamicEnginePlayer.load(videoId, quality, audioOnly)   dynamic-engine/.../DynamicEnginePlayer.kt:65
      → pipe "player/load"  →  player.js (engine-js, logic/player/boot.ts)
          homepage get_player_config → PO-token minter (pot.ts, OWL/GeneIT) → eval base.js
          → KEVLAR_WATCH Application.create / loadVideoById
            → base.js SABR fetch ──► host "http" pipe ──► KmpHttpClient ──► googlevideo
            → MSE SourceBuffer appends ──► protocol/mse.ts (__mse* natives)
              ──► C host (:mse mse_host.c / mse_ffmpeg.c: leftover + ffmpeg demux)
                ──► decode → presenter (video) + audio sink (audio), one clock
```

Key seams:

- **No WebView in playback.** The headless WEB player is `base.js` eval'd inside QuickJS
  (`engine-js/src/logic/player/boot.ts`, env snapshot in `orig/env.raw.js`). WebView exists only
  for login/cookie storage on Android. SABR inputs (`serverAbrStreamingUrl` with sig/n decoded,
  `videoPlaybackUstreamerConfig`, PO token, `adaptiveFormats`) are fed to `:yt-media` as plain
  data (`SabrStreamSpec`), never by scraping a page.
- **Remote-replaceable JS.** `engine.js` (scrape) and `player.js` (MSE player) are TypeScript →
  esbuild → Closure ADVANCED bundles (`:engine-js`), remotely updatable via
  `DynamicEngineManager.swap()` (new engine first, then retire old; `"shutdown"` pipe = SIGINT).
  The host gates bundles with `versions.app >= N` checks — keep that discipline if you fork it.
- **Host protocols** (`quickjs/HOST_PROTOCOLS.md`): `http` (streaming fetch), `cookie/get|set`
  (platform jar; JS owns cookie *policy*), `cache/*` (scoped blob cache, eviction in JS),
  `settings`, `remote-config/get`, and the native `__mse*` surface into `:mse`.

## 3. SABR / UMP (`:yt-media`, pure Kotlin, no platform code)

googlevideo SABR: the client POSTs a `VideoPlaybackAbrRequest` protobuf per round; the server
replies with a UMP-framed body (`MEDIA_HEADER` 20 / `MEDIA_DATA` 21 / `MEDIA_END` 22 /
`FORMAT_INIT` 42 / `NEXT_REQUEST_POLICY` 35 / `STREAM_PROTECTION_STATUS` 58).

- `sabr/SabrSession.kt` — request/response loop, VOD + live.
- `sabr/SabrProto.kt` — protobuf models; field 40 = `enabled_track_types_bitfield` (`0`=A+V, `1`=audio-only).
- `cache/SabrPlanner.kt`, `SegmentCheck.kt`, `MediaBlobCache`/`DiskMediaBlobCache` — what to
  request vs serve from the on-disk segment cache (SQLDelight index + okio blobs).
- `proxy/LocalMediaProxy.kt` + `SabrCacheTee.kt` — the player media proxy base.js fetches through:
  cache HIT/tee; the catalog rides in as base64 JSON `X-Ym-Af` (stripped before googlevideo).
  `:download` reuses the same session for offline downloads and muxes with ffmpeg
  (audio-only downloads stay raw `.m4a`, no ffmpeg pass).

Full protocol notes — VOD vs live, gapless quality switch (`FORMAT_INIT` + init `MEDIA_HEADER`),
lockstep rules — are in the copied `yt-media/SABR.md`.

## 4. The C MSE host (`:mse`) — where decoded pictures come from

JS `__mse*` trampolines call C directly; JNI has exactly one media call: the video target
(`setVideoSurface` on Android, `bindPresenter` on desktop). Seek is JS-side
(`HTMLMediaElement.currentTime` → `__mseSetCurrentTime`).

- **Android:** libav decodes audio only; video is `AMediaCodec` into the TextureView `Surface`.
  PCM ring → `MseAudioOutput` (Looper thread) → Media3 `DefaultAudioSink`; sink position drives the A/V clock.
  Software volume/EQ/bass/virtualizer in `audio_fx.c` (shared with ExoPlayer local files via `AudioFxNative`).
- **Apple:** same C static lib + cinterop; frames via `copyFrame` poll (iOS) / VT display layer (macOS).
- **JVM desktop:** presenters in `vpresent*.c` — D3D11 swapchain (Windows), VT `AVSampleBufferDisplayLayer`
  (macOS), CPU blit fallback; Linux audio via PulseAudio shim (`aq_pulse.c`), GPU decode via
  CUDA-NVDEC/Vulkan-video (`mse_hwdec.c`, override `YMUSIC_HWDEC=none|cuda|vulkan`).
  Local files on desktop use a *separate* in-process host (`file_av.c` / `FileAvNative`).
- Events back to JS: C → `MseJsEventBridge.fire` → `DynamicEngine.fire` → `"event"` pipe → `ymix.onEvent`.

## 5. Local files (music library + downloads)

`LocalPlayer` (one file per engine instance; a higher layer drives one per item):
Android = ExoPlayer/Media3 (`AndroidLocalPlayer.kt`), Apple = AVPlayer (`AppleLocalPlayer.kt`),
JVM desktop = ffmpeg in-process host (`JvmLocalPlayer.kt` + `mse/native/file_av.c`).
Audio-only here just disables the video renderer/decode; quality tiers are derived from track height.
