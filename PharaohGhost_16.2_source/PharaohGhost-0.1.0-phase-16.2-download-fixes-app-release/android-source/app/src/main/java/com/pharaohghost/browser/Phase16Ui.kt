package com.pharaohghost.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle

/**
 * Phase 16 confirmation dialogs. Every one of them is a real stop:
 * nothing opens, downgrades, or is deleted until the user taps the
 * confirming button; cancel (or system Back, wired by the caller)
 * leaves the current page exactly as it was. Buttons keep a 48dp
 * minimum height and the card scrolls, so 200% font stays usable
 * on phone, tablet and split-screen widths.
 */
@Composable
internal fun Phase16DialogCard(
    arabic: Boolean,
    title: String,
    body: String,
    detailLtr: String? = null,
    cancelLabel: String,
    confirmLabel: String,
    destructive: Boolean = false,
    extraLabel: String? = null,
    onExtra: (() -> Unit)? = null,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color(0x66000000))
            .clickable { onCancel() }
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFFFFF6DF))
                // Consume taps on the card itself; only the scrim
                // around it cancels.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .semantics { contentDescription = title },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF073B3A),
            )
            Text(body, fontSize = 14.sp, color = Color(0xFF31524C))
            if (!detailLtr.isNullOrBlank()) {
                Text(
                    detailLtr,
                    fontSize = 13.sp,
                    color = Color(0xFF17302E),
                    style = TextStyle(textDirection = TextDirection.Ltr),
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFFFDF6))
                        .padding(12.dp),
                )
            }
            if (extraLabel != null && onExtra != null) {
                OutlinedButton(
                    onClick = onExtra,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(extraLabel, fontWeight = FontWeight.Bold)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(cancelLabel, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (destructive) {
                            Color(0xFFB3261E)
                        } else {
                            Color(0xFF06424A)
                        },
                        contentColor = Color(0xFFFFF3D6),
                    ),
                ) {
                    Text(confirmLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** A page wants to leave the browser for another app: ask first. */
@Composable
internal fun ExternalAppDialog(
    arabic: Boolean,
    destinationText: String,
    url: String,
    detailText: String? = null,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
) {
    Phase16DialogCard(
        arabic = arabic,
        title = if (arabic) "فتح تطبيق خارجي؟" else "Open an external app?",
        body = if (arabic) {
            "الصفحة دي عاوزة تفتح $destinationText وتسيب المتصفح. " +
                "هنفتح رابط VIEW بس، وأي إضافات أو أعلام من الصفحة اتشالت. " +
                "مش هيتفتح حاجة إلا لو دوست «فتح»، والإلغاء هيخليك على صفحتك زي ما إنت."
        } else {
            "This page wants to open $destinationText and leave the browser. " +
                "Only a VIEW link will open; page-supplied extras and flags were removed. " +
                "Nothing opens unless you tap Open; cancelling keeps you on this page."
        },
        detailLtr = detailText ?: url,
        cancelLabel = if (arabic) "إلغاء" else "Cancel",
        confirmLabel = if (arabic) "فتح" else "Open",
        onCancel = onCancel,
        onConfirm = onOpen,
    )
}

/**
 * The HTTPS upgrade did not answer. The plain-HTTP original is only
 * ever opened from this explicit, clearly-labelled choice — never
 * silently, and never for a certificate error.
 */
@Composable
internal fun HttpsFallbackDialog(
    arabic: Boolean,
    host: String,
    onCancel: () -> Unit,
    onOpenHttp: () -> Unit,
) {
    Phase16DialogCard(
        arabic = arabic,
        title = if (arabic) {
            "الموقع ما ردّش على HTTPS"
        } else {
            "The site did not answer on HTTPS"
        },
        body = if (arabic) {
            "جرّبنا نفتح $host بالاتصال الآمن HTTPS الأول، والموقع ما ردّش — " +
                "غالبًا ما بيدعمش HTTPS. تقدر تفتح نسخة HTTP غير الآمنة بنفسك: " +
                "أي حد على الشبكة ممكن يشوف أو يغيّر اللي بيتبعت، فما تدخلش " +
                "باسورد أو بيانات دفع هناك. الإلغاء هيرجعك لصفحتك اللي كنت عليها."
        } else {
            "We tried $host over secure HTTPS first and it did not answer — " +
                "it probably does not support HTTPS. You can open the insecure " +
                "HTTP version yourself: anyone on the network could see or " +
                "change what is sent, so do not enter passwords or payment " +
                "details there. Cancelling returns you to your previous page."
        },
        detailLtr = host,
        cancelLabel = if (arabic) "إلغاء" else "Cancel",
        confirmLabel = if (arabic) "فتح HTTP غير الآمن" else "Open insecure HTTP",
        destructive = true,
        onCancel = onCancel,
        onConfirm = onOpenHttp,
    )
}

/** Confirm clearing exactly one site's cookies and storage. */
@Composable
internal fun ClearSiteDataDialog(
    arabic: Boolean,
    host: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Phase16DialogCard(
        arabic = arabic,
        title = if (arabic) "مسح بيانات هذا الموقع؟" else "Clear this site's data?",
        body = if (arabic) {
            "هنمسح كوكيز $host وتخزينه المحلي (local storage وقواعد بياناته) " +
                "من الجهاز، وغالبًا هيخرجك من حسابك فيه. بيانات أي موقع تاني " +
                "مش هتتلمس. بصراحة: WebView ما بيقدرش يوصل لكل حاجة — كوكيز " +
                "متسجلة بمسارات تانية غير الرئيسي، أو تخزين نطاقات فرعية، " +
                "ممكن تفضل. قرارات أذونات الموقع (كاميرا/موقع) مش هتتمسح."
        } else {
            "This deletes $host cookies and its local storage and databases " +
                "on this device, and will usually sign you out there. No other " +
                "site's data is touched. Honestly: WebView cannot reach " +
                "everything — cookies set under non-root paths, or subdomain " +
                "storage, may remain. Site permission decisions (camera/" +
                "location) are not deleted."
        },
        detailLtr = host,
        cancelLabel = if (arabic) "إلغاء" else "Cancel",
        confirmLabel = if (arabic) "مسح بيانات الموقع" else "Clear site data",
        destructive = true,
        onCancel = onCancel,
        onConfirm = onConfirm,
    )
}

/**
 * Phase 16.03: a sync/backup bundle that would weaken security stops
 * here with the exact changes. Cancel applies nothing from the bundle.
 */
@Composable
internal fun SyncSecurityApprovalDialog(
    arabic: Boolean,
    changeLines: List<String>,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Phase16DialogCard(
        arabic = arabic,
        title = if (arabic) {
            "المزامنة هتضعّف الحماية"
        } else {
            "Sync would weaken protection"
        },
        body = if (arabic) {
            "البيانات اللي وصلت عاوزة تعمل التغييرات دي بالظبط:\n" +
                changeLines.joinToString("\n") { "• $it" } +
                "\nلو دوست إلغاء، مش هيتطبق أي حاجة من الحزمة دي."
        } else {
            "The received data would make exactly these changes:\n" +
                changeLines.joinToString("\n") { "• $it" } +
                "\nIf you cancel, nothing from this bundle is applied."
        },
        cancelLabel = if (arabic) "إلغاء، ما تطبقش حاجة" else "Cancel, apply nothing",
        confirmLabel = if (arabic) "موافق، طبّق" else "Approve and apply",
        destructive = true,
        onCancel = onCancel,
        onConfirm = onConfirm,
    )
}

/**
 * Phase 16.1 download gate: nothing is enqueued until the user
 * confirms source, sanitized name, type, size and warnings.
 */
@Composable
internal fun DownloadConfirmationDialog(
    arabic: Boolean,
    scheme: String,
    host: String,
    fileName: String,
    mimeType: String,
    sizeText: String,
    warningLines: List<String>,
    chosenLocation: Boolean = false,
    onChooseLocation: (() -> Unit)? = null,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val details = buildString {
        append(if (arabic) "المصدر: " else "Source: ")
        append(scheme).append("://").append(host).append("\n")
        append(if (arabic) "الملف: " else "File: ").append(fileName).append("\n")
        append(if (arabic) "النوع: " else "Type: ")
        append(mimeType.ifBlank { if (arabic) "غير معروف" else "unknown" })
        append("\n")
        append(if (arabic) "الحجم: " else "Size: ").append(sizeText)
        if (warningLines.isNotEmpty()) {
            append("\n")
            append(warningLines.joinToString("\n") { "⚠ $it" })
        }
    }
    Phase16DialogCard(
        arabic = arabic,
        title = if (arabic) "تنزيل الملف ده؟" else "Download this file?",
        body = if (arabic) {
            "الصفحة عاوزة تنزّل ملف. هيتحفظ في مجلد التنزيلات، أو اختار " +
                "مكان تاني بنفسك. مش هيبدأ أي تنزيل إلا لو دوست «تنزيل»، " +
                "وتقدر توقفه وتكمله من نفس البايت."
        } else {
            "The page wants to download a file. It saves to Downloads, " +
                "or pick another location yourself. Nothing starts unless " +
                "you tap Download, and you can pause/resume byte-exactly."
        },
        detailLtr = details,
        cancelLabel = if (arabic) "إلغاء" else "Cancel",
        confirmLabel = if (arabic) "تنزيل" else "Download",
        destructive = warningLines.isNotEmpty(),
        extraLabel = onChooseLocation?.let {
            if (chosenLocation) {
                if (arabic) "📁 المكان مختار · غيّره" else "📁 Location chosen · change"
            } else {
                if (arabic) "📁 اختيار مكان الحفظ (اختياري)"
                else "📁 Choose save location (optional)"
            }
        },
        onExtra = onChooseLocation,
        onCancel = onCancel,
        onConfirm = onConfirm,
    )
}
