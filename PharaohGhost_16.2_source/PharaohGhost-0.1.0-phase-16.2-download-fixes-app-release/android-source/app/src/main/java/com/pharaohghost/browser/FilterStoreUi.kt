package com.pharaohghost.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pharaohghost.browser.core.MergedStoreCatalog
import com.pharaohghost.browser.core.StoreControl
import com.pharaohghost.browser.core.StoreListDef
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Filter store after phase 14.1 (owner decision): three groups
 * only — HaGeZi tiers (radio, one runs), TIF mini/Medium (toggle,
 * one variant), and the original AdGuard Popup Blocker row. No
 * filter chips, no section headings, no black sticky bottom bar,
 * no Update-all button, no big protection summary card and no
 * auto-update (all removed in 14 and kept removed); each list
 * updates manually from its own row only, and which lists are
 * active shows on each row. Tablet rows additionally show source
 * and licence.
 */
private val Petrol = Color(0xFF0F4C4C)
private val Cream = Color(0xFFFDF6E7)
private val Gold = Color(0xFFE9B949)
private val Ink = Color(0xFF173B3A)
private val Muted = Color(0xFF68766F)
private val ActiveBg = Color(0xFFF4FBF2)
private val ActiveBorder = Color(0xFF2E7D4F)
private val RowBorder = Color(0xFFEADFC4)

@Composable
internal fun FilterStoreSheet(
    arabic: Boolean,
    activeIds: Set<String>,
    installedIds: Set<String>,
    entries: Map<String, Int>,
    updatedAt: Map<String, Long>,
    downloading: Map<String, Float>,
    errors: Map<String, String>,
    message: String,
    onClose: () -> Unit,
    onToggleList: (StoreListDef, Boolean) -> Unit,
    onSelectTier: (StoreListDef) -> Unit,
    onDownload: (StoreListDef) -> Unit,
    onRemove: (StoreListDef) -> Unit,
    popupBlockerOn: Boolean = true,
    popupsBlockedCount: Int = 0,
    onPopupBlockerChange: (Boolean) -> Unit = {},
) {
    val dateFormat = remember(arabic) {
        SimpleDateFormat("d MMM yyyy", if (arabic) Locale("ar") else Locale.ENGLISH)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Cream)) {
        val isTablet = maxWidth >= 700.dp
        // Owner device note: on a tablet the store filled the whole
        // width and looked oversized. Cap the content at 840dp,
        // centred, with slightly tighter padding and type; the phone
        // layout below is untouched. Touch targets stay >= 48dp.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.then(if (isTablet) Modifier.widthIn(max = 840.dp) else Modifier)
                .fillMaxSize(),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().background(Petrol)
                    .padding(
                        horizontal = if (isTablet) 14.dp else 16.dp,
                        vertical = if (isTablet) 10.dp else 14.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                        .background(Color(0x33FFFFFF))
                        .clickable { onClose() }
                        .semantics {
                            contentDescription =
                                if (arabic) "رجوع" else "Back"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (arabic) "›" else "‹",
                        color = Color.White, fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (arabic) "متجر قوائم الحجب" else "Block-list store",
                        color = Color.White,
                        fontSize = if (isTablet) 19.sp else 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (arabic) "HaGeZi وTIF وحاجب النوافذ الأصلي، كل قائمة عليها مصدرها"
                        else "HaGeZi, TIF and the original popup blocker, each labelled with its source",
                        color = Color(0xFFCFE3D8),
                        fontSize = if (isTablet) 11.5.sp else 12.sp,
                    )
                }
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(999.dp))
                        .background(Gold).padding(
                            horizontal = if (isTablet) 12.dp else 14.dp,
                            vertical = if (isTablet) 6.dp else 7.dp,
                        ),
                ) {
                    Text(
                        if (arabic) "مرحلة 14.1" else "Phase 14.1",
                        color = Ink,
                        fontSize = if (isTablet) 12.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (message.isNotEmpty()) {
                Text(
                    message,
                    modifier = Modifier.fillMaxWidth()
                        .padding(
                            horizontal = if (isTablet) 14.dp else 16.dp,
                            vertical = 4.dp,
                        ),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Petrol,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .padding(horizontal = if (isTablet) 14.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(
                    if (isTablet) 8.dp else 10.dp,
                ),
            ) {
                items(MergedStoreCatalog.defs, key = { it.id }) { def ->
                    MergedStoreRow(
                        arabic = arabic,
                        def = def,
                        active = def.id in activeIds,
                        installed = def.id in installedIds,
                        entries = entries[def.id] ?: 0,
                        updatedAt = updatedAt[def.id],
                        dateFormat = dateFormat,
                        downloadProgress = downloading[def.id],
                        error = errors[def.id],
                        isTablet = isTablet,
                        onToggle = { on -> onToggleList(def, on) },
                        onSelect = { onSelectTier(def) },
                        onDownload = { onDownload(def) },
                        onRemove = { onRemove(def) },
                    )
                }
                item(key = "popup-blocker") {
                        AddOnRow(
                            arabic = arabic,
                            logo = "PB",
                            color = Color(0xFF7A3B2E),
                            title = if (arabic) {
                                "AdGuard Popup Blocker الأصلي"
                            } else {
                                "Original AdGuard Popup Blocker"
                            },
                            desc = if (arabic) {
                                "السكربت الأصلي 2.5.120 مضمّن من غير تعديل برخصة LGPL-3.0، " +
                                    "والحارس الاحتياطي وقف $popupsBlockedCount نافذة في الجلسة دي"
                            } else {
                                "Original 2.5.120 script bundled unmodified (LGPL-3.0); " +
                                    "backstop stopped $popupsBlockedCount windows this session"
                            },
                            active = popupBlockerOn,
                            installed = true,
                            downloading = false,
                            onToggle = onPopupBlockerChange,
                            onDownload = {},
                            onRemove = null,
                            isTablet = isTablet,
                        )
                }
                item(key = "disclosure") {
                    Text(
                        if (arabic) {
                            "كل القوائم مجانية وبتنزل مباشرة من مصادرها الرسمية بطلبك من " +
                                "بطاقة كل قائمة، والخادم اللي بينزّل منه هيشوف " +
                                "عنوان IP ووقت الطلب بس، من غير حساب ولا معرّفات مننا. " +
                                "الحجب جوه المتصفح ده بس، مش باقي التطبيقات، وممكن نطاق " +
                                "متخفي ورا CNAME يعدي. القوائم مش مضمّنة في التطبيق ولا " +
                                "مستضافة عندنا، وكل قائمة بترخيصها ومصدرها في صفها."
                        } else {
                            "Every list is free and downloads directly from its official " +
                                "source at your request from each list row; " +
                                "the download server sees only your IP address and request " +
                                "time, with no account or identifiers from us. Blocking is " +
                                "inside this browser only, not other apps, and a " +
                                "CNAME-cloaked domain can slip through. Lists are not " +
                                "bundled in the app or hosted by us; each row shows its " +
                                "source and licence."
                        },
                        fontSize = if (isTablet) 11.sp else 11.5.sp, color = Muted,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                item(key = "bottom-spacer") { Spacer(Modifier.height(18.dp)) }
            }

        }
        }
    }
}

@Composable
internal fun MergedStoreRow(
    arabic: Boolean,
    def: StoreListDef,
    active: Boolean,
    installed: Boolean,
    entries: Int,
    updatedAt: Long?,
    dateFormat: SimpleDateFormat,
    downloadProgress: Float?,
    error: String?,
    isTablet: Boolean,
    onToggle: (Boolean) -> Unit,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
) {
    val title = if (arabic) def.nameAr else def.nameEn
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(if (active) ActiveBg else Color.White)
            .border(
                if (active) 2.dp else 1.5.dp,
                if (active) ActiveBorder else RowBorder,
                RoundedCornerShape(20.dp),
            )
            .padding(if (isTablet) 11.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTablet) 3.dp else 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                if (isTablet) 10.dp else 12.dp,
            ),
        ) {
            Box(
                modifier = Modifier.size(if (isTablet) 44.dp else 52.dp)
                    .clip(RoundedCornerShape(if (isTablet) 13.dp else 15.dp))
                    .background(Color(def.colorArgb)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    def.logo, color = Color.White, fontWeight = FontWeight.Bold,
                    fontSize = when {
                        def.logo.length > 2 && isTablet -> 13.sp
                        def.logo.length > 2 -> 14.sp
                        isTablet -> 15.sp
                        else -> 17.sp
                    },
                )
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        title,
                        fontSize = if (isTablet) 15.sp else 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                    )
                    val badge = if (def.recommended) {
                        if (arabic) "موصى به" else "Recommended"
                    } else null
                    if (badge != null) {
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                .background(Gold)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                badge, fontSize = 11.sp,
                                fontWeight = FontWeight.Bold, color = Color(0xFF4A3805),
                            )
                        }
                    }
                }
                Text(
                    if (arabic) def.descAr else def.descEn,
                    fontSize = if (isTablet) 12.sp else 12.5.sp,
                    color = Color(0xFF5C6B62),
                )
                Text(
                    statusText(
                        arabic, def, active, installed, entries, updatedAt, dateFormat,
                    ),
                    fontSize = if (isTablet) 11.sp else 11.5.sp, color = Muted,
                )
                if (isTablet && def.licenceAr.isNotEmpty()) {
                    Text(
                        if (arabic) {
                            "المصدر: ${def.sourceAr} · الترخيص: ${def.licenceAr}"
                        } else {
                            "Source: ${def.sourceEn} · Licence: ${def.licenceEn}"
                        },
                        fontSize = 10.5.sp, color = Muted,
                    )
                }
            }
            when {
                downloadProgress != null -> {
                    // Progress shown below the row; control slot stays put.
                    Spacer(Modifier.width(52.dp))
                }
                def.downloadable && !installed -> OutlinedButton(
                    // Every not-downloaded list gets a clear Download
                    // button, including a selected/recommended HaGeZi
                    // tier; an empty radio circle alone left the owner
                    // with no visible way to download Pro mini.
                    onClick = onDownload,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                        .semantics {
                            contentDescription =
                                if (arabic) "تنزيل $title" else "Download $title"
                        },
                ) {
                    Text(
                        if (arabic) "تنزيل" else "Download",
                        fontWeight = FontWeight.Bold, color = Color(0xFF7A5B06),
                    )
                }
                def.control == StoreControl.RADIO -> RadioButton(
                    selected = active,
                    onClick = { onSelect() },
                    colors = RadioButtonDefaults.colors(
                        selectedColor = Color(0xFFC98A12),
                    ),
                    modifier = Modifier.semantics { contentDescription = title },
                )
                else -> Switch(
                    checked = active,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = ActiveBorder),
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
        }
        if (downloadProgress != null) {
            if (downloadProgress >= 0f) {
                LinearProgressIndicator(
                    progress = { downloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = ActiveBorder,
                )
                Text(
                    if (arabic) {
                        "بينزّل وبيتحقق… ${(downloadProgress * 100).toInt()}%"
                    } else {
                        "Downloading and verifying… ${(downloadProgress * 100).toInt()}%"
                    },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Petrol,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(), color = ActiveBorder,
                )
                Text(
                    if (arabic) "بينزّل وبيتحقق…" else "Downloading and verifying…",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Petrol,
                )
            }
        }
        if (error != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    error, fontSize = 12.sp, color = Color(0xFF8C1D18),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDownload) {
                    Text(
                        if (arabic) "إعادة محاولة" else "Retry",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        if (installed && def.downloadable && downloadProgress == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDownload) {
                    Text(if (arabic) "تحديث" else "Update")
                }
                TextButton(onClick = onRemove) {
                    Text(
                        if (arabic) "حذف" else "Delete",
                        color = Color(0xFF8C1D18),
                    )
                }
            }
        }
    }
}

private fun statusText(
    arabic: Boolean,
    def: StoreListDef,
    active: Boolean,
    installed: Boolean,
    entries: Int,
    updatedAt: Long?,
    dateFormat: SimpleDateFormat,
): String = when {
    !installed -> if (arabic) {
        "لسه ما اتنزلتش · من ${def.sourceAr}"
    } else {
        "Not downloaded yet · from ${def.sourceEn}"
    }
    else -> buildString {
        if (entries > 0) {
            append(if (arabic) "$entries قاعدة على الجهاز" else "$entries rules on device")
        } else {
            append(if (arabic) "متنزلة على الجهاز" else "Downloaded on device")
        }
        if (updatedAt != null) {
            append(
                if (arabic) {
                    " · آخر تحديث: ${dateFormat.format(Date(updatedAt))}"
                } else {
                    " · updated ${dateFormat.format(Date(updatedAt))}"
                },
            )
        }
        if (active) append(if (arabic) " · شغالة دلوقتي" else " · active now")
    }
}

@Composable
private fun AddOnRow(
    arabic: Boolean,
    logo: String,
    color: Color,
    title: String,
    desc: String,
    active: Boolean,
    installed: Boolean,
    downloading: Boolean,
    onToggle: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onRemove: (() -> Unit)?,
    isTablet: Boolean = false,
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(if (active) ActiveBg else Color.White)
            .border(
                if (active) 2.dp else 1.5.dp,
                if (active) ActiveBorder else RowBorder,
                RoundedCornerShape(20.dp),
            )
            .padding(if (isTablet) 11.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTablet) 3.dp else 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                if (isTablet) 10.dp else 12.dp,
            ),
        ) {
            Box(
                modifier = Modifier.size(if (isTablet) 44.dp else 52.dp)
                    .clip(RoundedCornerShape(if (isTablet) 13.dp else 15.dp))
                    .background(color),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    logo, color = Color.White, fontWeight = FontWeight.Bold,
                    fontSize = if (isTablet) 14.sp else 15.sp,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = if (isTablet) 15.sp else 16.sp,
                    fontWeight = FontWeight.Bold, color = Ink,
                )
                Text(
                    desc,
                    fontSize = if (isTablet) 11.5.sp else 12.sp,
                    color = Color(0xFF5C6B62),
                )
            }
            when {
                downloading -> Text(
                    if (arabic) "بينزّل…" else "Downloading…",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Petrol,
                )
                !installed -> OutlinedButton(
                    onClick = onDownload, shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        if (arabic) "تنزيل وتفعيل" else "Download and activate",
                        fontWeight = FontWeight.Bold, color = Color(0xFF7A5B06),
                    )
                }
                else -> Switch(
                    checked = active,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = ActiveBorder),
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
        }
        if (installed && onRemove != null && !downloading) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDownload) {
                    Text(if (arabic) "تحديث" else "Update")
                }
                TextButton(onClick = onRemove) {
                    Text(
                        if (arabic) "حذف" else "Delete",
                        color = Color(0xFF8C1D18),
                    )
                }
            }
        }
    }
}
