package org.spotube.spotube.core.history

import org.spotube.spotube.core.audioplayer.PlayerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListenSessionTrackerTest {
    private val tracker = ListenSessionTracker()
    private var positionMs = 0L
    private var nowMs = 1_000_000L

    private fun info(key: String, durationMs: Long = 200_000) =
        ListenTrackInfo(key, "Title $key", listOf("Artist $key"), "Album $key", durationMs, "youtube.com")

    /** Starts [track] at position 0, playing. */
    private fun start(track: ListenTrackInfo): ListenRecord? {
        positionMs = 0
        return tracker.onSnapshot(track, PlayerState.PLAYING, positionMs, track.durationMs, nowMs)
    }

    private fun play(track: ListenTrackInfo, seconds: Int, state: PlayerState = PlayerState.PLAYING): List<ListenRecord> {
        val out = mutableListOf<ListenRecord>()
        repeat(seconds) {
            positionMs += 1_000
            nowMs += 1_000
            tracker.onSnapshot(track, state, positionMs, track.durationMs, nowMs)?.let(out::add)
        }
        return out
    }

    @Test
    fun recordsACountedListenWhenTheTrackChanges() {
        val a = info("a")
        start(a)
        play(a, 120)
        val finished = assertNotNull(start(info("b")))
        assertEquals("a", finished.trackId)
        assertEquals(listOf("Artist a"), finished.artists)
        assertEquals(120_000L, finished.listenedMs)
        assertTrue(finished.counted)
        assertEquals(ListenRecord.SOURCE_APP, finished.source)
    }

    @Test
    fun keepsShortPlaysAsSkipsAndDropsVeryShortOnes() {
        val a = info("a")
        start(a)
        play(a, 30)
        val skip = assertNotNull(start(info("b")))
        assertFalse(skip.counted)

        play(info("b"), 5)
        assertNull(start(info("c")))
    }

    @Test
    fun pausedTimeAndForwardSeeksAreNotCredited() {
        val a = info("a")
        start(a)
        play(a, 20)
        play(a, 60, PlayerState.PAUSED)
        positionMs += 90_000 // seek forward
        tracker.onSnapshot(a, PlayerState.PLAYING, positionMs, a.durationMs, nowMs)
        play(a, 10)
        val finished = assertNotNull(tracker.onSnapshot(null, PlayerState.IDLE, 0, 0, nowMs))
        assertEquals(30_000L, finished.listenedMs)
    }

    @Test
    fun restartingTheTrackClosesThePlay() {
        val a = info("a", durationMs = 60_000)
        start(a)
        play(a, 59)
        positionMs = 0
        val first = assertNotNull(tracker.onSnapshot(a, PlayerState.PLAYING, positionMs, a.durationMs, nowMs))
        assertTrue(first.counted)
        play(a, 40)
        assertTrue(assertNotNull(tracker.current()).counted)
    }

    @Test
    fun listenRuleMatchesScrobbling() {
        assertFalse(ListenSessionTracker.isCountedListen(20_000, 20_000))
        assertTrue(ListenSessionTracker.isCountedListen(200_000, 100_000))
        assertFalse(ListenSessionTracker.isCountedListen(200_000, 99_999))
        assertTrue(ListenSessionTracker.isCountedListen(1_800_000, 240_000))
    }

    @Test
    fun providerComesFromTheUriHost() {
        assertEquals("youtube.com", providerFromUri("https://www.youtube.com/watch?v=x"))
        assertEquals("music.youtube.com", providerFromUri("https://music.youtube.com/watch?v=x"))
        assertNull(providerFromUri("not a uri"))
    }
}
