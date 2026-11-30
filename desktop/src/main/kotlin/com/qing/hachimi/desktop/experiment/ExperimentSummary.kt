package com.qing.hachimi.desktop.experiment

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ExperimentSummary(
    val label: String? = null,
    val quality: String,
    val startedAt: String,
    val finishedAt: String,
    val totalDurationMs: Long,
    val total: Int,
    val attempted: Int,
    val succeeded: Int,
    val failed: Int,
    val riskControlCount: Int,
    val firstRiskControlSeq: Int? = null,
    val pauseCount: Int,
    val pauseDurationMs: Long,
    val remaining: Int,
    val stopReason: String,
    val failureCounts: Map<String, Int> = emptyMap(),
)

object ExperimentSummaryCalculator {

    fun compute(
        records: List<SongRecord>,
        plannedTotal: Int,
        label: String?,
        quality: String,
        startedAt: String,
        finishedAt: String,
        totalDurationMs: Long,
        pauseCount: Int,
        pauseDurationMs: Long,
        stopReason: String,
    ): ExperimentSummary {
        val succeeded = records.count { it.downloadStatus == "ok" }
        val failureCounts = records
            .mapNotNull { it.failureCategory }
            .groupingBy { it }
            .eachCount()
            .toSortedMap()
        return ExperimentSummary(
            label = label,
            quality = quality,
            startedAt = startedAt,
            finishedAt = finishedAt,
            totalDurationMs = totalDurationMs,
            total = plannedTotal,
            attempted = records.size,
            succeeded = succeeded,
            failed = records.size - succeeded,
            riskControlCount = records.count { it.is460 },
            firstRiskControlSeq = records.asSequence()
                .filter { it.is460 }
                .minOfOrNull { it.seq },
            pauseCount = pauseCount,
            pauseDurationMs = pauseDurationMs,
            remaining = (plannedTotal - records.size).coerceAtLeast(0),
            stopReason = stopReason,
            failureCounts = failureCounts,
        )
    }
}

/** summary.json 的落盘；prettyPrint 便于人工复盘，字段名与日志保持一致。 */
object SummaryWriter {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun write(file: File, summary: ExperimentSummary) {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(summary), Charsets.UTF_8)
    }
}
