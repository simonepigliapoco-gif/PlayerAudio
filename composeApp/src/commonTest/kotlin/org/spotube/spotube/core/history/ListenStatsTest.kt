package org.spotube.spotube.core.history

import kotlin.test.Test
import kotlin.test.assertEquals

class ListenStatsTest {
    private fun record(
        title: String,
        artists: List<String>,
        startedAt: Long,
        listenedMs: Long = 180_000,
        counted: Boolean = true,
        id: String = title) =
        ListenRecord(id, title, artists, null, 200_000, startedAt, listenedMs, counted)

    @Test
    fun emptyLogGivesEmptyStats() {
        assertEquals(ListenStats.Empty, computeListenStats(emptyList()))
    }

    @Test
    fun ranksByListensAndGroupsTheSameSongFromDifferentSources() {
        val stats = computeListenStats(listOf(
            record("Song A", listOf("X"), 1, id = "yt-1"),
            record("song a ", listOf("x"), 2, id = "local-1"),
            record("Song B", listOf("Y", "X"), 3),
            record("Song C", listOf("Z"), 4, listenedMs = 20_000, counted = false)))

        assertEquals(3, stats.totalListens)
        assertEquals(560_000L, stats.totalListenedMs)
        assertEquals(2, stats.uniqueTracks)
        assertEquals(listOf("Song A", "Song B"), stats.topTracks.map { it.name })
        assertEquals(2, stats.topTracks.first().plays)
        assertEquals(listOf("X" to 3, "Y" to 1), stats.topArtists.map { it.name to it.plays })
        assertEquals(listOf(4L, 3L, 2L, 1L), stats.recent.map { it.startedAt })
    }

    @Test
    fun tiesAreBrokenByListeningTime() {
        val stats = computeListenStats(listOf(
            record("Short", listOf("A"), 1, listenedMs = 100_000),
            record("Long", listOf("B"), 2, listenedMs = 300_000)))
        assertEquals(listOf("Long", "Short"), stats.topTracks.map { it.name })
    }
}
