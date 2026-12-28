package com.pharaohghost.browser

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pharaohghost.browser.core.AssetReason
import com.pharaohghost.browser.core.AssetRecommendation
import com.pharaohghost.browser.core.GrabbedLink
import com.pharaohghost.browser.core.GrabbedLinkKind
import com.pharaohghost.browser.core.GithubRelease
import com.pharaohghost.browser.core.extractGrabbedLinks
import com.pharaohghost.browser.core.filterGrabbedLinks
import com.pharaohghost.browser.core.formatBytes
import com.pharaohghost.browser.core.githubReleaseApiUrl
import com.pharaohghost.browser.core.groupGrabbedLinks
import com.pharaohghost.browser.core.parseChecksumFor
import com.pharaohghost.browser.core.parseGithubReleaseJson
import com.pharaohghost.browser.core.parseGithubReleaseUrl
import com.pharaohghost.browser.core.recommendGithubAssets
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

private val grabberExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "pg-link-grabber").apply { isDaemon = true }
}

private fun fetchText(url: String, maxBytes: Int): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 20_000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("User-Agent", "PharaohGhost/16.1")
    try {
        if (connection.responseCode !in 200..299) {
            throw IllegalStateException("HTTP ${connection.responseCode}")
        }
        val bytes = connection.inputStream.use { it.readBytes() }
        if (bytes.size > maxBytes) throw IllegalStateException("response too large")
        return bytes.toString(Charsets.UTF_8)
    } finally {
        connection.disconnect()
    }
}

private fun kindLabel(kind: GrabbedLinkKind, arabic: Boolean): String =
    when (kind) {
        GrabbedLinkKind.GITHUB_RELEASE ->
            if (arabic) "إصدار GitHub" else "GitHub release"
        GrabbedLinkKind.APK -> "APK"
        GrabbedLinkKind.ARCHIVE -> if (arabic) "أرشيف" else "Archive"
        GrabbedLinkKind.MEDIA -> if (arabic) "وسائط" else "Media"
        GrabbedLinkKind.DOCUMENT -> if (arabic) "مستند" else "Document"
        GrabbedLinkKind.OTHER -> if (arabic) "رابط" else "Link"
    }

private fun reasonLabel(reason: AssetReason, arabic: Boolean): String =
    when (reason) {
        AssetReason.LATEST_RELEASE ->
            if (arabic) "أحدث إصدار" else "latest release"
        AssetReason.MATCHES_DEVICE_ABI ->
            if (arabic) "مناسب لمعالج جهازك" else "matches your device CPU"
        AssetReason.UNIVERSAL ->
            if (arabic) "نسخة عامة لكل الأجهزة" else "universal build"
        AssetReason.CHECKSUM_AVAILABLE ->
            if (arabic) "فيه checksum للتحقق SHA-256"
            else "checksum available for SHA-256 verification"
        AssetReason.SIGNATURE_AVAILABLE ->
            if (arabic) "فيه ملف توقيع مرافق" else "signature file available"
        AssetReason.SOURCE_ARCHIVE ->
            if (arabic) "أرشيف سورس، مش تطبيق جاهز"
            else "source archive, not a ready app"
        AssetReason.OTHER_ABI ->
            if (arabic) "لمعالج جهاز تاني" else "built for another CPU"
        AssetReason.DEBUG_BUILD ->
            if (arabic) "نسخة تجريبية debug" else "debug build"
    }

/**
 * Link Grabber (16.1): reads the clipboard ONLY when the user taps
 * the button, or shows links from text shared into the app. Links
 * are grouped by site, searchable and filterable, de-duplicated,
 * and flagged when already downloaded. GitHub release links expand
 * into a recommended asset list with reasons — the user always
 * chooses, and every download still passes the confirmation gate.
 */
@Composable
internal fun LinkGrabberSection(
    arabic: Boolean,
    downloadedUrls: Set<String>,
    sharedText: String?,
    onConsumeSharedText: () -> Unit,
    onDownloadLink: (GrabbedLink) -> Unit,
    onDownloadAsset: (
        url: String, fileName: String, mimeType: String,
        sizeBytes: Long, expectedSha256: String,
    ) -> Unit,
) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(sharedText != null) }
    var links by remember {
        mutableStateOf(
            sharedText?.let { extractGrabbedLinks(it, downloadedUrls) }
                ?: emptyList(),
        )
    }
    var message by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var kindFilter by remember { mutableStateOf<GrabbedLinkKind?>(null) }
    var githubFor by remember { mutableStateOf<String?>(null) }
    var githubRelease by remember { mutableStateOf<GithubRelease?>(null) }
    var githubBusy by remember { mutableStateOf(false) }

    fun loadFromClipboard() {
        // Clipboard is read here and nowhere else: this tap is the
        // only trigger, exactly as approved.
        val clipboard = context.getSystemService(
            Context.CLIPBOARD_SERVICE,
        ) as? ClipboardManager
        val text = clipboard?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        links = extractGrabbedLinks(text, downloadedUrls)
        message = when {
            text.isBlank() -> if (arabic) {
                "الحافظة فاضية. انسخ نص فيه روابط ودوّس تاني."
            } else {
                "The clipboard is empty. Copy text with links and tap again."
            }
            links.isEmpty() -> if (arabic) {
                "ما لقيناش روابط http/https في اللي نسخته."
            } else {
                "No http/https links found in what you copied."
            }
            arabic -> "لقينا ${links.size} رابط. اختار اللي عاوزه، وكل تنزيل هيعدي على تأكيدك الأول."
            else -> "Found ${links.size} links. Pick one; every download still asks your confirmation first."
        }
    }

    fun loadGithub(link: GrabbedLink) {
        val ref = parseGithubReleaseUrl(link.url) ?: return
        githubFor = link.url
        githubRelease = null
        githubBusy = true
        message = if (arabic) {
            "بنجيب أصول الإصدار من GitHub…"
        } else {
            "Fetching release assets from GitHub…"
        }
        grabberExecutor.execute {
            val result = runCatching {
                parseGithubReleaseJson(
                    fetchText(githubReleaseApiUrl(ref), 2 * 1024 * 1024),
                ) ?: throw IllegalStateException("unreadable release")
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                githubBusy = false
                result.onSuccess { release ->
                    githubRelease = release
                    message = if (arabic) {
                        "إصدار ${release.tagName}: اختار الأصل بنفسك، والموصي به فوق مع أسبابه."
                    } else {
                        "Release ${release.tagName}: choose the asset yourself; the recommended one is first, with reasons."
                    }
                }.onFailure { error ->
                    message = if (arabic) {
                        "ما قدرناش نجيب الإصدار من GitHub (${error.message}). تقدر تفتح الرابط نفسه."
                    } else {
                        "Could not fetch the release from GitHub (${error.message}). You can open the link itself."
                    }
                }
            }
        }
    }

    fun chooseAsset(recommendation: AssetRecommendation) {
        val asset = recommendation.asset
        val checksum = recommendation.checksumAsset
        if (checksum == null) {
            onDownloadAsset(
                asset.downloadUrl, asset.name, asset.contentType,
                asset.sizeBytes, "",
            )
            return
        }
        message = if (arabic) {
            "بنجيب ملف الـchecksum عشان نتحقق من SHA-256 بعد التنزيل…"
        } else {
            "Fetching the checksum file to verify SHA-256 after download…"
        }
        grabberExecutor.execute {
            val expected = runCatching {
                parseChecksumFor(
                    fetchText(checksum.downloadUrl, 256 * 1024),
                    asset.name,
                ) ?: ""
            }.getOrDefault("")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                onDownloadAsset(
                    asset.downloadUrl, asset.name, asset.contentType,
                    asset.sizeBytes, expected,
                )
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF2E3C6)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            if (arabic) "🔗 مجمّع الروابط" else "🔗 Link Grabber",
            fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
        )
        Text(
            if (arabic) {
                "بيقرا الحافظة بدوستك بس، ويجمع الروابط ويفلترها. " +
                    "روابط إصدارات GitHub بيقترح لك الأصل المناسب مع الأسباب، وإنت اللي تختار دايمًا."
            } else {
                "Reads the clipboard only on your tap and groups/filters " +
                    "the links. GitHub release links get a recommended asset " +
                    "with reasons; you always choose."
            },
            fontSize = 12.sp, color = Color(0xFF55665F),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    open = true
                    loadFromClipboard()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    if (arabic) "اقرا الحافظة دلوقتي"
                    else "Read clipboard now",
                )
            }
            if (open && links.isNotEmpty()) {
                TextButton(
                    onClick = {
                        links = emptyList()
                        message = ""
                        onConsumeSharedText()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (arabic) "مسح القائمة" else "Clear list")
                }
            }
        }
        if (message.isNotEmpty()) {
            Text(
                message, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF06424A),
            )
        }
        if (open && links.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = {
                    Text(if (arabic) "ابحث في الروابط" else "Search links")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val kinds = listOf<GrabbedLinkKind?>(null) +
                    GrabbedLinkKind.entries
                kinds.forEach { kind ->
                    val label = kind?.let { kindLabel(it, arabic) }
                        ?: if (arabic) "الكل" else "All"
                    TextButton(
                        onClick = { kindFilter = kind },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            (if (kindFilter == kind) "● " else "○ ") + label,
                            fontWeight = if (kindFilter == kind) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            },
                        )
                    }
                }
            }
            val visible = filterGrabbedLinks(links, query, kindFilter)
            if (visible.isEmpty()) {
                Text(
                    if (arabic) "مفيش روابط مطابقة للبحث/الفلتر."
                    else "No links match the search/filter.",
                    fontSize = 12.sp, color = Color(0xFF68766F),
                )
            }
            groupGrabbedLinks(visible).forEach { (host, group) ->
                Text(
                    "$host · ${group.size}",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = Color(0xFF073B3A),
                )
                group.forEach { link ->
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFFFDF6))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            link.url, fontSize = 12.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            buildString {
                                append(kindLabel(link.kind, arabic))
                                if (link.alreadyDownloaded) {
                                    append(
                                        if (arabic) " · اتنزّل قبل كده ✅"
                                        else " · already downloaded ✅",
                                    )
                                }
                            },
                            fontSize = 11.sp, color = Color(0xFF68766F),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (link.kind == GrabbedLinkKind.GITHUB_RELEASE) {
                                TextButton(
                                    onClick = { loadGithub(link) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        if (arabic) "اعرض أصول الإصدار"
                                        else "Show release assets",
                                    )
                                }
                            }
                            TextButton(
                                onClick = { onDownloadLink(link) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (arabic) "تنزيل الرابط" else "Download link")
                            }
                        }
                        if (githubFor == link.url) {
                            if (githubBusy) {
                                Text(
                                    if (arabic) "بيحمّل…" else "Loading…",
                                    fontSize = 12.sp,
                                )
                            }
                            githubRelease?.let { release ->
                                val recommendations = recommendGithubAssets(
                                    release,
                                    Build.SUPPORTED_ABIS.toList(),
                                    isLatest = parseGithubReleaseUrl(link.url)
                                        ?.tag.isNullOrBlank(),
                                )
                                if (recommendations.isEmpty()) {
                                    Text(
                                        if (arabic) {
                                            "الإصدار ده ما فيهوش أصول قابلة للتنزيل."
                                        } else {
                                            "This release has no downloadable assets."
                                        },
                                        fontSize = 12.sp,
                                    )
                                }
                                recommendations.forEachIndexed { index, rec ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (index == 0) {
                                                    Color(0xFFE6F4EA)
                                                } else {
                                                    Color(0xFFF7F3E8)
                                                },
                                            )
                                            .clickable { chooseAsset(rec) }
                                            .padding(10.dp),
                                        verticalArrangement =
                                            Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            (if (index == 0) {
                                                if (arabic) "⭐ موصي به: "
                                                else "⭐ Recommended: "
                                            } else {
                                                ""
                                            }) + rec.asset.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            formatBytes(rec.asset.sizeBytes) +
                                                " · " + rec.reasons.joinToString(
                                                    " · ",
                                                ) { reasonLabel(it, arabic) },
                                            fontSize = 11.sp,
                                            color = Color(0xFF55665F),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
