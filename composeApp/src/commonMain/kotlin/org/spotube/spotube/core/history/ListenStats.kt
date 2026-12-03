/*
 * Copyright (C) 2026 Kingkor Roy Tirtho and Spotube Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.spotube.spotube.core.history

/** A track or artist in a top list. */
data class RankedListenItem(
    val name: String,
    val subtitle: String?,
    val plays: Int,
    val listenedMs: Long)

data class ListenStats(
    /** Plays that pass the listen rule ([ListenRecord.counted]). */
    val totalListens: Int,
    /** Time actually played, over every recorded play (skips included). */
    val totalListenedMs: Long,
    val uniqueTracks: Int,
    val topTracks: List<RankedListenItem>,
    val topArtists: List<RankedListenItem>,
    /** Most recent plays first. */
    val recent: List<ListenRecord>) {

    companion object {
        val Empty = ListenStats(0, 0L, 0, emptyList(), emptyList(), emptyList())
    }
}

/**
 * Aggregates the log. Tracks are grouped by normalized title + first artist rather than by id,
 * so the same song played from different sources (or imported) counts once. Rankings count
 * listens only, ties broken by listening time.
 */
fun computeListenStats(
    records: List<ListenRecord>,
    topLimit: Int = 10,
    recentLimit: Int = 20): ListenStats {
    if (records.isEmpty()) return ListenStats.Empty

    val tracks = HashMap<String, Accumulator>()
    val artists = HashMap<String, Accumulator>()
    var totalListens = 0
    var totalListenedMs = 0L

    for (record in records) {
        totalListenedMs += record.listenedMs
        if (record.counted) totalListens++

        val trackKey = normalize(record.title) + "\u0000" + normalize(record.artists.firstOrNull().orEmpty())
        tracks.getOrPut(trackKey) {
            Accumulator(record.title, record.artists.joinToString(", ").ifBlank { null })
        }.add(record)

        for (artist in record.artists.map(String::trim).filter(String::isNotEmpty).distinct()) {
            artists.getOrPut(normalize(artist)) { Accumulator(artist, null) }.add(record)
        }
    }

    return ListenStats(
        totalListens = totalListens,
        totalListenedMs = totalListenedMs,
        uniqueTracks = tracks.values.count { it.plays > 0 },
        topTracks = tracks.values.ranked(topLimit),
        topArtists = artists.values.ranked(topLimit),
        recent = records.sortedByDescending { it.startedAt }.take(recentLimit))
}

private class Accumulator(val name: String, val subtitle: String?) {
    var plays = 0
    var listenedMs = 0L

    fun add(record: ListenRecord) {
        if (record.counted) plays++
        listenedMs += record.listenedMs
    }
}

private fun Collection<Accumulator>.ranked(limit: Int): List<RankedListenItem> =
    filter { it.plays > 0 }
        .sortedWith(compareByDescending<Accumulator> { it.plays }.thenByDescending { it.listenedMs }.thenBy { it.name })
        .take(limit)
        .map { RankedListenItem(it.name, it.subtitle, it.plays, it.listenedMs) }

private fun normalize(value: String): String = value.trim().lowercase()
