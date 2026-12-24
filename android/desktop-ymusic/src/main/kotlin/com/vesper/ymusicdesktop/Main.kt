package com.vesper.ymusicdesktop

import io.ymusic.dynamicengine.DynamicEngineManager
import io.ymusic.dynamicengine.embeddedEngineJsSource
import io.ymusic.mse.MseVideoSurface
import io.ymusic.player.LocalPlayerContext
import io.ymusic.player.PlayableItem
import io.ymusic.player.Player
import io.ymusic.player.PlayerEngines
import io.ymusic.player.PlaybackState
import io.ymusic.player.createLocalPlayer
import io.ymusic.player.createPlayer
import io.ymusic.player.mse.MsePlayer
import io.ymusic.settings.InMemorySettingsStore
import kmphttp.KmpHttpClient
import kmphttp.create
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private val outputLock = Any()
private fun emit(value: String) = synchronized(outputLock) { println(value); System.out.flush() }

fun main() = runBlocking {
    val appVersion = System.getProperty("vesper.appVersionCode")?.toIntOrNull() ?: 1
    val client = KmpHttpClient.create { }
    val settings = InMemorySettingsStore()
    val dynamic = DynamicEngineManager(client, appVersion, settings = settings, jsSource = embeddedEngineJsSource())
    val youtube = MsePlayer.create(
        client = client,
        appVersion = appVersion,
        settings = settings,
        videoSurface = MseVideoSurface(),
        main = dynamic,
    )
    val player = createPlayer(
        PlayerEngines(
            local = { createLocalPlayer(LocalPlayerContext()) },
            youtube = { youtube },
        ),
    )
    player.setAudioOnly(true)
    dynamic.start()

    val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    playbackScope.launch {
        player.progress.collect { progress ->
            emit(buildJsonObject {
                put("event", "progress")
                put("positionMs", progress.positionMs)
                put("durationMs", progress.durationMs ?: 0L)
                put("bufferedPositionMs", progress.bufferedPositionMs)
                put("seekable", progress.seekable)
            }.toString())
        }
    }
    playbackScope.launch {
        player.status.collect { status ->
            emit(buildJsonObject {
                put("event", "status")
                put("playing", status.playWhenReady)
                put("buffering", (status.state as? PlaybackState.Prepared)?.buffering == true)
                put("ended", (status.state as? PlaybackState.Prepared)?.ended == true)
                status.error?.let { put("error", it.userMessage ?: it.code) }
            }.toString())
        }
    }

    // stdin is the private Electron ↔ engine protocol. Commands are deliberately audio-only.
    val input = System.`in`.bufferedReader()
    while (true) {
        val line = input.readLine() ?: break
        runCatching {
            val root = kotlinx.serialization.json.Json.parseToJsonElement(line).jsonObject
            val command = root["command"]?.jsonPrimitive?.content ?: return@runCatching
            playbackScope.launch {
                runCatching {
                    when (command) {
                        "load" -> {
                            val id = root["id"]?.jsonPrimitive?.content.orEmpty().removePrefix("yt:")
                            require(id.isNotBlank()) { "YMusic track ID is missing" }
                            val title = root["title"]?.jsonPrimitive?.content
                            val artist = root["artist"]?.jsonPrimitive?.content
                            val art = root["artwork"]?.jsonPrimitive?.content
                            val duration = root["durationMs"]?.jsonPrimitive?.content?.toLongOrNull()
                            player.setQueue(
                                listOf(PlayableItem.YtMedia(id, title, artist, art, durationMs = duration)),
                                playWhenReady = root["playWhenReady"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: true,
                            )
                        }
                        "play" -> player.play()
                        "pause" -> player.pause()
                        "seek" -> player.seekTo(root["positionMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L)
                        "next" -> player.skipNext()
                        "previous" -> player.skipPrev()
                        "volume" -> player.volume = (root["value"]?.jsonPrimitive?.content?.toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
                        "speed" -> player.speed = (root["value"]?.jsonPrimitive?.content?.toFloatOrNull() ?: 1f).coerceIn(0.5f, 2f)
                        "stop" -> player.stop()
                    }
                    emit(buildJsonObject { put("event", "command"); put("ok", true); put("command", command) }.toString())
                }.onFailure { error ->
                    emit(buildJsonObject { put("event", "command"); put("ok", false); put("command", command); put("error", error.message ?: "YMusic command failed") }.toString())
                }
            }
        }.onFailure { error ->
            emit(buildJsonObject { put("event", "protocolError"); put("error", error.message ?: "Invalid command") }.toString())
        }
    }
    withContext(Dispatchers.Main) { player.release() }
    playbackScope.cancel()
    dynamic.close()
}
