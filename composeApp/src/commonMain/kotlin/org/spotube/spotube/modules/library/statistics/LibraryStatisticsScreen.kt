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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composeunstyled.Text
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.spotube.millennium.theme.MillenniumTheme
import org.spotube.millennium.theme.millenniumSurface
import org.spotube.spotube.core.ui.theming.AppTheme
import org.spotube.spotube.core.ui.theming.appPanelBrush
import spotube.composeapp.generated.resources.*

@Composable
fun LibraryStatisticsScreen(viewModel: LibraryStatisticsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        LibraryStatisticsState.Loading -> Unit
        LibraryStatisticsState.Empty -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(Res.string.statistics_empty),
                style = AppTheme.typography.bodyMedium,
                color = AppTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        is LibraryStatisticsState.Loaded -> StatisticsContent(current)
    }
}

@Composable
private fun StatisticsContent(state: LibraryStatisticsState.Loaded) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryTile(stringResource(Res.string.statistics_listens), state.totalListens, Modifier.weight(1f))
                SummaryTile(stringResource(Res.string.statistics_minutes), state.totalMinutes, Modifier.weight(1f))
                SummaryTile(stringResource(Res.string.statistics_unique_tracks), state.uniqueTracks, Modifier.weight(1f))
            }
        }
        if (state.topTracks.isNotEmpty()) {
            item { SectionTitle(stringResource(Res.string.statistics_top_tracks)) }
            itemsIndexed(state.topTracks) { index, row -> RankedRow(index + 1, row) }
        }
        if (state.topArtists.isNotEmpty()) {
            item { SectionTitle(stringResource(Res.string.statistics_top_artists)) }
            itemsIndexed(state.topArtists) { index, row -> RankedRow(index + 1, row) }
        }
        item { SectionTitle(stringResource(Res.string.statistics_recent)) }
        itemsIndexed(state.recent) { _, row -> RecentRow(row) }
    }
}

@Composable
private fun SummaryTile(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .millenniumSurface(
                background = appPanelBrush(),
                shape = RoundedCornerShape(10.dp),
                borderColor = MillenniumTheme.colors.border,
                borderWidth = 1.dp
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(value.toString(), style = AppTheme.typography.titleLarge, color = AppTheme.colors.onSurface, maxLines = 1)
        Text(label, style = AppTheme.typography.labelMedium, color = AppTheme.colors.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        style = AppTheme.typography.titleMedium,
        color = AppTheme.colors.onSurface
    )
}

@Composable
private fun RankedRow(position: Int, row: StatisticsRankedRow) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            position.toString(),
            modifier = Modifier.width(28.dp),
            style = AppTheme.typography.labelLarge,
            color = AppTheme.colors.primary
        )
        Column(Modifier.weight(1f)) {
            Text(row.name, style = AppTheme.typography.bodyMedium, color = AppTheme.colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.subtitle != null) {
                Text(row.subtitle, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            stringResource(Res.string.statistics_plays, row.plays, row.minutes),
            style = AppTheme.typography.labelSmall,
            color = AppTheme.colors.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun RecentRow(row: StatisticsRecentRow) {
    Column(Modifier.fillMaxWidth()) {
        Text(row.title, style = AppTheme.typography.bodyMedium, color = AppTheme.colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (row.skipped) {
                stringResource(Res.string.statistics_recent_skipped, row.playedAt, row.minutes)
            } else {
                stringResource(Res.string.statistics_recent_entry, row.playedAt, row.minutes)
            },
            style = AppTheme.typography.bodySmall,
            color = AppTheme.colors.onSurfaceVariant,
            maxLines = 1
        )
        if (row.artists.isNotEmpty()) {
            Text(row.artists, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
