@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "vesper-music"

include(":app")
include(":ymusicDesktop")
project(":ymusicDesktop").projectDir = file("desktop-ymusic")
include(":kmpCommon", ":projectCommon")
include(":kmpHttp:core", ":kmpHttp:json", ":kmpHttp:testing")
if (providers.gradleProperty("kmpTargets").orNull != "host" || !System.getProperty("os.name").startsWith("Windows")) {
    include(":kmpHttp:curl")
}
include(":kmpFfmpeg", ":media-store", ":media-scanner")
include(":dynamic-engine", ":engine-js", ":quickjs", ":player", ":mse", ":yt-media")
include(":download", ":settings", ":remote-config", ":log-store")

val engine = file("ymusic-engine")
project(":kmpHttp").projectDir = engine.resolve("kmpHttp")
val moduleDirectories = mapOf(
    ":kmpCommon" to "kmpCommon",
    ":projectCommon" to "projectCommon",
    ":kmpHttp:core" to "kmpHttp/core",
    ":kmpHttp:json" to "kmpHttp/json",
    ":kmpHttp:testing" to "kmpHttp/testing",
    ":kmpFfmpeg" to "kmpFfmpeg",
    ":media-store" to "media-store",
    ":media-scanner" to "media-scanner",
    ":dynamic-engine" to "dynamic-engine",
    ":engine-js" to "engine-js",
    ":quickjs" to "quickjs",
    ":player" to "player",
    ":mse" to "mse",
    ":yt-media" to "yt-media",
    ":download" to "download",
    ":settings" to "settings",
    ":remote-config" to "remote-config",
    ":log-store" to "log-store",
)
if (findProject(":kmpHttp:curl") != null) {
    project(":kmpHttp:curl").projectDir = engine.resolve("kmpHttp/curl")
}
moduleDirectories.forEach { (path, directory) ->
    project(path).projectDir = engine.resolve(directory)
}
