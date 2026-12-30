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
            val exportEvents = mutableListOf<ProgressEvent>()
            val exportStart = System.nanoTime()
            val exportResult = sourceService.exportToUri(
                uri = uri,
                passphrase = "bench-passphrase".toCharArray(),
                scope = BackupScope.APP,
                singleAccountId = null,
                includeCookies = false,
                onProgress = { exportEvents += ProgressEvent(it.phase, it.fraction, System.nanoTime()) },
            )
            val exportEnd = System.nanoTime()
            val exportMs = (exportEnd - exportStart) / 1_000_000L
            assertTrue("export failed: $exportResult", exportResult is AppResult.Success)
            val payloadBytes = file.length()
            sourceDb.close()

            val targetDb = Room.inMemoryDatabaseBuilder(context, MuseHubDatabase::class.java).build()
            val targetVault = BackupBenchmarkFixture.freshVault(context)
            val targetService = BackupService(context, targetDb, targetVault, ApprovalLevelCache())
            val importEvents = mutableListOf<ProgressEvent>()
            val importStart = System.nanoTime()
            val importResult = targetService.importFromUri(
                uri = uri,
                passphrase = "bench-passphrase".toCharArray(),
                mode = RestoreMode.MERGE,
                onProgress = { importEvents += ProgressEvent(it.phase, it.fraction, System.nanoTime()) },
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
            assertExportProgress(exportEvents)
            assertImportProgress(importEvents)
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

    private data class ProgressEvent(val phase: BackupPhase, val fraction: Float?, val nanos: Long)

    private fun assertExportProgress(events: List<ProgressEvent>) {
        val phases = events.map { it.phase }.toSet()
        listOf(
            BackupPhase.SNAPSHOT,
            BackupPhase.SERIALIZE,
            BackupPhase.ENCRYPT,
            BackupPhase.WRITE,
        ).forEach { assertTrue("Missing export phase $it", it in phases) }
        events.forEach { event ->
            event.fraction?.let { assertTrue("Fraction out of range: $it", it in 0f..1f) }
        }
        val writeFractions = events.filter { it.phase == BackupPhase.WRITE }.mapNotNull { it.fraction }
        assertTrue("Missing WRITE fractions", writeFractions.isNotEmpty())
        assertEquals(1f, writeFractions.last(), 0.0001f)
        assertNonDecreasing(writeFractions)
    }

    private fun assertImportProgress(events: List<ProgressEvent>) {
        val phases = events.map { it.phase }.toSet()
        listOf(
            BackupPhase.READ,
            BackupPhase.DECRYPT,
            BackupPhase.PARSE,
            BackupPhase.PLAN,
            BackupPhase.APPLY_DB,
            BackupPhase.APPLY_SECRETS,
        ).forEach { assertTrue("Missing import phase $it", it in phases) }
        events.forEach { event ->
            event.fraction?.let { assertTrue("Fraction out of range: $it", it in 0f..1f) }
        }
        val dbFractions = events.filter { it.phase == BackupPhase.APPLY_DB }.mapNotNull { it.fraction }
        assertTrue("Missing APPLY_DB fractions", dbFractions.isNotEmpty())
        assertEquals(1f, dbFractions.last(), 0.0001f)
        assertNonDecreasing(dbFractions)
        events.groupBy { it.phase }.forEach { (_, phaseEvents) ->
            assertNonDecreasing(phaseEvents.mapNotNull { it.fraction })
        }
    }

    private fun assertNonDecreasing(fractions: List<Float>) {
        for (i in 1 until fractions.size) {
            assertTrue(
                "Fractions decreased: ${fractions[i - 1]} -> ${fractions[i]}",
                fractions[i] >= fractions[i - 1],
            )
        }
    }

    private fun recordPhases(
        operation: BackupOperation,
        events: List<ProgressEvent>,
        endNanos: Long,
        samples: MutableMap<Pair<BackupOperation, BackupPhase>, MutableList<Long>>,
    ) {
        val seen = mutableSetOf<BackupPhase>()
        events.forEachIndexed { index, event ->
            if (!seen.add(event.phase)) return@forEachIndexed
            val end = events.drop(index + 1).firstOrNull { it.phase != event.phase }?.nanos ?: endNanos
            val durationMs = (end - event.nanos) / 1_000_000L
            samples.getOrPut(operation to event.phase) { mutableListOf() } += durationMs
        }
    }

    private fun median(values: List<Long>): Long {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
