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

package org.spotube.spotube.modules.library.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.spotube.spotube.core.di.injectLogger
import org.spotube.spotube.core.history.ListenLogStore
import org.spotube.spotube.core.history.ListenRecord
import org.spotube.spotube.core.history.ListenStats
import org.spotube.spotube.core.history.RankedListenItem
import org.spotube.spotube.core.history.computeListenStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.core.component.KoinComponent
import kotlin.time.Instant

data class StatisticsRankedRow(
    val name: String,
    val subtitle: String?,
    val plays: Int,
    val minutes: Int)

data class StatisticsRecentRow(
    val title: String,
    val artists: String,
    /** Local date and time the play started, e.g. `2026-12-03 15:04`. */
    val playedAt: String,
    val minutes: Int,
    val skipped: Boolean)

sealed interface LibraryStatisticsState {
    data object Loading : LibraryStatisticsState
    data object Empty : LibraryStatisticsState
    data class Loaded(
        val totalListens: Int,
        val totalMinutes: Int,
        val uniqueTracks: Int,
        val topTracks: List<StatisticsRankedRow>,
        val topArtists: List<StatisticsRankedRow>,
        val recent: List<StatisticsRecentRow>) : LibraryStatisticsState
}

/** Reads and aggregates the listening log off the main thread, again after every new play. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryStatisticsViewModel(private val store: ListenLogStore) : ViewModel(), KoinComponent {
    private val logger by injectLogger<LibraryStatisticsViewModel>()

    val state: StateFlow<LibraryStatisticsState> = store.revision
        .mapLatest { load() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryStatisticsState.Loading)

    private suspend fun load(): LibraryStatisticsState {
        val records = try {
            store.readAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to read the listening log" }
            emptyList()
        }
        return withContext(Dispatchers.Default) {
            toUiState(computeListenStats(records), TimeZone.currentSystemDefault())
        }
    }
}

internal fun toUiState(stats: ListenStats, timeZone: TimeZone): LibraryStatisticsState {
    if (stats.recent.isEmpty()) return LibraryStatisticsState.Empty
    return LibraryStatisticsState.Loaded(
        totalListens = stats.totalListens,
        totalMinutes = stats.totalListenedMs.toMinutes(),
        uniqueTracks = stats.uniqueTracks,
        topTracks = stats.topTracks.map { it.toRow() },
        topArtists = stats.topArtists.map { it.toRow() },
        recent = stats.recent.map { it.toRecentRow(timeZone) })
}

private fun RankedListenItem.toRow() = StatisticsRankedRow(name, subtitle, plays, listenedMs.toMinutes())

private fun ListenRecord.toRecentRow(timeZone: TimeZone): StatisticsRecentRow {
    val local = Instant.fromEpochMilliseconds(startedAt).toLocalDateTime(timeZone)
    val time = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
    return StatisticsRecentRow(
        title = title,
        artists = artists.joinToString(", "),
        playedAt = "${local.date} $time",
        minutes = listenedMs.toMinutes(),
        skipped = !counted)
}

private fun Long.toMinutes(): Int = (this / 60_000L).toInt()
