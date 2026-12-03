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

import kotlinx.serialization.Serializable

/**
 * One play of a track, as stored (one JSON object per line) in the local listening log.
 *
 * [listenedMs] only counts time spent actually playing (no pauses, no forward seeks).
 * [counted] is true when the play passes the Last.fm rule used by scrobbling (track of at
 * least 30 s, listened for half its length or four minutes); shorter plays are kept so
 * listening time stays exact and skips can be told apart.
 */
@Serializable
data class ListenRecord(
    val trackId: String,
    val title: String,
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val durationMs: Long = 0L,
    /** Epoch milliseconds when playback of this play started. */
    val startedAt: Long,
    val listenedMs: Long,
    val counted: Boolean,
    /** Where the record comes from: [SOURCE_APP] or an importer such as [SOURCE_TAKEOUT]. */
    val source: String = SOURCE_APP,
    /** Streaming provider or `local`, when known. */
    val provider: String? = null) {

    companion object {
        const val SOURCE_APP = "app"
        const val SOURCE_TAKEOUT = "takeout"
    }
}
