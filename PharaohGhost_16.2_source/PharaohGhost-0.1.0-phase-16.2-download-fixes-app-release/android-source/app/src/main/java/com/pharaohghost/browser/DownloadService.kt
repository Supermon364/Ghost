package com.pharaohghost.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pharaohghost.browser.core.BrowserDatabase
import com.pharaohghost.browser.core.DOWNLOAD_CANCELLED
import com.pharaohghost.browser.core.DOWNLOAD_DONE
import com.pharaohghost.browser.core.DOWNLOAD_FAILED
import com.pharaohghost.browser.core.DOWNLOAD_PAUSED
import com.pharaohghost.browser.core.DOWNLOAD_QUEUED
import com.pharaohghost.browser.core.DOWNLOAD_RUNNING
import com.pharaohghost.browser.core.DownloadCancelledException
import com.pharaohghost.browser.core.DownloadCodec
import com.pharaohghost.browser.core.DownloadControl
import com.pharaohghost.browser.core.DownloadPausedException
import com.pharaohghost.browser.core.DownloadRecord
import com.pharaohghost.browser.core.DownloadSpec
import com.pharaohghost.browser.core.DownloadVerificationException
import com.pharaohghost.browser.core.HttpDownloader
import com.pharaohghost.browser.core.correctedDownloadFileName
import com.pharaohghost.browser.core.correctedDownloadMime
import com.pharaohghost.browser.core.formatBytes
import com.pharaohghost.browser.core.sanitizeDownloadFileName
import com.pharaohghost.browser.core.sha256Hex
import com.pharaohghost.browser.core.writeDataUrlToFile
import java.io.File
import java.util.concurrent.Executors

/**
 * Phase 16.1: foreground service + queue manager for our own
 * download engine. Owner-approved option A: the service (and its
 * progress notification with pause/resume/cancel) exists ONLY while
 * a download is queued or running and stops itself the moment the
 * queue empties — zero idle background consumption. If the user
 * refused the notification permission, downloads still run and
 * progress shows inside the app.
 *
 * Transfer bytes land in an app-private part file first (that is
 * what makes byte-exact pause/resume and segmented download
 * possible); on completion the file is copied to the public
 * Downloads collection via MediaStore, or to the exact SAF location
 * the user picked, and the part file is deleted. No broad storage
 * permission is ever requested.
 */
object DownloadEngineManager {
    private const val MAX_CONCURRENT = 2

    private val lock = Any()
    private val records = mutableListOf<DownloadRecord>()
    private val controls = mutableMapOf<Long, DownloadControl>()
    // Specs (with the in-memory-only session cookie) live here and
    // nowhere else: never in the database, sync, backup or export.
    private val specs = mutableMapOf<Long, DownloadSpec>()
    private val activeIds = mutableSetOf<Long>()
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "pg-download").apply { isDaemon = true }
    }
    private var appContext: Context? = null
    private var initialized = false

    /** UI listener; invoked on a background thread. */
    @Volatile var listener: ((List<DownloadRecord>) -> Unit)? = null

    /** Service hook: refresh/stop the foreground notification. */
    @Volatile var serviceHook: (() -> Unit)? = null

    fun init(context: Context, seed: List<DownloadRecord>) {
        synchronized(lock) {
            appContext = context.applicationContext
            if (initialized) return
            initialized = true
            records.clear()
            // A record left queued/running by a killed process is
            // paused, not lost: its part file is still on disk and
            // resume continues from those bytes.
            records.addAll(seed.map { record ->
                if (record.status == DOWNLOAD_RUNNING ||
                    record.status == DOWNLOAD_QUEUED
                ) {
                    record.copy(status = DOWNLOAD_PAUSED)
                } else {
                    record
                }
            })
        }
    }

    /** Service-side init when the UI process state is gone. */
    fun initFromDatabase(context: Context) {
        val seed = runCatching {
            BrowserDatabase(context.applicationContext)
                .loadSnapshot(freshInstall = false).downloads
        }.getOrDefault(emptyList())
        init(context, seed)
    }

    fun snapshot(): List<DownloadRecord> = synchronized(lock) { records.toList() }

    fun hasActiveOrQueued(): Boolean = synchronized(lock) {
        records.any {
            it.status == DOWNLOAD_RUNNING || it.status == DOWNLOAD_QUEUED
        }
    }

    fun activeRecord(): DownloadRecord? = synchronized(lock) {
        records.firstOrNull { it.status == DOWNLOAD_RUNNING }
            ?: records.firstOrNull { it.status == DOWNLOAD_QUEUED }
            ?: records.firstOrNull { it.status == DOWNLOAD_PAUSED }
    }

    private fun partFile(context: Context, id: Long): File =
        File(File(context.filesDir, "downloads"), "$id.part")

    fun partFileFor(id: Long): File? =
        appContext?.let { partFile(it, id) }

    /**
     * Queues a confirmed download. [record] carries display metadata
     * and the optional SAF destination; [spec] carries the transfer
     * details including the in-memory-only cookie.
     */
    fun enqueue(context: Context, record: DownloadRecord, spec: DownloadSpec) {
        init(context, snapshot())
        synchronized(lock) {
            specs[record.id] = spec
            controls[record.id] = DownloadControl()
            val queued = record.copy(
                status = DOWNLOAD_QUEUED, errorMessage = "",
            )
            val index = records.indexOfFirst { it.id == record.id }
            if (index >= 0) records[index] = queued else records.add(0, queued)
        }
        persistAndNotify()
        startService(context)
        schedule()
    }

    /** A blob: file already fetched from the page into its part file. */
    fun enqueueFetchedLocalFile(
        context: Context,
        record: DownloadRecord,
        fetched: File,
    ) {
        init(context, snapshot())
        val target = partFile(context, record.id)
        target.parentFile?.mkdirs()
        if (fetched.absolutePath != target.absolutePath) {
            fetched.copyTo(target, overwrite = true)
            fetched.delete()
        }
        synchronized(lock) {
            controls[record.id] = DownloadControl()
            val queued = record.copy(
                status = DOWNLOAD_QUEUED, errorMessage = "",
                downloadedBytes = target.length(),
                totalBytes = target.length(),
            )
            val index = records.indexOfFirst { it.id == record.id }
            if (index >= 0) records[index] = queued else records.add(0, queued)
        }
        persistAndNotify()
        startService(context)
        schedule()
    }

    fun pause(id: Long) {
        var changed = false
        synchronized(lock) {
            controls[id]?.pauseRequested = true
            val index = records.indexOfFirst { it.id == id }
            if (index >= 0 && records[index].status == DOWNLOAD_QUEUED) {
                records[index] = records[index].copy(status = DOWNLOAD_PAUSED)
                changed = true
            }
        }
        if (changed) persistAndNotify()
    }

    fun resume(context: Context, id: Long) {
        init(context, snapshot())
        synchronized(lock) {
            val index = records.indexOfFirst { it.id == id }
            if (index < 0) return
            val record = records[index]
            if (record.status == DOWNLOAD_RUNNING ||
                record.status == DOWNLOAD_QUEUED ||
                record.status == DOWNLOAD_DONE
            ) {
                return
            }
            controls[id] = DownloadControl()
            if (specs[id] == null) {
                // After a process restart the cookie is gone by design;
                // resume proceeds without it.
                specs[id] = DownloadSpec(
                    url = record.sourceUrl,
                    fileName = record.fileName,
                    mimeType = record.mimeType,
                    expectedSha256 = record.expectedSha256,
                    knownEtag = record.etag,
                )
            }
            records[index] = record.copy(
                status = DOWNLOAD_QUEUED, errorMessage = "",
            )
        }
        persistAndNotify()
        startService(context)
        schedule()
    }

    fun cancel(id: Long) {
        val context = appContext
        var deletePartsNow = false
        synchronized(lock) {
            controls[id]?.cancelRequested = true
            val index = records.indexOfFirst { it.id == id }
            if (index >= 0) {
                deletePartsNow = id !in activeIds
                records[index] = records[index].copy(
                    status = DOWNLOAD_CANCELLED,
                )
            }
        }
        if (deletePartsNow && context != null) deletePartFiles(context, id)
        persistAndNotify()
    }

    fun removeRecord(id: Long) {
        synchronized(lock) {
            records.removeAll { it.id == id }
            specs.remove(id)
            controls.remove(id)
        }
        persistAndNotify()
    }

    /** Deletes the finished file (and any part files) plus the record. */
    fun deleteFileAndRecord(context: Context, record: DownloadRecord) {
        cancel(record.id)
        if (record.destUri.isNotBlank()) {
            runCatching {
                val uri = Uri.parse(record.destUri)
                if (uri.scheme == "file") {
                    uri.path?.let { File(it).delete() }
                } else {
                    context.contentResolver.delete(uri, null, null)
                }
            }
        }
        deletePartFiles(context, record.id)
        removeRecord(record.id)
    }

    private fun deletePartFiles(context: Context, id: Long) {
        val part = partFile(context, id)
        runCatching { part.delete() }
        HttpDownloader.segmentPartFiles(part).forEach {
            runCatching { it.delete() }
        }
    }

    private fun schedule() {
        val toStart = mutableListOf<Long>()
        synchronized(lock) {
            for (record in records) {
                if (activeIds.size + toStart.size >= MAX_CONCURRENT) break
                if (record.status == DOWNLOAD_QUEUED &&
                    record.id !in activeIds
                ) {
                    toStart.add(record.id)
                    activeIds.add(record.id)
                }
            }
        }
        toStart.forEach { id -> executor.execute { runDownload(id) } }
        serviceHook?.invoke()
    }

    private fun update(id: Long, transform: (DownloadRecord) -> DownloadRecord) {
        synchronized(lock) {
            val index = records.indexOfFirst { it.id == id }
            if (index >= 0) records[index] = transform(records[index])
        }
    }

    private fun runDownload(id: Long) {
        val context = appContext ?: run {
            synchronized(lock) { activeIds.remove(id) }
            return
        }
        val record = synchronized(lock) {
            records.firstOrNull { it.id == id }
        } ?: run {
            synchronized(lock) { activeIds.remove(id) }
            return
        }
        val control = synchronized(lock) {
            controls.getOrPut(id) { DownloadControl() }
        }
        update(id) { it.copy(status = DOWNLOAD_RUNNING, errorMessage = "") }
        persistAndNotify()
        val part = partFile(context, id)
        part.parentFile?.mkdirs()
        try {
            val spec = synchronized(lock) { specs[id] }
            val outcomeSha: String
            val outcomeTotal: Long
            val outcomeMime: String
            val outcomeEtag: String
            var suggestedName: String? = null
            when {
                spec?.url?.startsWith("data:", ignoreCase = true) == true -> {
                    // The data: payload travels in the in-memory spec
                    // only; the stored record keeps just "data:<mime>".
                    val (mime, size) = writeDataUrlToFile(spec.url, part)
                    outcomeSha = sha256Hex(part)
                    outcomeTotal = size
                    outcomeMime = mime
                    outcomeEtag = ""
                }
                spec == null && part.isFile && part.length() > 0 &&
                    record.totalBytes == part.length() -> {
                    // blob: bytes fetched from the page before queueing.
                    outcomeSha = sha256Hex(part)
                    outcomeTotal = part.length()
                    outcomeMime = record.mimeType
                    outcomeEtag = ""
                }
                spec == null -> throw IllegalStateException(
                    "This download cannot resume after the app restarted; " +
                        "start it again from the page.",
                )
                else -> {
                    var lastNotify = 0L
                    val outcome = HttpDownloader.download(
                        spec = spec.copy(knownEtag = record.etag),
                        partFile = part,
                        control = control,
                        sink = { downloaded, total, etag ->
                            update(id) {
                                it.copy(
                                    downloadedBytes = downloaded,
                                    totalBytes = if (total > 0) total
                                    else it.totalBytes,
                                    etag = etag.ifBlank { it.etag },
                                )
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastNotify >= 500) {
                                lastNotify = now
                                persistAndNotify()
                            }
                        },
                    )
                    outcomeSha = outcome.sha256
                    outcomeTotal = outcome.totalBytes
                    outcomeMime = outcome.mimeType
                    outcomeEtag = outcome.etag
                    suggestedName = outcome.suggestedFileName
                }
            }
            control.check()
            if (record.expectedSha256.isNotBlank() &&
                !outcomeSha.equals(record.expectedSha256, ignoreCase = true)
            ) {
                deletePartFiles(context, id)
                throw DownloadVerificationException(
                    "SHA-256 mismatch: expected ${record.expectedSha256}, " +
                        "got $outcomeSha. The file was discarded.",
                )
            }
            // Phase 16.2: correct a .bin/unknown name from the
            // outcome mime and the finished file's own signature
            // (APK = ZIP + AndroidManifest.xml) BEFORE the final
            // save and the downloads list, so an APK never lands
            // as ".bin". Known extensions are never renamed.
            val rawFinalName = sanitizeDownloadFileName(
                suggestedName?.takeIf { it.isNotBlank() } ?: record.fileName,
            )
            val finalName = correctedDownloadFileName(
                rawFinalName,
                outcomeMime.ifBlank { record.mimeType },
                part,
            )
            val finalMime = correctedDownloadMime(
                finalName, outcomeMime.ifBlank { record.mimeType },
            )
            val destUri = moveToDestination(
                context, part, finalName, finalMime, record.destUri,
            )
            deletePartFiles(context, id)
            update(id) {
                it.copy(
                    status = DOWNLOAD_DONE,
                    fileName = finalName,
                    mimeType = finalMime.ifBlank { it.mimeType },
                    downloadedBytes = outcomeTotal,
                    totalBytes = outcomeTotal,
                    destUri = destUri,
                    sha256 = outcomeSha,
                    etag = outcomeEtag.ifBlank { it.etag },
                    errorMessage = "",
                )
            }
        } catch (paused: DownloadPausedException) {
            update(id) {
                it.copy(
                    status = DOWNLOAD_PAUSED,
                    downloadedBytes = downloadedOnDisk(context, id, it),
                )
            }
        } catch (cancelled: DownloadCancelledException) {
            deletePartFiles(context, id)
            update(id) { it.copy(status = DOWNLOAD_CANCELLED) }
        } catch (error: Exception) {
            update(id) {
                it.copy(
                    status = DOWNLOAD_FAILED,
                    downloadedBytes = downloadedOnDisk(context, id, it),
                    errorMessage = error.message ?: error.javaClass.simpleName,
                )
            }
        } finally {
            synchronized(lock) { activeIds.remove(id) }
            persistAndNotify()
            schedule()
        }
    }

    private fun downloadedOnDisk(
        context: Context,
        id: Long,
        record: DownloadRecord,
    ): Long {
        val part = partFile(context, id)
        val segments = HttpDownloader.segmentPartFiles(part)
            .filter { it.isFile }.sumOf { it.length() }
        return when {
            segments > 0 -> segments
            part.isFile -> part.length()
            else -> record.downloadedBytes
        }
    }

    /**
     * Copies the finished part file to the user's SAF choice, or to
     * the public Downloads collection via MediaStore (no storage
     * permission). Pre-Android-10 falls back to the app-specific
     * external Downloads folder, opened through FileProvider.
     */
    private fun moveToDestination(
        context: Context,
        part: File,
        fileName: String,
        mimeType: String,
        chosenDestUri: String,
    ): String {
        if (chosenDestUri.isNotBlank()) {
            val uri = Uri.parse(chosenDestUri)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                part.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("chosen location is not writable")
            return chosenDestUri
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(
                    MediaStore.Downloads.MIME_TYPE,
                    mimeType.ifBlank { "application/octet-stream" },
                )
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS,
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values,
            ) ?: throw IllegalStateException("MediaStore refused the file")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    part.inputStream().use { it.copyTo(out) }
                } ?: throw IllegalStateException("MediaStore stream unavailable")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } catch (error: Exception) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw error
            }
            return uri.toString()
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads-public")
        dir.mkdirs()
        var target = File(dir, fileName)
        var counter = 1
        while (target.exists()) {
            val stem = fileName.substringBeforeLast('.', fileName)
            val ext = fileName.substringAfterLast('.', "")
            target = File(
                dir,
                if (ext.isBlank()) "$stem ($counter)" else "$stem ($counter).$ext",
            )
            counter++
        }
        part.copyTo(target, overwrite = false)
        return Uri.fromFile(target).toString()
    }

    private fun persistAndNotify() {
        val context = appContext
        val current = snapshot()
        if (context != null) {
            val persisted = runCatching {
                BrowserDatabase(context).replaceDownloads(current)
                true
            }.getOrDefault(false)
            if (!persisted) {
                runCatching {
                    context.getSharedPreferences(
                        "pharaoh_ghost", Context.MODE_PRIVATE,
                    ).edit()
                        .putString("downloads", DownloadCodec.encode(current))
                        .apply()
                }
            }
        }
        listener?.invoke(current)
        serviceHook?.invoke()
    }

    private fun startService(context: Context) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DownloadService::class.java)
                    .setAction(DownloadService.ACTION_START),
            )
        }
    }
}

/**
 * Foreground service that exists only while downloads are queued or
 * running (option A). Type dataSync with its Android 14+/targetSdk
 * 36 permission; notification actions pause/resume/cancel the
 * current download without opening the app.
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DownloadEngineManager.initFromDatabase(this)
        DownloadEngineManager.serviceHook = { refreshOrStop() }
        createChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_PAUSE -> if (id > 0) DownloadEngineManager.pause(id)
            ACTION_RESUME -> if (id > 0) {
                DownloadEngineManager.resume(this, id)
            }
            ACTION_CANCEL -> if (id > 0) DownloadEngineManager.cancel(id)
        }
        // Must call startForeground promptly after
        // startForegroundService, even if the queue just emptied.
        startForegroundWith(buildNotification())
        refreshOrStop()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (DownloadEngineManager.serviceHook != null) {
            DownloadEngineManager.serviceHook = null
        }
        super.onDestroy()
    }

    private fun refreshOrStop() {
        if (!DownloadEngineManager.hasActiveOrQueued()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun startForegroundWith(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun arabic(): Boolean = getSharedPreferences(
        "pharaoh_ghost", MODE_PRIVATE,
    ).getBoolean("arabic", true)

    private fun actionIntent(action: String, id: Long): PendingIntent =
        PendingIntent.getService(
            this, (action.hashCode() xor id.toInt()),
            Intent(this, DownloadService::class.java)
                .setAction(action).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun buildNotification(): Notification {
        val arabic = arabic()
        val record = DownloadEngineManager.activeRecord()
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (record == null) {
            builder.setContentTitle(
                if (arabic) "التنزيلات" else "Downloads",
            )
            return builder.build()
        }
        val percent = record.progressPercent
        builder.setContentTitle(record.fileName)
            .setContentText(
                when {
                    record.status == DOWNLOAD_PAUSED ->
                        if (arabic) "متوقف مؤقتًا · دوس استكمال"
                        else "Paused · tap Resume"
                    percent != null ->
                        "${formatBytes(record.downloadedBytes)} / " +
                            "${formatBytes(record.totalBytes)} · $percent%"
                    else -> formatBytes(record.downloadedBytes)
                },
            )
            .setProgress(100, percent ?: 0, percent == null)
        if (record.status == DOWNLOAD_RUNNING ||
            record.status == DOWNLOAD_QUEUED
        ) {
            builder.addAction(
                0, if (arabic) "إيقاف مؤقت" else "Pause",
                actionIntent(ACTION_PAUSE, record.id),
            )
        }
        if (record.status == DOWNLOAD_PAUSED) {
            builder.addAction(
                0, if (arabic) "استكمال" else "Resume",
                actionIntent(ACTION_RESUME, record.id),
            )
        }
        builder.addAction(
            0, if (arabic) "إلغاء" else "Cancel",
            actionIntent(ACTION_CANCEL, record.id),
        )
        return builder.build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager?.getNotificationChannel(CHANNEL_ID) != null) return
        manager?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                if (arabic()) "تنزيلات الشبح الفرعوني"
                else "Pharaoh Ghost downloads",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = if (arabic()) {
                    "تقدم التنزيل أثناء ما بيشتغل بس"
                } else {
                    "Download progress, only while downloading"
                }
                setShowBadge(false)
            },
        )
    }

    companion object {
        const val ACTION_START = "com.pharaohghost.browser.DOWNLOAD_START"
        const val ACTION_PAUSE = "com.pharaohghost.browser.DOWNLOAD_PAUSE"
        const val ACTION_RESUME = "com.pharaohghost.browser.DOWNLOAD_RESUME"
        const val ACTION_CANCEL = "com.pharaohghost.browser.DOWNLOAD_CANCEL"
        private const val EXTRA_ID = "download_id"
        private const val CHANNEL_ID = "pg_downloads"
        private const val NOTIFICATION_ID = 1610
    }
}

/**
 * Shows a downloaded APK's signing certificate and compares it with
 * the installed app of the same package. Never installs anything.
 */
fun apkCertificateReport(
    context: Context,
    record: DownloadRecord,
    arabic: Boolean,
): String {
    val uri = record.destUri.takeIf { it.isNotBlank() }
        ?.let { Uri.parse(it) }
        ?: return if (arabic) {
            "الملف مش موجود في مكان معروف لفحص شهادته."
        } else {
            "The file location is unknown, so its certificate cannot be checked."
        }
    val temp = File(context.cacheDir, "pg-apk-check-${record.id}.apk")
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { input.copyTo(it) }
        } ?: return if (arabic) "ما قدرناش نقرا الملف." else "Could not read the file."
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        }
        val archive = context.packageManager.getPackageArchiveInfo(
            temp.absolutePath, flags,
        ) ?: return if (arabic) {
            "الملف ده مش APK سليم نقدر نقرا شهادته."
        } else {
            "This file is not a readable APK."
        }
        fun certHashes(info: android.content.pm.PackageInfo): List<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners
                    ?.map { sha256Hex(it.toByteArray()) } ?: emptyList()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.map { sha256Hex(it.toByteArray()) }
                    ?: emptyList()
            }
        val archiveCerts = certHashes(archive)
        val packageName = archive.packageName ?: "?"
        val installed = runCatching {
            context.packageManager.getPackageInfo(packageName, flags)
        }.getOrNull()
        val versionText = archive.versionName ?: "?"
        return buildString {
            append(
                if (arabic) {
                    "الحزمة: $packageName\nالإصدار: $versionText\n"
                } else {
                    "Package: $packageName\nVersion: $versionText\n"
                },
            )
            append(
                if (arabic) "شهادة التوقيع SHA-256:\n"
                else "Signing certificate SHA-256:\n",
            )
            append(archiveCerts.joinToString("\n").ifBlank { "?" })
            append("\n")
            when {
                installed == null -> append(
                    if (arabic) {
                        "التطبيق ده مش مثبت على الجهاز، فمفيش مقارنة. " +
                            "مش هنثبّت أي حاجة تلقائيًا."
                    } else {
                        "This app is not installed, so there is nothing " +
                            "to compare. Nothing will be installed automatically."
                    },
                )
                certHashes(installed).any { it in archiveCerts } -> append(
                    if (arabic) {
                        "✅ نفس شهادة التطبيق المثبت من نفس الحزمة."
                    } else {
                        "✅ Same signing certificate as the installed app."
                    },
                )
                else -> append(
                    if (arabic) {
                        "⚠️ شهادة مختلفة عن التطبيق المثبت من نفس الحزمة — " +
                            "ممكن يكون مصدر مختلف، خلي بالك."
                    } else {
                        "⚠️ Different certificate from the installed app " +
                            "with the same package — it may come from a " +
                            "different source. Be careful."
                    },
                )
            }
        }
    } catch (error: Exception) {
        return if (arabic) {
            "فحص الشهادة ما كملش: ${error.message}"
        } else {
            "Certificate check did not finish: ${error.message}"
        }
    } finally {
        runCatching { temp.delete() }
    }
}
