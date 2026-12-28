package com.pharaohghost.browser.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Phase 16.1 download engine core: our own Kotlin downloader on
 * HttpURLConnection, zero new libraries. This file is pure JVM so
 * every behaviour (Range resume, segmented parallel download,
 * redirects, cookie scoping, retry, SHA-256, blob/data decoding,
 * Link Grabber, GitHub asset recommendation) is unit-tested against
 * a local HTTP server without Android.
 *
 * Cookie rule (owner-approved): a login-session cookie captured from
 * the page is held in memory only, sent only to the exact origin it
 * came from (same scheme/host/port), dropped on any redirect to a
 * different origin, and never written to the database, sync, backup
 * or export. After a process restart a paused download resumes
 * without the cookie; if the server then refuses, the record fails
 * with a clear message and the user can retry from the page.
 */

class DownloadPausedException : IOException("paused by user")
class DownloadCancelledException : IOException("cancelled by user")

/** Owner-readable HTTP failure (AR/EN), never a raw internal label. */
fun downloadHttpMessage(code: Int): String = when (code) {
    401, 403 ->
        "السيرفر رفض التنزيل (HTTP $code). ممكن الرابط محتاج تسجيل دخول أو انتهى؛ افتح الصفحة وجرّب تاني. / " +
            "The server refused the download (HTTP $code); the link may need sign-in or may have expired. Open the page and try again."
    404, 410 ->
        "الملف مش موجود على السيرفر (HTTP $code). / The file is not on the server (HTTP $code)."
    408, 429 ->
        "السيرفر مشغول أو بطيء (HTTP $code). جرّب الاستكمال بعد شوية. / The server is busy or slow (HTTP $code); try resuming later."
    in 500..599 ->
        "مشكلة في السيرفر (HTTP $code). جرّب الاستكمال بعد شوية. / Server problem (HTTP $code); try resuming later."
    else ->
        "التنزيل ما كملش (HTTP $code). / The download did not finish (HTTP $code)."
}

class DownloadHttpException(val code: Int, message: String = "") :
    IOException(
        if (message.isBlank()) downloadHttpMessage(code)
        else "HTTP $code: $message",
    )
class DownloadVerificationException(message: String) : IOException(message)

/** Cooperative pause/cancel flags checked inside every read loop. */
class DownloadControl {
    @Volatile var pauseRequested: Boolean = false
    @Volatile var cancelRequested: Boolean = false

    fun check() {
        if (cancelRequested) throw DownloadCancelledException()
        if (pauseRequested) throw DownloadPausedException()
    }
}

data class DownloadSpec(
    val url: String,
    val fileName: String,
    val mimeType: String = "",
    val userAgent: String? = null,
    /** In-memory only; never persisted anywhere. */
    val cookie: String? = null,
    val expectedSha256: String = "",
    val knownEtag: String = "",
)

data class DownloadOutcome(
    val totalBytes: Long,
    val sha256: String,
    val etag: String,
    val mimeType: String,
    val suggestedFileName: String?,
    val segmented: Boolean,
)

fun interface DownloadProgressSink {
    fun onProgress(downloadedBytes: Long, totalBytes: Long, etag: String)
}

const val SEGMENTED_MIN_BYTES: Long = 8L * 1024 * 1024
const val SEGMENT_MIN_BYTES: Long = 4L * 1024 * 1024
const val MAX_SEGMENTS: Int = 4

/** Adaptive segment count: only for large Range-capable files. */
fun segmentCountFor(totalBytes: Long): Int = when {
    totalBytes < SEGMENTED_MIN_BYTES -> 1
    else -> minOf(MAX_SEGMENTS, (totalBytes / SEGMENT_MIN_BYTES).toInt())
        .coerceAtLeast(2)
}

/** [start, endInclusive] ranges covering [0, total). */
fun segmentRanges(totalBytes: Long, segments: Int): List<LongRange> {
    require(totalBytes > 0 && segments >= 1)
    val chunk = (totalBytes + segments - 1) / segments
    return (0 until segments).map { i ->
        val start = i * chunk
        val end = minOf(totalBytes - 1, start + chunk - 1)
        start..end
    }.filter { it.first <= it.last }
}

fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** Same origin = same scheme, host and effective port. */
fun sameOrigin(a: String, b: String): Boolean {
    val ua = runCatching { URI(a) }.getOrNull() ?: return false
    val ub = runCatching { URI(b) }.getOrNull() ?: return false
    fun port(u: URI): Int = when {
        u.port >= 0 -> u.port
        u.scheme?.lowercase() == "https" -> 443
        else -> 80
    }
    return ua.scheme?.lowercase() == ub.scheme?.lowercase() &&
        ua.host?.lowercase() == ub.host?.lowercase() &&
        port(ua) == port(ub)
}

/** Filename from a Content-Disposition header, sanitized by caller. */
fun contentDispositionFileName(header: String?): String? {
    if (header.isNullOrBlank()) return null
    val star = Regex("""filename\*\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
        .find(header)?.groupValues?.get(1)?.trim()?.trim('"')
    if (!star.isNullOrBlank()) {
        // RFC 5987: charset'lang'percent-encoded
        val encoded = star.substringAfterLast('\'')
        val decoded = runCatching {
            URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")
        }.getOrNull()
        if (!decoded.isNullOrBlank()) return decoded
    }
    return Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
        .find(header)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
}

// ---------------------------------------------------------------------
// Phase 16.2: real file-type detection (owner device: an APK arrived
// named "Niagara Launcher v1.bin"). URLUtil.guessFileName falls back
// to .bin when the URL has no extension and the mime is generic, so
// the name is corrected from the mime and, after download, from the
// file's own signature. A name with a known extension is never
// renamed, a genuine .bin stays .bin, and the dangerous-file
// warning / no-auto-install rules are untouched.
// ---------------------------------------------------------------------

const val APK_MIME = "application/vnd.android.package-archive"

private val KNOWN_DOWNLOAD_EXTENSIONS = setOf(
    "apk", "aab", "xapk", "apks", "zip", "rar", "7z", "tar", "gz",
    "xz", "bz2", "iso", "pdf", "epub", "doc", "docx", "xls", "xlsx",
    "ppt", "pptx", "txt", "md", "csv", "json", "xml", "html", "htm",
    "png", "jpg", "jpeg", "webp", "gif", "svg", "bmp", "ico",
    "mp3", "m4a", "wav", "ogg", "flac", "mp4", "mkv", "webm", "mov",
    "avi", "exe", "msi", "dmg", "pkg", "deb", "rpm", "jar", "dex",
    "sh", "bat", "cmd", "ps1", "js", "css", "bin", "run", "img",
)

private val MIME_EXTENSIONS = mapOf(
    APK_MIME to "apk",
    "application/zip" to "zip",
    "application/x-zip-compressed" to "zip",
    "application/pdf" to "pdf",
    "image/png" to "png",
    "image/jpeg" to "jpg",
    "image/webp" to "webp",
    "image/gif" to "gif",
    "audio/mpeg" to "mp3",
    "video/mp4" to "mp4",
)

/**
 * Sniffs [file]'s signature: a ZIP containing a root
 * AndroidManifest.xml is an APK; other clear signatures map to
 * their extension. Returns null when nothing is conclusive.
 */
fun sniffDownloadExtension(file: File): String? {
    if (!file.isFile || file.length() < 4) return null
    val head = ByteArray(16)
    val read = runCatching {
        file.inputStream().use { it.read(head) }
    }.getOrDefault(0)
    if (read < 4) return null
    fun startsWith(vararg bytes: Int): Boolean =
        bytes.indices.all { (head[it].toInt() and 0xFF) == bytes[it] }
    return when {
        // ZIP local-file / empty-archive / spanned signatures.
        startsWith(0x50, 0x4B, 0x03, 0x04) ||
            startsWith(0x50, 0x4B, 0x05, 0x06) ||
            startsWith(0x50, 0x4B, 0x07, 0x08) -> {
            val isApk = runCatching {
                java.util.zip.ZipFile(file).use { zip ->
                    zip.getEntry("AndroidManifest.xml") != null
                }
            }.getOrDefault(false)
            if (isApk) "apk" else "zip"
        }
        startsWith(0x25, 0x50, 0x44, 0x46) -> "pdf" // %PDF
        startsWith(0x89, 0x50, 0x4E, 0x47) -> "png"
        startsWith(0xFF, 0xD8, 0xFF) -> "jpg"
        startsWith(0x47, 0x49, 0x46, 0x38) -> "gif" // GIF8
        read >= 12 &&
            head.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
            head.copyOfRange(8, 12).contentEquals("WEBP".toByteArray()) ->
            "webp"
        else -> null
    }
}

/**
 * Corrects [fileName]'s extension from [mimeType] and, when [file]
 * is given, from its signature. Only a missing, .bin or unknown
 * extension is corrected; a known extension (including a real
 * .apk, and a .bin whose content proves nothing) stays as-is.
 */
fun correctedDownloadFileName(
    fileName: String,
    mimeType: String?,
    file: File? = null,
): String {
    val name = fileName.ifBlank { "download" }
    val dot = name.lastIndexOf('.')
    val ext = if (dot > 0) name.substring(dot + 1).lowercase().trim() else ""
    if (ext in KNOWN_DOWNLOAD_EXTENSIONS && ext != "bin") return name
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    val detected = MIME_EXTENSIONS[mime]
        ?: file?.let { sniffDownloadExtension(it) }
        ?: return name
    val stem = if (dot > 0) name.substring(0, dot) else name
    return "$stem.$detected"
}

/** Mime to store/open with after a name correction. */
fun correctedDownloadMime(fileName: String, mimeType: String?): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val byExt = MIME_EXTENSIONS.entries.firstOrNull { it.value == ext }?.key
    return byExt ?: mimeType.orEmpty()
}

private fun parseContentRange(header: String?): Triple<Long, Long, Long>? {
    // bytes start-end/total  (total may be *)
    val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""")
        .find(header.orEmpty()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val total = match.groupValues[3].toLongOrNull() ?: -1L
    return Triple(start, end, total)
}

object HttpDownloader {

    /**
     * Downloads [spec] into [partFile] (resuming from its current
     * length or from segment part-files beside it), verifies the
     * expected SHA-256 when given, and returns the outcome. The
     * caller moves the finished file to its final destination.
     */
    fun download(
        spec: DownloadSpec,
        partFile: File,
        control: DownloadControl,
        sink: DownloadProgressSink,
        maxAttempts: Int = 3,
        sleeper: (Long) -> Unit = { Thread.sleep(it) },
        opener: (URL) -> HttpURLConnection = {
            it.openConnection() as HttpURLConnection
        },
    ): DownloadOutcome {
        var lastError: IOException? = null
        for (attempt in 1..maxAttempts) {
            control.check()
            try {
                val outcome = downloadOnce(spec, partFile, control, sink, opener)
                if (spec.expectedSha256.isNotBlank() &&
                    !outcome.sha256.equals(spec.expectedSha256, ignoreCase = true)
                ) {
                    throw DownloadVerificationException(
                        "SHA-256 mismatch: expected ${spec.expectedSha256}, " +
                            "got ${outcome.sha256}",
                    )
                }
                return outcome
            } catch (paused: DownloadPausedException) {
                throw paused
            } catch (cancelled: DownloadCancelledException) {
                throw cancelled
            } catch (verification: DownloadVerificationException) {
                throw verification
            } catch (http: DownloadHttpException) {
                // 4xx (except timeout/rate-limit) will not heal by retry.
                if (http.code in 400..499 && http.code != 408 && http.code != 429) {
                    throw http
                }
                lastError = http
            } catch (io: IOException) {
                lastError = io
            }
            if (attempt < maxAttempts) {
                // Short bounded backoff; pause/cancel stay responsive
                // because the sleeper is only ever 1s/2s and control is
                // re-checked at the top of the loop.
                sleeper(1000L * attempt)
            }
        }
        throw lastError ?: IOException("download failed")
    }

    private fun connect(
        spec: DownloadSpec,
        startUrl: String,
        rangeHeader: String?,
        ifRangeEtag: String?,
        opener: (URL) -> HttpURLConnection,
    ): HttpURLConnection {
        var current = startUrl
        var redirects = 0
        while (true) {
            val uri = URI(current)
            require(uri.scheme?.lowercase() in setOf("http", "https")) {
                "only http/https downloads"
            }
            val connection = opener(URL(current))
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (!spec.userAgent.isNullOrBlank()) {
                connection.setRequestProperty("User-Agent", spec.userAgent)
            }
            // Login-session cookie: exact original origin only.
            if (!spec.cookie.isNullOrBlank() && sameOrigin(spec.url, current)) {
                connection.setRequestProperty("Cookie", spec.cookie)
            }
            if (rangeHeader != null) {
                connection.setRequestProperty("Range", rangeHeader)
                if (!ifRangeEtag.isNullOrBlank()) {
                    connection.setRequestProperty("If-Range", ifRangeEtag)
                }
            }
            val code = connection.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || ++redirects > 10) {
                    throw DownloadHttpException(code, "bad redirect")
                }
                current = URI(current).resolve(location).toString()
                continue
            }
            return connection
        }
    }

    private fun downloadOnce(
        spec: DownloadSpec,
        partFile: File,
        control: DownloadControl,
        sink: DownloadProgressSink,
        opener: (URL) -> HttpURLConnection,
    ): DownloadOutcome {
        partFile.parentFile?.mkdirs()
        val segmentParts = segmentPartFiles(partFile)
        val hasSegmentParts = segmentParts.any { it.isFile && it.length() > 0 }
        val existing = if (partFile.isFile) partFile.length() else 0L

        if (!hasSegmentParts && existing == 0L) {
            // Fresh download: probe Range support with one byte. A 206
            // with a large total unlocks segmented parallel download;
            // a 200 body is streamed directly so nothing is wasted.
            val probe = connect(spec, spec.url, "bytes=0-0", null, opener)
            when (probe.responseCode) {
                206 -> {
                    val range = parseContentRange(
                        probe.getHeaderField("Content-Range"),
                    )
                    val total = range?.third ?: -1L
                    val etag = probe.getHeaderField("ETag").orEmpty()
                    val mime = cleanMime(probe.contentType)
                    val dispositionName = contentDispositionFileName(
                        probe.getHeaderField("Content-Disposition"),
                    )
                    probe.disconnect()
                    if (total > 0 && segmentCountFor(total) > 1) {
                        return downloadSegmented(
                            spec, partFile, total, etag, mime,
                            dispositionName, control, sink, opener,
                        )
                    }
                    // Small Range file: plain single stream from zero.
                    return downloadSingle(
                        spec, partFile, 0L, total, control, sink, opener,
                    )
                }
                200 -> return streamBody(
                    spec, probe, partFile, append = false, alreadyHave = 0L,
                    totalHint = probe.contentLengthLong, control, sink,
                )
                416 -> {
                    probe.disconnect()
                    return downloadSingle(
                        spec, partFile, 0L, -1L, control, sink, opener,
                    )
                }
                // Phase 16.2 (owner device: Niagara Launcher,
                // "HTTP 403: probe failed"): many CDNs reject the
                // one-byte Range probe with 403/405/406 while a plain
                // GET works fine. A refused probe must never fail
                // the download by itself: fall back to a plain GET
                // with no Range header and let that decide.
                400, 403, 405, 406 -> {
                    probe.disconnect()
                    return downloadSingle(
                        spec, partFile, 0L, -1L, control, sink, opener,
                    )
                }
                else -> {
                    val code = probe.responseCode
                    probe.disconnect()
                    throw DownloadHttpException(code)
                }
            }
        }

        if (hasSegmentParts) {
            // Resume a segmented download: re-probe the total, then
            // continue each segment from its own part-file length.
            val probe = connect(spec, spec.url, "bytes=0-0", null, opener)
            val code = probe.responseCode
            val range = parseContentRange(probe.getHeaderField("Content-Range"))
            val etag = probe.getHeaderField("ETag").orEmpty()
            val mime = cleanMime(probe.contentType)
            val dispositionName = contentDispositionFileName(
                probe.getHeaderField("Content-Disposition"),
            )
            probe.disconnect()
            val total = range?.third ?: -1L
            if (code == 206 && total > 0 && segmentCountFor(total) > 1) {
                return downloadSegmented(
                    spec, partFile, total, etag, mime,
                    dispositionName, control, sink, opener,
                )
            }
            // Server stopped honouring Range: segment parts cannot be
            // trusted as a prefix, restart single-stream from zero.
            segmentParts.forEach { it.delete() }
            if (partFile.isFile) partFile.delete()
            return downloadSingle(spec, partFile, 0L, -1L, control, sink, opener)
        }

        // Single-stream byte resume from the part file length.
        return downloadSingle(
            spec, partFile, existing, -1L, control, sink, opener,
        )
    }

    private fun downloadSingle(
        spec: DownloadSpec,
        partFile: File,
        resumeFrom: Long,
        totalHint: Long,
        control: DownloadControl,
        sink: DownloadProgressSink,
        opener: (URL) -> HttpURLConnection,
    ): DownloadOutcome {
        val range = if (resumeFrom > 0) "bytes=$resumeFrom-" else null
        val connection = connect(
            spec, spec.url, range,
            if (resumeFrom > 0) spec.knownEtag else null, opener,
        )
        return when (connection.responseCode) {
            206 -> {
                val parsed = parseContentRange(
                    connection.getHeaderField("Content-Range"),
                )
                if (parsed == null || parsed.first != resumeFrom) {
                    connection.disconnect()
                    throw IOException("server resumed at the wrong offset")
                }
                streamBody(
                    spec, connection, partFile, append = resumeFrom > 0,
                    alreadyHave = resumeFrom,
                    totalHint = if (parsed.third > 0) parsed.third else totalHint,
                    control, sink,
                )
            }
            200 -> {
                // Range ignored or file changed (If-Range mismatch):
                // restart from zero rather than append corrupt bytes.
                streamBody(
                    spec, connection, partFile, append = false,
                    alreadyHave = 0L,
                    totalHint = connection.contentLengthLong, control, sink,
                )
            }
            416 -> {
                val total = Regex("""bytes\s+\*/(\d+)""")
                    .find(connection.getHeaderField("Content-Range").orEmpty())
                    ?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                connection.disconnect()
                if (total > 0 && resumeFrom == total && partFile.isFile) {
                    // Already complete on disk.
                    sink.onProgress(total, total, spec.knownEtag)
                    DownloadOutcome(
                        totalBytes = total,
                        sha256 = sha256Hex(partFile),
                        etag = spec.knownEtag,
                        mimeType = spec.mimeType,
                        suggestedFileName = null,
                        segmented = false,
                    )
                } else {
                    // Stale part file: drop it and restart clean once.
                    if (partFile.isFile) partFile.delete()
                    downloadSingle(spec, partFile, 0L, -1L, control, sink, opener)
                }
            }
            // Phase 16.2: a resume Range request refused the same
            // way (403/405/406) restarts as a plain GET from zero
            // instead of failing; only a refused plain GET is a
            // real failure, reported in owner-readable words.
            400, 403, 405, 406 -> {
                val code = connection.responseCode
                connection.disconnect()
                if (resumeFrom > 0) {
                    if (partFile.isFile) partFile.delete()
                    downloadSingle(spec, partFile, 0L, -1L, control, sink, opener)
                } else {
                    throw DownloadHttpException(code)
                }
            }
            else -> {
                val code = connection.responseCode
                connection.disconnect()
                throw DownloadHttpException(code)
            }
        }
    }

    private fun streamBody(
        spec: DownloadSpec,
        connection: HttpURLConnection,
        partFile: File,
        append: Boolean,
        alreadyHave: Long,
        totalHint: Long,
        control: DownloadControl,
        sink: DownloadProgressSink,
    ): DownloadOutcome {
        val etag = connection.getHeaderField("ETag").orEmpty()
        val mime = cleanMime(connection.contentType)
        val dispositionName = contentDispositionFileName(
            connection.getHeaderField("Content-Disposition"),
        )
        var downloaded = alreadyHave
        try {
            connection.inputStream.use { input ->
                FileOutputStream(partFile, append).use { output ->
                    copyWithControl(input, output, control) { chunk ->
                        downloaded += chunk
                        sink.onProgress(downloaded, totalHint, etag)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        if (totalHint > 0 && downloaded < totalHint) {
            throw IOException(
                "connection closed early: $downloaded of $totalHint bytes",
            )
        }
        val total = if (totalHint > 0) totalHint else downloaded
        sink.onProgress(downloaded, total, etag)
        return DownloadOutcome(
            totalBytes = total,
            sha256 = sha256Hex(partFile),
            etag = etag,
            mimeType = mime.ifBlank { spec.mimeType },
            suggestedFileName = dispositionName,
            segmented = false,
        )
    }

    private fun downloadSegmented(
        spec: DownloadSpec,
        partFile: File,
        total: Long,
        etag: String,
        mime: String,
        dispositionName: String?,
        control: DownloadControl,
        sink: DownloadProgressSink,
        opener: (URL) -> HttpURLConnection,
    ): DownloadOutcome {
        val ranges = segmentRanges(total, segmentCountFor(total))
        val parts = ranges.mapIndexed { index, _ ->
            File(partFile.path + ".seg$index")
        }
        val done = LongArray(ranges.size) { i ->
            val want = ranges[i].last - ranges[i].first + 1
            minOf(if (parts[i].isFile) parts[i].length() else 0L, want)
        }
        fun report() {
            synchronized(done) { sink.onProgress(done.sum(), total, etag) }
        }
        report()
        val pool = Executors.newFixedThreadPool(ranges.size)
        try {
            val futures = ranges.mapIndexed { index, range ->
                pool.submit(Callable {
                    val want = range.last - range.first + 1
                    var have = done[index]
                    if (have > want) {
                        parts[index].delete()
                        have = 0
                        synchronized(done) { done[index] = 0 }
                    }
                    if (have == want) return@Callable Unit
                    val connection = connect(
                        spec, spec.url,
                        "bytes=${range.first + have}-${range.last}",
                        etag.ifBlank { null }, opener,
                    )
                    try {
                        if (connection.responseCode != 206) {
                            throw DownloadHttpException(
                                connection.responseCode,
                                "segment $index: Range not honoured",
                            )
                        }
                        val parsed = parseContentRange(
                            connection.getHeaderField("Content-Range"),
                        )
                        if (parsed == null || parsed.first != range.first + have) {
                            throw IOException(
                                "segment $index resumed at wrong offset",
                            )
                        }
                        connection.inputStream.use { input ->
                            FileOutputStream(parts[index], have > 0).use { out ->
                                copyWithControl(input, out, control) { chunk ->
                                    synchronized(done) {
                                        done[index] += chunk
                                    }
                                    report()
                                }
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                    val finalHave = parts[index].length()
                    if (finalHave < want) {
                        throw IOException(
                            "segment $index closed early: $finalHave of $want",
                        )
                    }
                    Unit
                })
            }
            // Surface the first failure; pause/cancel propagate as-is.
            var failure: Throwable? = null
            futures.forEach { future ->
                try {
                    future.get()
                } catch (error: Exception) {
                    if (failure == null) failure = error.cause ?: error
                }
            }
            failure?.let { throw it }
        } finally {
            pool.shutdownNow()
        }
        control.check()
        // Merge segments in order into the part file, then clean up.
        FileOutputStream(partFile, false).use { output ->
            parts.forEach { part ->
                part.inputStream().use { input -> input.copyTo(output) }
            }
        }
        parts.forEach { it.delete() }
        if (partFile.length() != total) {
            throw IOException(
                "merged size ${partFile.length()} != expected $total",
            )
        }
        sink.onProgress(total, total, etag)
        return DownloadOutcome(
            totalBytes = total,
            sha256 = sha256Hex(partFile),
            etag = etag,
            mimeType = mime.ifBlank { spec.mimeType },
            suggestedFileName = dispositionName,
            segmented = true,
        )
    }

    fun segmentPartFiles(partFile: File): List<File> =
        (0 until MAX_SEGMENTS).map { File(partFile.path + ".seg$it") }

    private fun copyWithControl(
        input: InputStream,
        output: FileOutputStream,
        control: DownloadControl,
        onChunk: (Int) -> Unit,
    ) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            control.check()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            onChunk(read)
        }
        output.flush()
    }

    private fun cleanMime(raw: String?): String =
        raw.orEmpty().substringBefore(';').trim().lowercase()
}

/** Decodes a data: URL into [file]; returns (mime, bytes). */
fun writeDataUrlToFile(url: String, file: File): Pair<String, Long> {
    require(url.startsWith("data:", ignoreCase = true)) { "not a data URL" }
    val comma = url.indexOf(',')
    require(comma > 0) { "malformed data URL" }
    val header = url.substring(5, comma)
    val payload = url.substring(comma + 1)
    val isBase64 = header.endsWith(";base64", ignoreCase = true)
    val mime = header.removeSuffix(";base64").removeSuffix(";BASE64")
        .substringBefore(';').trim().lowercase()
        .ifBlank { "text/plain" }
    file.parentFile?.mkdirs()
    val bytes = if (isBase64) {
        Base64.getMimeDecoder().decode(payload)
    } else {
        URLDecoder.decode(payload.replace("+", "%2B"), "UTF-8")
            .toByteArray(Charsets.UTF_8)
    }
    file.writeBytes(bytes)
    return mime to bytes.size.toLong()
}

/** Estimated decoded size of a data: URL without decoding it. */
fun dataUrlSizeEstimate(url: String): Long {
    val comma = url.indexOf(',')
    if (comma < 0) return -1
    val header = url.substring(0, comma)
    val payloadLength = url.length - comma - 1
    return if (header.endsWith(";base64", ignoreCase = true)) {
        payloadLength.toLong() * 3 / 4
    } else {
        payloadLength.toLong()
    }
}

// ---------------------------------------------------------------------
// Link Grabber (pure logic; the UI reads the clipboard only on tap)
// ---------------------------------------------------------------------

enum class GrabbedLinkKind { GITHUB_RELEASE, APK, ARCHIVE, MEDIA, DOCUMENT, OTHER }

data class GrabbedLink(
    val url: String,
    val host: String,
    val kind: GrabbedLinkKind,
    val alreadyDownloaded: Boolean = false,
)

private val URL_REGEX = Regex("""https?://[^\s<>"'\)\]}]+""")

fun grabbedLinkKind(url: String): GrabbedLinkKind {
    val lower = url.lowercase().substringBefore('?').substringBefore('#')
    return when {
        isGithubReleaseUrl(url) -> GrabbedLinkKind.GITHUB_RELEASE
        lower.endsWith(".apk") || lower.endsWith(".xapk") ||
            lower.endsWith(".apks") -> GrabbedLinkKind.APK
        listOf(".zip", ".rar", ".7z", ".tar", ".gz", ".xz", ".bz2", ".iso")
            .any { lower.endsWith(it) } -> GrabbedLinkKind.ARCHIVE
        listOf(
            ".mp4", ".mkv", ".webm", ".mp3", ".m4a", ".wav", ".jpg",
            ".jpeg", ".png", ".webp", ".gif",
        ).any { lower.endsWith(it) } -> GrabbedLinkKind.MEDIA
        listOf(".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".txt", ".epub")
            .any { lower.endsWith(it) } -> GrabbedLinkKind.DOCUMENT
        else -> GrabbedLinkKind.OTHER
    }
}

/**
 * Extracts http(s) links from shared/clipboard text: de-duplicated in
 * first-seen order, trailing sentence punctuation trimmed, flagged
 * when the same URL is already in the downloads list. Nothing here
 * downloads anything; the user still confirms each download.
 */
fun extractGrabbedLinks(
    text: String,
    downloadedUrls: Set<String> = emptySet(),
): List<GrabbedLink> {
    val seen = mutableSetOf<String>()
    val out = mutableListOf<GrabbedLink>()
    for (match in URL_REGEX.findAll(text)) {
        val url = match.value.trimEnd('.', ',', ';', ':', '!', '?', '…')
        if (url.length < 10 || !seen.add(url)) continue
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull()
            ?: continue
        out.add(
            GrabbedLink(
                url = url,
                host = host,
                kind = grabbedLinkKind(url),
                alreadyDownloaded = url in downloadedUrls,
            ),
        )
    }
    return out
}

fun filterGrabbedLinks(
    links: List<GrabbedLink>,
    query: String,
    kind: GrabbedLinkKind?,
): List<GrabbedLink> {
    val q = query.trim().lowercase()
    return links.filter { link ->
        (kind == null || link.kind == kind) &&
            (q.isEmpty() || link.url.lowercase().contains(q) ||
                link.host.contains(q))
    }
}

/** Groups by host, biggest group first, for the grabber list. */
fun groupGrabbedLinks(
    links: List<GrabbedLink>,
): List<Pair<String, List<GrabbedLink>>> =
    links.groupBy { it.host }.entries
        .sortedByDescending { it.value.size }
        .map { it.key to it.value }

// ---------------------------------------------------------------------
// GitHub release assets (recommendation with reasons; user chooses)
// ---------------------------------------------------------------------

data class GithubReleaseRef(val owner: String, val repo: String, val tag: String?)

fun parseGithubReleaseUrl(url: String): GithubReleaseRef? {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
    if (uri.host?.lowercase() != "github.com") return null
    val parts = uri.path.orEmpty().trim('/').split('/')
        .filter { it.isNotBlank() }
    if (parts.size < 3 || parts[2] != "releases") return null
    val tag = when {
        parts.size >= 5 && parts[3] == "tag" -> parts[4]
        parts.size >= 5 && parts[3] == "download" -> parts[4]
        else -> null
    }
    return GithubReleaseRef(parts[0], parts[1], tag)
}

fun isGithubReleaseUrl(url: String): Boolean =
    parseGithubReleaseUrl(url) != null

/** Official GitHub API endpoint for the release (latest or by tag). */
fun githubReleaseApiUrl(ref: GithubReleaseRef): String =
    if (ref.tag.isNullOrBlank() || ref.tag == "latest") {
        "https://api.github.com/repos/${ref.owner}/${ref.repo}/releases/latest"
    } else {
        "https://api.github.com/repos/${ref.owner}/${ref.repo}/releases/tags/${ref.tag}"
    }

data class GithubAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String,
)

data class GithubRelease(
    val tagName: String,
    val name: String,
    val assets: List<GithubAsset>,
)

fun parseGithubReleaseJson(text: String): GithubRelease? {
    if (text.length > 2 * 1024 * 1024) return null
    val root = MiniJson.parse(text) as? Map<*, *> ?: return null
    @Suppress("UNCHECKED_CAST")
    val map = root as Map<String, Any?>
    val rawAssets = map["assets"] as? List<*> ?: return null
    val assets = rawAssets.mapNotNull { raw ->
        val entry = raw as? Map<*, *> ?: return@mapNotNull null
        @Suppress("UNCHECKED_CAST")
        val asset = entry as Map<String, Any?>
        val name = asset["name"] as? String ?: return@mapNotNull null
        val url = asset["browser_download_url"] as? String
            ?: return@mapNotNull null
        if (!url.startsWith("https://")) return@mapNotNull null
        GithubAsset(
            name = name,
            downloadUrl = url,
            sizeBytes = (asset["size"] as? Number)?.toLong() ?: -1L,
            contentType = asset["content_type"] as? String ?: "",
        )
    }
    return GithubRelease(
        tagName = map["tag_name"] as? String ?: "",
        name = map["name"] as? String ?: "",
        assets = assets,
    )
}

enum class AssetReason {
    LATEST_RELEASE, MATCHES_DEVICE_ABI, UNIVERSAL,
    CHECKSUM_AVAILABLE, SIGNATURE_AVAILABLE,
    SOURCE_ARCHIVE, OTHER_ABI, DEBUG_BUILD,
}

data class AssetRecommendation(
    val asset: GithubAsset,
    val score: Int,
    val reasons: List<AssetReason>,
    val checksumAsset: GithubAsset?,
)

private fun isSourceArchive(name: String): Boolean {
    val lower = name.lowercase()
    return lower.contains("source") &&
        (lower.endsWith(".zip") || lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") || lower.endsWith(".tar.xz"))
}

private fun isChecksumAsset(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".sha256") || lower.endsWith(".sha256sum") ||
        lower.endsWith(".sha256sums") || lower == "checksums.txt" ||
        lower.contains("sha256sums") || lower.endsWith(".md5")
}

private fun isSignatureAsset(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".asc") || lower.endsWith(".sig") ||
        lower.endsWith(".minisig")
}

/**
 * Scores release assets for this device. The user always chooses;
 * this only orders and explains. Source archives and other-ABI APKs
 * sink, a device-ABI or universal APK with a checksum companion
 * floats, and the checksum asset is paired for SHA-256 verification.
 */
fun recommendGithubAssets(
    release: GithubRelease,
    deviceAbis: List<String>,
    isLatest: Boolean,
): List<AssetRecommendation> {
    val checksums = release.assets.filter { isChecksumAsset(it.name) }
    val signatures = release.assets.filter { isSignatureAsset(it.name) }
    fun pairedChecksum(asset: GithubAsset): GithubAsset? =
        checksums.firstOrNull { it.name.startsWith(asset.name) }
            ?: checksums.firstOrNull()
    fun hasSignature(asset: GithubAsset): Boolean =
        signatures.any { it.name.startsWith(asset.name) }

    return release.assets
        .filter { !isChecksumAsset(it.name) && !isSignatureAsset(it.name) }
        .map { asset ->
            val lower = asset.name.lowercase()
            var score = 0
            val reasons = mutableListOf<AssetReason>()
            if (isLatest) {
                score += 5
                reasons += AssetReason.LATEST_RELEASE
            }
            if (isSourceArchive(asset.name)) {
                score -= 100
                reasons += AssetReason.SOURCE_ARCHIVE
            }
            if (lower.endsWith(".apk")) {
                score += 40
                val abiHit = deviceAbis.firstOrNull { abi ->
                    lower.contains(abi.lowercase().replace('-', '_')) ||
                        lower.contains(abi.lowercase())
                }
                when {
                    abiHit != null -> {
                        score += 40
                        reasons += AssetReason.MATCHES_DEVICE_ABI
                    }
                    lower.contains("universal") -> {
                        score += 35
                        reasons += AssetReason.UNIVERSAL
                    }
                    listOf("arm64", "armeabi", "x86_64", "x86").any {
                        lower.contains(it)
                    } -> {
                        score -= 60
                        reasons += AssetReason.OTHER_ABI
                    }
                    else -> {
                        score += 20
                        reasons += AssetReason.UNIVERSAL
                    }
                }
                if (lower.contains("debug")) {
                    score -= 30
                    reasons += AssetReason.DEBUG_BUILD
                }
            }
            val checksum = pairedChecksum(asset)
            if (checksum != null) {
                score += 15
                reasons += AssetReason.CHECKSUM_AVAILABLE
            }
            if (hasSignature(asset)) {
                score += 10
                reasons += AssetReason.SIGNATURE_AVAILABLE
            }
            AssetRecommendation(asset, score, reasons, checksum)
        }
        .sortedByDescending { it.score }
}

/** Finds the SHA-256 for [fileName] inside a checksum file's text. */
fun parseChecksumFor(text: String, fileName: String): String? {
    val hex = Regex("""\b([a-fA-F0-9]{64})\b""")
    for (line in text.lineSequence()) {
        val hash = hex.find(line)?.groupValues?.get(1) ?: continue
        if (line.contains(fileName)) return hash.lowercase()
    }
    // A single-hash file with no name applies to its paired asset.
    val all = hex.findAll(text).map { it.groupValues[1].lowercase() }
        .distinct().toList()
    return if (all.size == 1) all[0] else null
}
