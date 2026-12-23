package com.vesper.music.data

/** One song in the JioSaavn catalogue (normalised from the website's JSON). */
data class JioSaavnTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int?,
    val imageUrl: String?,
    val language: String?,
    val supports320: Boolean,
)

/** A playable stream: a direct CDN URL plus the headers it expects. */
data class JioSaavnStream(
    val track: JioSaavnTrack,
    val url: String,
    val bitrateKbps: Int?,
    val requestHeaders: Map<String, String>,
)
