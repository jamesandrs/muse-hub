package com.bidunnn.musehub.core.webviewengine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.DownloadSource
import com.bidunnn.musehub.core.database.DownloadStatsDao
import com.bidunnn.musehub.core.database.DownloadStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
class SafDownloadWriter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadStatsDao,
) {
    suspend fun saveBytes(
        accountId: String,
        rawFilename: String?,
        mimeType: String,
        bytes: ByteArray,
        source: DownloadSource,
    ): AppResult<DownloadRecordEntity> = withContext(Dispatchers.IO) {
        val existing = downloadDao.observeDownloads().first().map { it.filename }.toSet()
        val filename = DownloadFilenameSanitizer.resolveFilename(
            contentDisposition = rawFilename?.let { "filename=$it" },
            url = "",
            mimeType = mimeType,
            existingNames = existing,
        )
        val id = UUID.randomUUID().toString()
        val uri = insertPending(filename, mimeType)
            ?: return@withContext AppResult.Failure(AppError.Io("Unable to create download entry"))
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("OutputStream unavailable")
            markComplete(uri)
            val rec = DownloadRecordEntity(
                id = id,
                accountId = accountId,
                filename = filename,
                mimeType = mimeType,
                bytesTotal = bytes.size.toLong(),
                bytesLoaded = bytes.size.toLong(),
                safUri = uri.toString(),
                sourceKind = source,
                status = DownloadStatus.COMPLETE,
                createdAtMs = System.currentTimeMillis(),
            )
            downloadDao.upsertDownload(rec)
            AppResult.Success(rec)
        } catch (e: Exception) {
            context.contentResolver.delete(uri, null, null)
            AppResult.Failure(AppError.Io("Download write failed", e))
        }
    }

    suspend fun downloadHttps(
        accountId: String,
        url: String,
        userAgent: String,
        cookieHeader: String?,
        contentDisposition: String?,
        mimeType: String,
    ): AppResult<DownloadRecordEntity> = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) {
            return@withContext AppResult.Failure(AppError.Security("Refusing non-HTTPS download"))
        }
        val existing = downloadDao.observeDownloads().first().map { it.filename }.toSet()
        val filename = DownloadFilenameSanitizer.resolveFilename(contentDisposition, url, mimeType, existing)
        val id = UUID.randomUUID().toString()
        val uri = insertPending(filename, mimeType)
            ?: return@withContext AppResult.Failure(AppError.Io("Unable to create download entry"))
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", userAgent)
            if (!cookieHeader.isNullOrBlank()) setRequestProperty("Cookie", cookieHeader)
        }
        try {
            conn.connect()
            if (conn.responseCode !in 200..299) {
                context.contentResolver.delete(uri, null, null)
                return@withContext AppResult.Failure(AppError.Network("Download HTTP ${conn.responseCode}"))
            }
            val total = conn.contentLengthLong.coerceAtLeast(0L)
            val record = DownloadRecordEntity(
                id = id,
                accountId = accountId,
                filename = filename,
                mimeType = mimeType,
                bytesTotal = total,
                bytesLoaded = 0L,
                safUri = uri.toString(),
                sourceKind = DownloadSource.HTTP,
                status = DownloadStatus.RUNNING,
                createdAtMs = System.currentTimeMillis(),
            )
            downloadDao.upsertDownload(record)
            var loaded = 0L
            conn.inputStream.use { input ->
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        loaded += n
                    }
                } ?: error("OutputStream unavailable")
            }
            markComplete(uri)
            val done = record.copy(bytesLoaded = loaded, bytesTotal = if (total > 0) total else loaded, status = DownloadStatus.COMPLETE)
            downloadDao.upsertDownload(done)
            AppResult.Success(done)
        } catch (e: Exception) {
            context.contentResolver.delete(uri, null, null)
            AppResult.Failure(AppError.Io("HTTPS download failed", e))
        } finally {
            conn.disconnect()
        }
    }

    private fun insertPending(filename: String, mimeType: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Muse Hub")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        return context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
    }

    private fun markComplete(uri: Uri) {
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        context.contentResolver.update(uri, done, null, null)
    }
}
