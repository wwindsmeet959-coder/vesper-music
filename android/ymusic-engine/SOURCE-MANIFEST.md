# Source manifest

- Source repo: https://github.com/ymusic-io/YMusicV4.git
- Source HEAD: `5a988443cecd670d9008415268ba722e1b1a04b0`
- Extracted tree: 917 files, 10493044 bytes (incl. the report docs in this extraction)
- Extracted on: 2026-12-24 (local clone at ~/projects/YMusicV4)
- Method: verbatim file copies (no edits). `shared-streaming-core/` = whole modules copied as-is;
  `01-.../extracts/` and `02-.../extracts/` = per-platform subsets copied again from the same sources
  (duplication is intentional so each platform folder can be read alone). `_shell-wiring/` = whole shell
  files that construct the engines/surfaces (read, don't compile them alone — they need the full app).
- Licenses: GPL-3.0 for the app (see LICENSE-GPL-3.0.txt); `kmpCommon/` and `kmpHttp/` are Apache-2.0
  (their LICENSE files are inside those folders). Nothing under kmpCommon/kmpHttp may depend on GPL code.

## Shared modules copied (file counts)

- `player/` — 41 files
- `mse/` — 71 files
- `yt-media/` — 60 files
- `dynamic-engine/` — 67 files
- `engine-js/` — 93 files
- `quickjs/` — 67 files
- `kmpHttp/` — 189 files
- `kmpCommon/` — 27 files
- `kmpFfmpeg/` — 30 files
- `projectCommon/` — 13 files
- `settings/` — 6 files
- `download/` — 49 files
- `media-store/` — 35 files
- `media-scanner/` — 18 files
- `log-store/` — 8 files
- `remote-config/` — 18 files

## Music-specific extracts (25 files)
- `player/src/commonMain/kotlin/io/ymusic/player/Capabilities.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/PlaybackStatus.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/Player.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/PlayerImpl.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/MediaEngine.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/YtEngine.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/mse/MsePlayer.kt`
- `engine-js/src/logic/player/audio_only.ts`
- `engine-js/src/logic/yt/sabr_abr.ts`
- `engine-js/src/logic/yt/sabr_af.ts`
- `engine-js/src/logic/yt/sabr_http.ts`
- `engine-js/src/logic/yt/sabr_log.ts`
- `engine-js/src/protocol/mse.ts`
- `yt-media/src/commonMain/kotlin/io/ymusic/ytmedia/cache/SabrPlanner.kt`
- `yt-media/src/commonMain/kotlin/io/ymusic/ytmedia/proxy/LocalMediaProxy.kt`
- `yt-media/src/commonMain/kotlin/io/ymusic/ytmedia/proxy/SabrCacheTee.kt`
- `yt-media/src/commonMain/kotlin/io/ymusic/ytmedia/sabr/SabrSession.kt`
- `yt-media/src/commonMain/kotlin/io/ymusic/ytmedia/sabr/SabrProto.kt`
- `yt-media/src/commonMain/kotlin/io/ymusic/ytmedia/sabr/SabrStreamSpec.kt`
- `yt-media/SABR.md`
- `player/src/androidMain/kotlin/io/ymusic/player/AndroidLocalPlayer.kt`
- `player/src/appleMain/kotlin/io/ymusic/player/AppleLocalPlayer.kt`
- `player/src/jvmMain/kotlin/io/ymusic/player/JvmLocalPlayer.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/AudioOnlyHole.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/PipCoordinator.kt`

## Video-specific extracts (47 files)
- `player/src/commonMain/kotlin/io/ymusic/player/Capabilities.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/PlaybackStatus.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/Player.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/PlayerImpl.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/MediaEngine.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/YtEngine.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/mse/MsePlayer.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/mse/PendingStart.kt`
- `player/src/commonMain/kotlin/io/ymusic/player/mse/MseLoadTrace.kt`
- `mse/src/commonMain/kotlin/io/ymusic/mse/MseVideoSurface.kt`
- `mse/src/androidMain/kotlin/io/ymusic/mse/MseVideoSurface.android.kt`
- `mse/src/appleMain/kotlin/io/ymusic/mse/MseVideoSurface.apple.kt`
- `mse/src/jvmMain/kotlin/io/ymusic/mse/MseVideoSurface.kt`
- `mse/src/jvmMain/kotlin/io/ymusic/mse/DesktopVideoSurface.kt`
- `mse/src/jvmMain/kotlin/io/ymusic/mse/VideoPresenterNative.kt`
- `mse/src/jvmMain/kotlin/io/ymusic/mse/NativeMseSink.kt`
- `mse/src/commonMain/kotlin/io/ymusic/mse/NativeMseFrame.kt`
- `player/src/androidMain/kotlin/io/ymusic/player/AndroidLocalPlayer.kt`
- `player/src/appleMain/kotlin/io/ymusic/player/AppleLocalPlayer.kt`
- `player/src/appleMain/kotlin/io/ymusic/player/ApplePlayerSurface.kt`
- `player/src/jvmMain/kotlin/io/ymusic/player/JvmLocalPlayer.kt`
- `engine-js/src/protocol/mse.ts`
- `engine-js/src/logic/player/boot.ts`
- `engine-js/src/logic/player/captions.ts`
- `engine-js/src/logic/player/media_caps.ts`
- `engine-js/src/logic/player/player_res.ts`
- `engine-js/src/logic/player/viewport.ts`
- `engine-js/src/logic/player/live.ts`
- `engine-js/src/logic/player/itag_144.ts`
- `engine-js/src/logic/yt/sabr_abr.ts`
- `mse/native/mse_ffmpeg.c`
- `mse/native/mse_host.c`
- `mse/native/mse_caps.c`
- `mse/native/vpresent.c`
- `mse/native/vpresent_cpu.c`
- `mse/native/vpresent_d3d11.c`
- `mse/native/vpresent_frames.c`
- `mse/native/vpresent_vt.c`
- `mse/native/vpresent_jni.c`
- `mse/native/vpipe.c`
- `mse/native/mse_hwdev.c`
- `mse/native/mse_hwdev_vk.c`
- `mse/native/mse_vt_blit.c`
- `mse/native/file_av.c`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/VideoHole.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/AppGraph.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/AudioOnlyHole.kt`

## Shell wiring (7 files)
- `androidApp/src/main/kotlin/io/ymusic/android/YMusicApplication.kt`
- `desktopApp/src/jvmMain/kotlin/io/ymusic/desktop/Main.kt`
- `iosAppKotlin/src/iosMain/kotlin/io/ymusic/ios/MainViewController.kt`
- `iosAppKotlin/src/iosMain/kotlin/io/ymusic/ios/IosMseSurface.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/AppGraph.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/RoutedPlayer.kt`
- `commonUi/src/commonMain/kotlin/io/ymusic/ui/YtEngineSabrSpecResolver.kt`
