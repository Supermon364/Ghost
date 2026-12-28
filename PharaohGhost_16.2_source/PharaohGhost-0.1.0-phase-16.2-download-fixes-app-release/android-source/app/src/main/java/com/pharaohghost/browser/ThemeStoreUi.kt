package com.pharaohghost.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pharaohghost.browser.core.StoreTheme
import com.pharaohghost.browser.core.formatThemeSize
import com.pharaohghost.browser.core.galleryIndexAfter
import java.io.File

/** Decode an image file (WebP/JPEG via the platform codec), sampled. */
internal fun decodeThemeBitmap(file: File, maxDim: Int = 2048): Bitmap? {
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxDim ||
        bounds.outHeight / (sample * 2) >= maxDim
    ) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
}

/** Simple clock face for the History button (owner variant 2). */
@Composable
internal fun HistoryClockIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f - 3f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = color, radius = radius, center = center, style = Stroke(width = 5f))
        drawLine(
            color = color,
            start = center,
            end = Offset(center.x, center.y - radius * 0.62f),
            strokeWidth = 5f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = center,
            end = Offset(center.x + radius * 0.48f, center.y + radius * 0.28f),
            strokeWidth = 5f,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Phase 11.1 theme store: full-screen gallery exactly as approved.
 * One theme image fills the screen with no peek of the next, arrows
 * mid-screen on both sides plus swipe, x/16 counter, name and size
 * and Apply/Active overlay, download progress and error states, and
 * the license note. Catalog/preview/download work lives in the
 * caller; this screen only renders state and reports taps.
 */
@Composable
internal fun ThemeStoreScreen(
    arabic: Boolean,
    themes: List<StoreTheme>,
    previews: Map<String, Bitmap>,
    activeThemeId: String?,
    catalogLoading: Boolean,
    catalogError: String,
    downloadingThemeId: String?,
    downloadProgress: Float,
    message: String,
    onClose: () -> Unit,
    onRetryCatalog: () -> Unit,
    onApply: (StoreTheme) -> Unit,
    onRemoveActive: () -> Unit,
) {
    var index by remember(themes.size) {
        mutableIntStateOf(
            themes.indexOfFirst { it.id == activeThemeId }.takeIf { it >= 0 } ?: 0,
        )
    }
    if (themes.isNotEmpty() && index !in themes.indices) index = 0
    var dragTotal by remember { mutableFloatStateOf(0f) }
    val theme = themes.getOrNull(index)

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0B1220))
            .pointerInput(themes.size) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onDragEnd = {
                        if (themes.isNotEmpty()) {
                            // Swipe left = next in LTR reading; in RTL the
                            // gallery follows the arrows: drag towards the
                            // start side advances. Threshold avoids taps.
                            val advance = if (arabic) dragTotal > 90f else dragTotal < -90f
                            val back = if (arabic) dragTotal < -90f else dragTotal > 90f
                            index = when {
                                advance -> galleryIndexAfter(index, themes.size, 1)
                                back -> galleryIndexAfter(index, themes.size, -1)
                                else -> index
                            }
                        }
                        dragTotal = 0f
                    },
                ) { _, dragAmount -> dragTotal += dragAmount }
            },
    ) {
        val preview = theme?.let { previews[it.id] }
        if (preview != null) {
            Image(
                bitmap = preview.asImageBitmap(),
                contentDescription = if (arabic) "معاينة ثيم ${theme.nameAr}"
                else "Theme preview ${theme.nameEn}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        // Bottom scrim so name/size/license stay readable on any image.
        Box(
            modifier = Modifier.fillMaxWidth().height(240.dp)
                .align(Alignment.BottomCenter)
                .background(Color(0xCC0B1220)),
        )
        // Top bar: back + title pill, counter pill.
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(Color(0xAA0B1220))
                    .semantics {
                        contentDescription = if (arabic) "رجوع من متجر الثيمات"
                        else "Back from theme store"
                    }
                    .clickable { onClose() }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (arabic) "›" else "‹", color = Color.White, fontSize = 22.sp)
                Text(
                    if (arabic) "متجر الثيمات" else "Theme Store",
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    textDirection = if (arabic) null else TextDirection.Ltr,
                )
            }
            Spacer(Modifier.weight(1f))
            if (theme != null) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(Color(0xAA0B1220))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(
                        "${index + 1} / ${themes.size}",
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    )
                }
            }
        }
        if (theme != null && themes.size > 1) {
            // Arrows mid-screen on both sides, as approved. In RTL the
            // "next" arrow sits on the left; both wrap around.
            GalleryArrow(
                glyph = "‹",
                description = if (arabic) "الثيم اللي بعده" else "Previous theme",
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 18.dp),
            ) { index = galleryIndexAfter(index, themes.size, if (arabic) 1 else -1) }
            GalleryArrow(
                glyph = "›",
                description = if (arabic) "الثيم اللي قبله" else "Next theme",
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 18.dp),
            ) { index = galleryIndexAfter(index, themes.size, if (arabic) -1 else 1) }
        }
        when {
            catalogLoading && theme == null -> Column(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator(color = Color(0xFFE8B33D))
                Text(
                    if (arabic) "بنحمّل كتالوج الثيمات…" else "Loading the theme catalog…",
                    color = Color.White, fontSize = 17.sp,
                )
            }
            theme == null -> Column(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("🖼️", fontSize = 44.sp)
                Text(
                    catalogError.ifBlank {
                        if (arabic) "متجر الثيمات مش متاح دلوقتي."
                        else "The theme store is not available right now."
                    },
                    color = Color.White, fontSize = 17.sp,
                )
                Text(
                    if (arabic)
                        "اتأكد إن النت شغال وجرّب تاني. الثيم المفعّل عندك هيفضل شغال حتى من غير نت."
                    else "Check your connection and try again. Your active theme keeps working offline.",
                    color = Color(0xFFC9D4E8), fontSize = 14.sp,
                )
                Button(
                    onClick = onRetryCatalog,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE8B33D),
                        contentColor = Color(0xFF17302E),
                    ),
                ) { Text(if (arabic) "إعادة المحاولة" else "Retry", fontWeight = FontWeight.Bold) }
            }
            else -> Column(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (preview == null) {
                    Text(
                        if (arabic) "بنحمّل المعاينة…" else "Loading preview…",
                        color = Color(0xFFC9D4E8), fontSize = 13.sp,
                    )
                }
                Text(
                    if (arabic) theme.nameAr else theme.nameEn,
                    color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    formatThemeSize(theme.downloadSizeBytes, arabic) +
                        " · " + (if (arabic) theme.nameEn else theme.nameAr),
                    color = Color(0xFFDCE6F5), fontSize = 15.sp,
                )
                val description = if (arabic) theme.descriptionAr else theme.descriptionEn
                if (description.isNotBlank()) {
                    Text(description, color = Color(0xFFC9D4E8), fontSize = 13.sp, maxLines = 2)
                }
                if (downloadingThemeId == theme.id) {
                    LinearProgressIndicator(
                        progress = { downloadProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        color = Color(0xFFE8B33D),
                        trackColor = Color(0xFF33415C),
                    )
                    Text(
                        if (arabic) "بننزّل الثيم وبنتحقق من بصمته… ${(downloadProgress * 100).toInt()}٪"
                        else "Downloading and verifying the theme… ${(downloadProgress * 100).toInt()}%",
                        color = Color.White, fontSize = 14.sp,
                    )
                }
                if (message.isNotBlank()) {
                    Text(message, color = Color(0xFFE0E0E0), fontSize = 14.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val isActive = theme.id == activeThemeId
                    Button(
                        onClick = { if (!isActive) onApply(theme) },
                        enabled = downloadingThemeId == null,
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFE8B33D),
                            contentColor = Color(0xFF17302E),
                            disabledContainerColor = Color(0xFF8A6D1F),
                            disabledContentColor = Color.White,
                        ),
                    ) {
                        Text(
                            when {
                                downloadingThemeId == theme.id ->
                                    if (arabic) "جاري التنزيل…" else "Downloading…"
                                isActive -> if (arabic) "✓ مفعّل" else "✓ Active"
                                else -> if (arabic) "تفعيل الثيم" else "Apply theme"
                            },
                            fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                    if (isActive) {
                        TextButton(onClick = onRemoveActive) {
                            Text(
                                if (arabic) "شيل الثيم" else "Remove theme",
                                color = Color(0xFFE0E0E0), fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Text(
                    if (arabic)
                        "الثيمات مجانية للاستخدام جوه الشبح الفرعوني بس (Pharaoh Ghost Theme License 1.0)، وممنوع أخدها أو تعديلها لتطبيق تاني أو بيعها."
                    else "Themes are free to use inside Pharaoh Ghost only (Pharaoh Ghost Theme License 1.0); taking or modifying them for another app or selling them is not allowed.",
                    color = Color(0xFF9FB0CC), fontSize = 11.sp,
                )
            }
        }
        // Dots row above the bottom overlay, like the approved mockup.
        if (theme != null && themes.size in 2..24) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 252.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                themes.indices.forEach { dot ->
                    Box(
                        modifier = Modifier.size(if (dot == index) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (dot == index) Color(0xFFE8B33D)
                                else Color(0x88FFFFFF),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryArrow(
    glyph: String,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.size(64.dp).clip(CircleShape)
            .background(Color(0x660B1220))
            .semantics { contentDescription = description }
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
    }
}
