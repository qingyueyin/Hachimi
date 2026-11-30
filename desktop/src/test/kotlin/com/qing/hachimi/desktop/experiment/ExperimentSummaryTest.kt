package com.qing.hachimi.desktop.experiment

import org.junit.Assert.assertEquals
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ExperimentSummaryTest {

    private fun summary(
        records: List<SongRecord>,
        planned: Int = 5,
        pauseCount: Int = 0,
        stopReason: String = "completed",
    ) = ExperimentSummaryCalculator.compute(
        records = records,
        plannedTotal = planned,
        label = "A",
        quality = ExperimentArgs.QUALITY,
        startedAt = "start",
        finishedAt = "finish",
        totalDurationMs = 42,
        pauseCount = pauseCount,
        pauseDurationMs = 7,
        stopReason = stopReason,
    )

    @Test
    fun `counts successes failures and risk control`() {
        val result = summary(
            listOf(
                sampleRecord(1, ok = true),
                sampleRecord(2, ok = false, is460 = true, category = FailureCategories.RISK_CONTROL),
                sampleRecord(3, ok = false, category = FailureCategories.DOWNLOAD_HTTP),
            )
        )
        assertEquals(5, result.total)
        assertEquals(3, result.attempted)
        assertEquals(1, result.succeeded)
        assertEquals(2, result.failed)
        assertEquals(1, result.riskControlCount)
        assertEquals(2, result.firstRiskControlSeq)
        assertEquals(2, result.remaining)
        assertEquals(mapOf(FailureCategories.RISK_CONTROL to 1, FailureCategories.DOWNLOAD_HTTP to 1), result.failureCounts)
    }

    @Test
    fun `first risk control sequence is the minimum seq`() {
        val result = summary(
            listOf(
                sampleRecord(4, ok = false, is460 = true, category = FailureCategories.RISK_CONTROL),
                sampleRecord(9, ok = false, is460 = true, category = FailureCategories.RISK_CONTROL),
            )
        )
        assertEquals(4, result.firstRiskControlSeq)
        assertEquals(2, result.riskControlCount)
    }

    @Test
    fun `no risk control leaves first sequence empty`() {
        val result = summary(listOf(sampleRecord(1, ok = true)))
        assertNull(result.firstRiskControlSeq)
        assertEquals(0, result.riskControlCount)
    }

    @Test
    fun `remaining is never negative`() {
        val records = (1..4).map { sampleRecord(it, ok = true) }
        val result = summary(records, planned = 2)
        assertEquals(0, result.remaining)
        assertEquals(4, result.attempted)
    }

    @Test
    fun `pause fields and stop reason are carried through`() {
        val result = summary(emptyList(), planned = 3, pauseCount = 1, stopReason = "consecutive_risk_control")
        assertEquals(1, result.pauseCount)
        assertEquals(7L, result.pauseDurationMs)
        assertEquals("consecutive_risk_control", result.stopReason)
        assertEquals(3, result.remaining)
    }

    @Test
    fun `summary writer creates a parseable json file`() {
        val dir = tempDir()
        try {
            val file = File(dir, "summary.json")
            val result = summary(listOf(sampleRecord(1, ok = true)))
            SummaryWriter.write(file, result)
            val text = file.readText(Charsets.UTF_8)
            val parsed = Json.decodeFromString<ExperimentSummary>(text)
            assertEquals("completed", parsed.stopReason)
            assertEquals(1, parsed.succeeded)
            assertEquals(5, parsed.total)
        } finally {
            dir.deleteRecursively()
        }
    }
}
