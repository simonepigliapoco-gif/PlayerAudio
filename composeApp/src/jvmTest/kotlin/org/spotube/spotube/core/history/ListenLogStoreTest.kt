package org.spotube.spotube.core.history

import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ListenLogStoreTest {
    private val dataDir: File = Files.createTempDirectory("listen-log").toFile()
    private val logFile = File(dataDir, "history/listens.jsonl")
    private val pendingFile = File(dataDir, "history/listens.pending.json")

    @AfterTest
    fun cleanup() {
        dataDir.deleteRecursively()
    }

    private fun record(title: String, startedAt: Long) =
        ListenRecord(title, title, listOf("Artist"), "Album", 200_000, startedAt, 150_000, true, provider = "youtube.com")

    @Test
    fun appendsAndReadsBackInOrder() = runTest {
        val store = ListenLogStore(dataDir.path)
        assertEquals(emptyList(), store.readAll())

        store.append(listOf(record("a", 1)))
        store.append(listOf(record("b", 2), record("c", 3)))

        assertEquals(listOf("a", "b", "c"), store.readAll().map { it.title })
        assertEquals(3, logFile.readLines().count { it.isNotBlank() })
        assertEquals(2L, store.revision.value)
    }

    @Test
    fun skipsBrokenLinesAndDoesNotGlueTheNextRecordToThem() = runTest {
        val store = ListenLogStore(dataDir.path)
        store.append(listOf(record("a", 1)))
        logFile.appendText("{\"trackId\":\"cut") // a write cut short by a crash

        store.append(listOf(record("b", 2)))

        assertEquals(listOf("a", "b"), store.readAll().map { it.title })
    }

    @Test
    fun recoversThePendingPlayFromThePreviousRun() = runTest {
        ListenLogStore(dataDir.path).savePending(record("paused", 5))
        assertTrue(pendingFile.exists())

        val store = ListenLogStore(dataDir.path)
        store.recoverPending()

        assertEquals(listOf("paused"), store.readAll().map { it.title })
        assertFalse(pendingFile.exists())

        store.recoverPending()
        assertEquals(1, store.readAll().size)
    }

    @Test
    fun clearingThePendingPlayRemovesTheFile() = runTest {
        val store = ListenLogStore(dataDir.path)
        store.savePending(record("p", 1))
        store.savePending(null)
        assertFalse(pendingFile.exists())
    }

    @Test
    fun readsTensOfThousandsOfRecords() = runTest {
        val store = ListenLogStore(dataDir.path)
        store.append((1..30_000).map { record("t${it % 500}", it.toLong()) })
        val all = store.readAll()
        assertEquals(30_000, all.size)
        assertEquals(500, computeListenStats(all).uniqueTracks)
    }
}
