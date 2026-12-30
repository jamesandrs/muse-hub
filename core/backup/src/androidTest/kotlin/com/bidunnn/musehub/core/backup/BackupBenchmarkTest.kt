package com.bidunnn.musehub.core.backup

import android.net.Uri
import android.os.Build
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bidunnn.musehub.core.automation.ApprovalLevelCache
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.MuseHubDatabase
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupBenchmarkTest {

    @Test
    fun benchExportImport() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val measured = 3
        val exportTimes = mutableListOf<Long>()
        val importTimes = mutableListOf<Long>()
        val payloadSizes = mutableListOf<Long>()
        val phaseSamples = mutableMapOf<Pair<BackupOperation, BackupPhase>, MutableList<Long>>()

        repeat(measured + 1) { iteration ->
            val file = File(context.cacheDir, "backup-bench-$iteration.mhbak")
            val sourceDb = Room.inMemoryDatabaseBuilder(context, MuseHubDatabase::class.java).build()
            val sourceVault = BackupBenchmarkFixture.freshVault(context)
            BackupBenchmarkFixture.seedSource(sourceDb, sourceVault)
            val sourceService = BackupService(context, sourceDb, sourceVault, ApprovalLevelCache())
            val uri = Uri.fromFile(file)
            val exportEvents = mutableListOf<Pair<BackupPhase, Long>>()
            val exportStart = System.nanoTime()
            val exportResult = sourceService.exportToUri(
                uri = uri,
                passphrase = "bench-passphrase".toCharArray(),
                scope = BackupScope.APP,
                singleAccountId = null,
                includeCookies = false,
                onProgress = { exportEvents += it.phase to System.nanoTime() },
            )
            val exportEnd = System.nanoTime()
            val exportMs = (exportEnd - exportStart) / 1_000_000L
            assertTrue("export failed: $exportResult", exportResult is AppResult.Success)
            val payloadBytes = file.length()
            sourceDb.close()

            val targetDb = Room.inMemoryDatabaseBuilder(context, MuseHubDatabase::class.java).build()
            val targetVault = BackupBenchmarkFixture.freshVault(context)
            val targetService = BackupService(context, targetDb, targetVault, ApprovalLevelCache())
            val importEvents = mutableListOf<Pair<BackupPhase, Long>>()
            val importStart = System.nanoTime()
            val importResult = targetService.importFromUri(
                uri = uri,
                passphrase = "bench-passphrase".toCharArray(),
                mode = RestoreMode.MERGE,
                onProgress = { importEvents += it.phase to System.nanoTime() },
            )
            val importEnd = System.nanoTime()
            val importMs = (importEnd - importStart) / 1_000_000L
            assertTrue("import failed: $importResult", importResult is AppResult.Success)
            val summary = (importResult as AppResult.Success).value
            assertEquals(
                RestoreSummary(
                    accountsAdded = BackupBenchmarkFixture.ACCOUNT_COUNT,
                    rulesAdded = BackupBenchmarkFixture.RULE_COUNT,
                    droppedBlockedRules = 0,
                    scope = BackupScope.APP,
                ),
                summary,
            )
            assertEquals(
                BackupBenchmarkFixture.TUNNEL_COUNT,
                targetVault.getAll(BackupBenchmarkFixture.secretRefs.toSet()).getOrNull()?.size,
            )
            targetDb.close()
            file.delete()

            if (iteration > 0) {
                exportTimes += exportMs
                importTimes += importMs
                payloadSizes += payloadBytes
                recordPhases(BackupOperation.EXPORT, exportEvents, exportEnd, phaseSamples)
                recordPhases(BackupOperation.IMPORT, importEvents, importEnd, phaseSamples)
            }
        }

        val line = String.format(
            Locale.US,
            "BACKUP_BENCH payload_bytes=%d export_ms=%d import_ms=%d rows=%d secrets=%d device=%s api=%d",
            median(payloadSizes),
            median(exportTimes),
            median(importTimes),
            BackupBenchmarkFixture.TOTAL_ROWS,
            BackupBenchmarkFixture.TUNNEL_COUNT,
            Build.MODEL,
            Build.VERSION.SDK_INT,
        )
        println(line)
        phaseSamples.entries
            .sortedWith(compareBy({ it.key.first.ordinal }, { it.key.second.ordinal }))
            .forEach { (key, samples) ->
                println("BACKUP_BENCH_PHASE op=${key.first} phase=${key.second} median_ms=${median(samples)}")
            }
    }

    private fun recordPhases(
        operation: BackupOperation,
        events: List<Pair<BackupPhase, Long>>,
        endNanos: Long,
        samples: MutableMap<Pair<BackupOperation, BackupPhase>, MutableList<Long>>,
    ) {
        events.forEachIndexed { index, (phase, startNanos) ->
            val end = events.getOrNull(index + 1)?.second ?: endNanos
            val durationMs = (end - startNanos) / 1_000_000L
            samples.getOrPut(operation to phase) { mutableListOf() } += durationMs
        }
    }

    private fun median(values: List<Long>): Long {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
