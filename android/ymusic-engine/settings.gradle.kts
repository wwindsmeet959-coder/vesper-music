// Suggested settings.gradle.kts for shared-streaming-core ALONE (derived from _repo-root/settings.gradle.kts.orig).
// Copy the repo-root build files (build.gradle.kts, gradle.properties, buildSrc/, gradle/) next to this,
// rename this file to settings.gradle.kts, and drop ../YMusicLegacy if present. ffmpeg-build must sit
// next to the repo root (see docs/BUILD-NOTES.md) — :mse and :kmpFfmpeg fail clearly without it.
@file:Suppress("UnstableApiUsage")
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "YMusicV4-streaming-core"
include(":kmpCommon")
include(":projectCommon")
include(":kmpHttp:core")
include(":kmpHttp:json")
include(":kmpHttp:testing")
if (providers.gradleProperty("kmpTargets").orNull != "host" || !System.getProperty("os.name").startsWith("Windows")) {
    include(":kmpHttp:curl")
}
include(":kmpFfmpeg")
include(":media-store")
include(":media-scanner")
include(":dynamic-engine")
include(":engine-js")
include(":quickjs")
include(":player")
include(":mse")
include(":yt-media")
include(":download")
include(":settings")
include(":remote-config")
include(":log-store")
