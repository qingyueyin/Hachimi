package com.qing.hachimi.desktop.experiment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.util.concurrent.atomic.AtomicInteger

class ExperimentRunnerTest {

    private fun quietOut() = PrintStream(ByteArrayOutputStream())

    @Test
    fun `consecutive -460 pauses and reports remaining songs`() {
        val dir = tempDir()
        try {
            val outcomes = listOf(
                okOutcome(1),
                riskOutcome(),
                riskOutcome(),
                riskOutcome(),
                okOutcome(5),
            )
            val fetched = AtomicInteger(0)
            val config = runConfig(dir, songs = listOf(1L, 2L, 3L, 4L, 5L))
            val journal = ExperimentJournal(config.eventsFile)
            val result = try {
                ExperimentRunner(
                    config = config,
                    fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                    downloader = writingDownloader(),
                    journal = journal,
                    sleeper = {},
                    out = quietOut(),
                ).run()
            } finally {
                journal.close()
            }

            assertEquals(4, result.summary.attempted)
            assertEquals(1, result.summary.remaining)
            assertEquals(3, result.summary.riskControlCount)
            assertEquals(2, result.summary.firstRiskControlSeq)
            assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL.wire, result.summary.stopReason)
            assertEquals(1, result.summary.pauseCount)
            assertTrue(result.summary.pauseDurationMs >= 0)
            assertEquals(1, result.summary.succeeded)
            assertEquals(3, result.summary.failed)

            val lines = config.eventsFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            assertEquals(4, lines.size)
            assertEquals(4, journal.readAll().size)
            assertTrue(config.summaryFile.isFile)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `download failures are classified`() {
        val dir = tempDir()
        try {
            val config = runConfig(dir, songs = listOf(7L))
            val journal = ExperimentJournal(config.eventsFile)
            val result = try {
                ExperimentRunner(
                    config = config,
                    fetcher = LinkFetcher { okOutcome(7) },
                    downloader = SongDownloader { _, _, _ ->
                        DownloadOutcome(false, 403, 0, 3, null, "HTTP 403", FailureCategories.DOWNLOAD_HTTP)
                    },
                    journal = journal,
                    sleeper = {},
                    out = quietOut(),
                ).run()
            } finally {
                journal.close()
            }

            assertEquals(1, result.summary.failed)
            assertEquals(0, result.summary.succeeded)
            assertEquals(mapOf(FailureCategories.DOWNLOAD_HTTP to 1), result.summary.failureCounts)
            val record = journal.readAll().single()
            assertEquals("failed", record.downloadStatus)
            assertEquals(403, record.downloadHttpCode)
            assertNull(record.file)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `login required stops immediately when cookies are in use`() {
        val dir = tempDir()
        try {
            val outcomes = listOf(okOutcome(1), loginOutcome(), okOutcome(3))
            val fetched = AtomicInteger(0)
            val config = runConfig(dir, songs = listOf(1L, 2L, 3L), stopOnLoginRequired = true)
            val journal = ExperimentJournal(config.eventsFile)
            val result = try {
                ExperimentRunner(
                    config = config,
                    fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                    downloader = writingDownloader(),
                    journal = journal,
                    sleeper = {},
                    out = quietOut(),
                ).run()
            } finally {
                journal.close()
            }

            assertEquals(2, result.summary.attempted)
            assertEquals(1, result.summary.remaining)
            assertEquals(StopDecision.LOGIN_REQUIRED.wire, result.summary.stopReason)
            assertEquals(0, result.summary.pauseCount)
            assertEquals(mapOf(FailureCategories.LOGIN_REQUIRED to 1), result.summary.failureCounts)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `anonymous run continues past login messages`() {
        val dir = tempDir()
        try {
            val outcomes = listOf(loginOutcome(), okOutcome(2))
            val fetched = AtomicInteger(0)
            val config = runConfig(dir, songs = listOf(1L, 2L), stopOnLoginRequired = false)
            val journal = ExperimentJournal(config.eventsFile)
            val result = try {
                ExperimentRunner(
                    config = config,
                    fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                    downloader = writingDownloader(),
                    journal = journal,
                    sleeper = {},
                    out = quietOut(),
                ).run()
            } finally {
                journal.close()
            }

            assertEquals(2, result.summary.attempted)
            assertEquals("completed", result.summary.stopReason)
            assertEquals(1, result.summary.failed)
            assertEquals(1, result.summary.succeeded)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `cdn downloads never exceed three at a time`() {
        val dir = tempDir()
        try {
            val songs = (1L..6L).toList()
            val outcomes = songs.map { okOutcome(it) }
            val fetched = AtomicInteger(0)
            val concurrent = AtomicInteger(0)
            val maxConcurrent = AtomicInteger(0)
            val config = runConfig(dir, songs = songs)
            val journal = ExperimentJournal(config.eventsFile)
            val result = try {
                ExperimentRunner(
                    config = config,
                    fetcher = LinkFetcher { outcomes[fetched.getAndIncrement()] },
                    downloader = SongDownloader { songId, url, audioDir ->
                        val now = concurrent.incrementAndGet()
                        maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                        try {
                            Thread.sleep(25)
                            if (!audioDir.exists()) audioDir.mkdirs()
                            val file = File(audioDir, "$songId${HttpSongDownloader.extensionOf(url)}")
                            file.writeText("x", Charsets.UTF_8)
                            DownloadOutcome(true, 200, 1, 25, file, null, null)
                        } finally {
                            concurrent.decrementAndGet()
                        }
                    },
                    journal = journal,
                    sleeper = {},
                    out = quietOut(),
                ).run()
            } finally {
                journal.close()
            }

            assertEquals(6, result.summary.succeeded)
            assertTrue("并发峰值 ${maxConcurrent.get()} 超过 3", maxConcurrent.get() <= 3)
            assertTrue("并发没有真正重叠，测不到上限", maxConcurrent.get() >= 2)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `interval is applied between fetches`() {
        val dir = tempDir()
        try {
            var now = 0L
            val slept = mutableListOf<Long>()
            val config = runConfig(dir, songs = listOf(1L, 2L, 3L)).copy(intervalMs = 1_000)
            val journal = ExperimentJournal(config.eventsFile)
            try {
                ExperimentRunner(
                    config = config,
                    fetcher = LinkFetcher { okOutcome(it) },
                    downloader = writingDownloader(),
                    journal = journal,
                    clock = { now },
                    sleeper = { ms ->
                        slept += ms
                        now += ms
                    },
                    out = quietOut(),
                ).run()
            } finally {
                journal.close()
            }

            assertEquals(listOf(1_000L, 1_000L), slept)
        } finally {
            dir.deleteRecursively()
        }
    }
}
