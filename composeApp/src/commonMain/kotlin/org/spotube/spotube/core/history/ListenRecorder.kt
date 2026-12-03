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

import org.spotube.spotube.core.audioplayer.AudioPlayerInterface
import org.spotube.spotube.core.audioplayer.AudioPlayerQueue
import org.spotube.spotube.core.audioplayer.PlayerState
import org.spotube.spotube.core.audioplayer.QueueEntry
import org.spotube.spotube.core.di.injectLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import kotlin.time.Clock

/**
 * Writes every play to the local listening log ([ListenLogStore]), independently of any
 * scrobble plugin. Observes the same player flows as ScrobbleManager.
 */
class ListenRecorder(
    private val audioPlayer: AudioPlayerInterface,
    private val audioPlayerQueue: AudioPlayerQueue,
    private val store: ListenLogStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() }) : KoinComponent {

    private val logger by injectLogger<ListenRecorder>()
    private val tracker = ListenSessionTracker()
    private var wasPlaying = false

    init {
        scope.launch {
            guarded("recover pending play") { store.recoverPending() }
            combine(
                audioPlayerQueue.currentQueueEntryFlow,
                audioPlayer.playerStateFlow,
                audioPlayer.positionFlow,
                audioPlayer.durationFlow) { entry, playerState, position, duration ->
                Snapshot(entry, playerState, position.inWholeMilliseconds, duration.inWholeMilliseconds)
            }.collect(::onSnapshot)
        }
    }

    private suspend fun onSnapshot(snapshot: Snapshot) {
        val finished = tracker.onSnapshot(
            info = snapshot.entry?.toListenTrackInfo(),
            playerState = snapshot.playerState,
            positionMs = snapshot.positionMs,
            playerDurationMs = snapshot.durationMs,
            nowMs = nowMs())
        if (finished != null) {
            guarded("append play") {
                store.append(listOf(finished))
                store.savePending(null)
            }
        }

        val playing = snapshot.playerState == PlayerState.PLAYING
        val stopped = snapshot.playerState == PlayerState.PAUSED || snapshot.playerState == PlayerState.COMPLETED
        if (wasPlaying && stopped) {
            // iOS may kill a paused app in the background: keep the play so it isn't lost.
            val inProgress = tracker.current()
            if (inProgress != null) guarded("save pending play") { store.savePending(inProgress) }
        }
        wasPlaying = playing
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Listening log: failed to $what" }
        }
    }

    private data class Snapshot(
        val entry: QueueEntry?,
        val playerState: PlayerState,
        val positionMs: Long,
        val durationMs: Long)
}

internal fun QueueEntry.toListenTrackInfo(): ListenTrackInfo = when (this) {
    is QueueEntry.StreamingTrack -> ListenTrackInfo(
        key = track.id,
        title = track.title,
        artists = track.artists.map { it.name },
        album = track.album?.title,
        durationMs = track.durationMs,
        provider = track.externalUri?.let(::providerFromUri))

    is QueueEntry.LocalTrack -> ListenTrackInfo(
        key = url,
        title = name,
        artists = artists,
        album = album,
        durationMs = duration,
        provider = "local")
}

/** `https://www.youtube.com/watch?v=x` -> `youtube.com`; null when there is no host. */
internal fun providerFromUri(uri: String): String? =
    uri.substringAfter("://", missingDelimiterValue = "")
        .substringBefore('/')
        .substringAfter('@')
        .substringBefore(':')
        .lowercase()
        .removePrefix("www.")
        .takeIf { it.isNotBlank() }
