package com.openminis.app.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [urun-v2 · 13] GitHub koşu ayrıştırıcısı testi.
 *
 * GitHub yanıtı bir sözleşme değil, bir alışkanlık: alan adları değişebilir,
 * `conclusion` bitmemiş koşuda **null** gelir (string değil — JSON null).
 * Ayrıştırıcının işi bu üç durumda da çökmemek ve ekrana yalan yazmamak.
 */
class GitHubRunsTest {

    private val sample = """
    {
      "total_count": 3,
      "workflow_runs": [
        {
          "id": 1234,
          "name": "APK",
          "head_branch": "entegrasyon/urun-v2",
          "event": "push",
          "status": "completed",
          "conclusion": "success",
          "created_at": "2026-12-05T01:00:00Z",
          "run_started_at": "2026-12-05T01:00:05Z",
          "updated_at": "2026-12-05T01:42:05Z",
          "html_url": "https://github.com/x/y/actions/runs/1234"
        },
        {
          "id": 1235,
          "name": "Audit",
          "head_branch": "feat/x",
          "event": "pull_request",
          "status": "in_progress",
          "conclusion": null,
          "created_at": "2026-12-05T02:00:00Z",
          "run_started_at": "2026-12-05T02:00:10Z",
          "updated_at": "2026-12-05T02:03:10Z",
          "html_url": "https://github.com/x/y/actions/runs/1235"
        },
        {
          "id": null,
          "name": "Bozuk",
          "status": "completed"
        }
      ]
    }
    """.trimIndent()

    @Test
    fun `uc kosunun ikisi okunur biri atlanir`() {
        val parsed = GitHubRuns.parse(sample)
        assertEquals(2, parsed.runs.size)
        assertEquals(1, parsed.skipped)
    }

    @Test
    fun `bitmis kosunun durumu conclusion`() {
        val run = GitHubRuns.parse(sample).runs[0]
        assertTrue(run.finished)
        assertEquals("success", run.stateKey)
        assertEquals("entegrasyon/urun-v2", run.branch)
        assertEquals(1234L, run.id)
    }

    @Test
    fun `bitmemis kosuda conclusion null - durum in_progress`() {
        val run = GitHubRuns.parse(sample).runs[1]
        assertFalse(run.finished)
        assertEquals("", run.conclusion)
        assertEquals("in_progress", run.stateKey)
    }

    @Test
    fun `bos govde bos liste doner istisna atmaz`() {
        assertEquals(0, GitHubRuns.parse("").runs.size)
        assertEquals(0, GitHubRuns.parse("{}").runs.size)
        assertEquals(0, GitHubRuns.parse("[]").runs.size)
        assertEquals(0, GitHubRuns.parse("bozuk json").runs.size)
    }

    @Test
    fun `sure bitmis kosuda baslangic ile bitis arasi`() {
        val run = GitHubRuns.parse(sample).runs[0]
        assertEquals(42 * 60 * 1000L, GitHubRuns.durationMs(run))
    }

    @Test
    fun `sure bitmemis kosuda updated_at'e kadar`() {
        val run = GitHubRuns.parse(sample).runs[1]
        assertEquals(3 * 60 * 1000L, GitHubRuns.durationMs(run))
    }

    @Test
    fun `okunamayan tarihte sure null`() {
        val run = GitHubRuns.WorkflowRun(
            id = 1, name = "x", branch = "", event = "", status = "queued",
            conclusion = "", createdAt = "", startedAt = "", updatedAt = "yok", url = "",
        )
        assertNull(GitHubRuns.durationMs(run))
        assertNull(GitHubRuns.isoToEpochMs("2026-13-99"))
    }

    @Test
    fun `insan dili sure`() {
        assertEquals("42s", GitHubRuns.humanDuration(42_000))
        assertEquals("3m 30s", GitHubRuns.humanDuration(210_000))
        assertEquals("1h 5m", GitHubRuns.humanDuration(3_900_000))
        assertEquals("2d 3h", GitHubRuns.humanDuration(183_600_000))
        assertEquals("0s", GitHubRuns.humanDuration(0))
        assertEquals("—", GitHubRuns.humanDuration(null))
        assertEquals("—", GitHubRuns.humanDuration(-5))
    }
}
