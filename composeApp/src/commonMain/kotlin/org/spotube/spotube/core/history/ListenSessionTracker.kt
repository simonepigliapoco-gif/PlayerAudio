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

import org.spotube.spotube.core.audioplayer.PlayerState

/** What the tracker needs to know about the current track. */
data class ListenTrackInfo(
    val key: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long,
    val provider: String?)

/**
 * Pure state machine that turns player snapshots into finished [ListenRecord]s.
 *
 * Counting follows ScrobbleManager: only time in [PlayerState.PLAYING] is credited, position
 * jumps larger than [MAX_COUNTED_POSITION_DELTA_MS] (seeks, stalls) are ignored, and a backward
 * seek to the very start begins a new play (repeat one). A play is closed when the track
 * changes, the queue empties or the track restarts; plays shorter than [MIN_RECORDED_MS] are
 * dropped.
 */
class ListenSessionTracker {
    private var track: ListenTrackInfo? = null
    private var startedAt: Long? = null
    private var listenedMs = 0L
    private var lastPositionMs: Long? = null
    private var lastPlayerDurationMs = 0L

    /** Feeds one snapshot; returns the play that just ended, if it is worth recording. */
    fun onSnapshot(
        info: ListenTrackInfo?,
        playerState: PlayerState,
        positionMs: Long,
        playerDurationMs: Long,
        nowMs: Long): ListenRecord? {
        if (info == null) {
            val finished = current()
            reset(null, null)
            return finished
        }

        if (info.key != track?.key) {
            val finished = current()
            reset(info, positionMs)
            return finished
        }

        if (playerDurationMs > 0) lastPlayerDurationMs = playerDurationMs
        val previousPositionMs = lastPositionMs
        lastPositionMs = positionMs

        if (playerState != PlayerState.PLAYING) return null
        if (startedAt == null) startedAt = nowMs
        if (previousPositionMs == null) return null

        val deltaMs = positionMs - previousPositionMs
        if (deltaMs < 0) {
            if (positionMs <= RESTART_POSITION_THRESHOLD_MS) {
                val finished = current()
                reset(info, positionMs)
                startedAt = nowMs
                return finished
            }
            return null
        }
        if (deltaMs > MAX_COUNTED_POSITION_DELTA_MS) return null

        listenedMs += deltaMs
        return null
    }

    /** The play in progress as a record, or null when it is too short to keep. */
    fun current(): ListenRecord? {
        val info = track ?: return null
        val start = startedAt ?: return null
        if (listenedMs < MIN_RECORDED_MS) return null
        val durationMs = info.durationMs.takeIf { it > 0 } ?: lastPlayerDurationMs
        return ListenRecord(
            trackId = info.key,
            title = info.title,
            artists = info.artists,
            album = info.album,
            durationMs = durationMs,
            startedAt = start,
            listenedMs = listenedMs,
            counted = isCountedListen(durationMs, listenedMs),
            source = ListenRecord.SOURCE_APP,
            provider = info.provider)
    }

    private fun reset(info: ListenTrackInfo?, positionMs: Long?) {
        track = info
        startedAt = null
        listenedMs = 0L
        lastPositionMs = positionMs
        lastPlayerDurationMs = 0L
    }

    companion object {
        /** Plays shorter than this are not recorded at all. */
        const val MIN_RECORDED_MS = 10_000L

        /** Tracks shorter than this never count as a listen (Last.fm rule). */
        const val MIN_TRACK_DURATION_MS = 30_000L

        /** Listening threshold is capped at four minutes (Last.fm rule). */
        const val MAX_LISTEN_THRESHOLD_MS = 4 * 60 * 1000L

        /** Largest position delta credited as listening, covers position polling jitter. */
        const val MAX_COUNTED_POSITION_DELTA_MS = 2_000L

        /** Positions at or below this are treated as the start of a fresh play. */
        const val RESTART_POSITION_THRESHOLD_MS = 5_000L

        fun isCountedListen(durationMs: Long, listenedMs: Long): Boolean {
            if (durationMs < MIN_TRACK_DURATION_MS) return false
            return listenedMs >= minOf(durationMs / 2, MAX_LISTEN_THRESHOLD_MS)
        }
    }
}
