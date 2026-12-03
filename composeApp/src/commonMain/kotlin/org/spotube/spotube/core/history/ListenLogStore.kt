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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use

/**
 * Append-only listening log: `<data dir>/history/listens.jsonl`, one [ListenRecord] per line.
 *
 * Unreadable lines (for example a line cut short by a crash) are skipped on read, and an append
 * first terminates such a line so it cannot swallow the next record. The play in progress is
 * kept in `listens.pending.json` while paused, so it survives the app being killed in the
 * background; [recoverPending] moves it into the log on the next start.
 */
class ListenLogStore(
    dataDir: String,
    private val fileSystem: FileSystem = FileSystem.SYSTEM) {

    private val dir: Path = "$dataDir/history".toPath()
    private val logPath: Path = dir / "listens.jsonl"
    private val pendingPath: Path = dir / "listens.pending.json"
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _revision = MutableStateFlow(0L)

    /** Bumped after every change to the log, so readers know when to reload. */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    suspend fun append(records: List<ListenRecord>) {
        if (records.isEmpty()) return
        mutex.withLock {
            withContext(Dispatchers.IO) { appendLocked(records) }
        }
        _revision.update { it + 1 }
    }

    /** Every readable record, in the order it was written. */
    suspend fun readAll(): List<ListenRecord> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!fileSystem.exists(logPath)) return@withContext emptyList()
            val records = ArrayList<ListenRecord>()
            fileSystem.source(logPath).buffer().use { source ->
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    if (line.isBlank()) continue
                    runCatching { json.decodeFromString<ListenRecord>(line) }
                        .getOrNull()
                        ?.let(records::add)
                }
            }
            records
        }
    }

    /** Remembers [record] as the play in progress, or forgets it when null. */
    suspend fun savePending(record: ListenRecord?) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                if (record == null) {
                    fileSystem.delete(pendingPath, mustExist = false)
                } else {
                    fileSystem.createDirectories(dir)
                    val text = json.encodeToString(ListenRecord.serializer(), record)
                    fileSystem.write(pendingPath) { writeUtf8(text) }
                }
            }
        }
    }

    /** Moves a play left over from the previous run into the log. */
    suspend fun recoverPending() {
        val recovered = mutex.withLock {
            withContext(Dispatchers.IO) {
                if (!fileSystem.exists(pendingPath)) return@withContext false
                val text = runCatching { fileSystem.read(pendingPath) { readUtf8() } }.getOrNull()
                val record = text?.let { runCatching { json.decodeFromString<ListenRecord>(it) }.getOrNull() }
                if (record != null) appendLocked(listOf(record))
                fileSystem.delete(pendingPath, mustExist = false)
                record != null
            }
        }
        if (recovered) _revision.update { it + 1 }
    }

    private fun appendLocked(records: List<ListenRecord>) {
        fileSystem.createDirectories(dir)
        val needsNewline = endsWithoutNewline()
        fileSystem.appendingSink(logPath).buffer().use { sink ->
            if (needsNewline) sink.writeUtf8("\n")
            for (record in records) {
                sink.writeUtf8(json.encodeToString(ListenRecord.serializer(), record))
                sink.writeUtf8("\n")
            }
        }
    }

    private fun endsWithoutNewline(): Boolean {
        if (!fileSystem.exists(logPath)) return false
        val size = fileSystem.metadata(logPath).size ?: return false
        if (size == 0L) return false
        val last = ByteArray(1)
        fileSystem.openReadOnly(logPath).use { handle -> handle.read(size - 1, last, 0, 1) }
        return last[0] != '\n'.code.toByte()
    }
}
