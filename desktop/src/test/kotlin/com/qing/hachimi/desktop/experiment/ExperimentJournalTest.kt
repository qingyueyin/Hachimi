package com.qing.hachimi.desktop.experiment

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExperimentJournalTest {

    @Test
    fun `each record is flushed before close`() {
        val dir = tempDir()
        try {
            val file = File(dir, "events.jsonl")
            val journal = ExperimentJournal(file)
            journal.write(sampleRecord(1, ok = true))
            journal.write(sampleRecord(2, ok = false, category = FailureCategories.NO_URL))

            val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            assertEquals(2, lines.size)
            val first = Json.decodeFromString<SongRecord>(lines[0])
            assertEquals(1, first.seq)
            assertEquals("ok", first.downloadStatus)
            val second = Json.decodeFromString<SongRecord>(lines[1])
            assertEquals(FailureCategories.NO_URL, second.failureCategory)

            journal.close()
            assertEquals(2, journal.readAll().size)
            assertTrue(file.readText(Charsets.UTF_8).endsWith("\n"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `a new journal truncates the previous run`() {
        val dir = tempDir()
        try {
            val file = File(dir, "events.jsonl")
            file.writeText("stale\n", Charsets.UTF_8)
            ExperimentJournal(file).use { it.write(sampleRecord(1, ok = true)) }
            val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            assertEquals(1, lines.size)
            assertFalse(lines[0].contains("stale"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `records omit null fields`() {
        val dir = tempDir()
        try {
            val file = File(dir, "events.jsonl")
            ExperimentJournal(file).use { it.write(sampleRecord(1, ok = true)) }
            val line = file.readText(Charsets.UTF_8).trim()
            assertFalse(line.contains("\"failureCategory\""))
            assertTrue(line.contains("\"downloadStatus\":\"ok\""))
        } finally {
            dir.deleteRecursively()
        }
    }
}
