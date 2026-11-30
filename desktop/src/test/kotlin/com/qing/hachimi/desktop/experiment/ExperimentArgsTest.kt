package com.qing.hachimi.desktop.experiment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ExperimentArgsTest {

    @Test
    fun `defaults match the experiment protocol`() {
        val args = ExperimentArgs.parse(arrayOf("--experiment", "--self-test"))
        assertEquals(1_000L, args.intervalMs)
        assertEquals(3, args.maxConsecutive460)
        assertTrue(args.selfTest)
    }

    @Test
    fun `parses the full command line`() {
        val args = ExperimentArgs.parse(
            arrayOf(
                "--experiment", "--songs", "songs.txt", "--cookies", "cookies.json",
                "--out", "out", "--interval-ms", "0", "--limit", "200", "--label", "B",
                "--max-consecutive-460", "1", "--dry-run",
            )
        )
        assertEquals("songs.txt", args.songsFile?.path)
        assertEquals("cookies.json", args.cookiesFile?.path)
        assertEquals("out", args.outDir?.path)
        assertEquals(0L, args.intervalMs)
        assertEquals(200, args.limit)
        assertEquals("B", args.label)
        assertEquals(1, args.maxConsecutive460)
        assertTrue(args.dryRun)
    }

    @Test
    fun `songs and out are required for a run`() {
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--songs", "songs.txt")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--out", "out")) }
    }

    @Test
    fun `rejects malformed numbers and unknown flags`() {
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--interval-ms", "-1")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--interval-ms", "x")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--limit", "0")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--max-consecutive-460", "0")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--label", " ")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--unknown")) }
    }

    @Test
    fun `missing flag value is a usage error`() {
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--songs")) }
        expectUsage { ExperimentArgs.parse(arrayOf("--experiment", "--songs", "--out", "out")) }
    }

    @Test
    fun `validateFiles reports missing inputs`() {
        val args = ExperimentArgs.parse(arrayOf("--experiment", "--songs", "nope.txt", "--out", "out"))
        try {
            args.validateFiles()
            fail("missing songs file should fail")
        } catch (e: UsageException) {
            assertTrue(e.message!!.contains("不存在"))
        }
    }

    private fun expectUsage(block: () -> Unit) {
        try {
            block()
            fail("expected UsageException")
        } catch (_: UsageException) {
            // expected
        }
    }
}
