package com.pharaohghost.browser

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.pharaohghost.browser.core.JsDialogKind
import com.pharaohghost.browser.core.SitePermission
import com.pharaohghost.browser.core.SitePermissionChoice
import com.pharaohghost.browser.core.StoredSiteDecision

internal fun sitePermissionLabel(arabic: Boolean, permission: SitePermission): String =
    when (permission) {
        SitePermission.CAMERA -> if (arabic) "الكاميرا" else "Camera"
        SitePermission.MICROPHONE -> if (arabic) "المايكروفون" else "Microphone"
        SitePermission.LOCATION -> if (arabic) "الموقع" else "Location"
    }

internal fun sitePermissionIcon(permission: SitePermission): String = when (permission) {
    SitePermission.CAMERA -> "📷"
    SitePermission.MICROPHONE -> "🎙️"
    SitePermission.LOCATION -> "📍"
}

/** Origin always rendered isolated left-to-right so it cannot be spoofed
 *  by surrounding RTL text or by the page itself. */
@Composable
internal fun OriginLine(origin: String) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            origin,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF073B3A),
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFEAF2EC))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/**
 * Native site-permission prompt. The page cannot draw or imitate this:
 * it is app UI, the origin is shown isolated LTR, and the three choices
 * are exactly once / always / block. Dismissing (back or outside tap)
 * refuses this request only and stores nothing.
 */
@Composable
internal fun SitePermissionDialog(
    arabic: Boolean,
    origin: String,
    permissions: Set<SitePermission>,
    onChoice: (SitePermissionChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val names = permissions.joinToString(if (arabic) " و" else " and ") {
        sitePermissionLabel(arabic, it)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Color(0xFFFFF6DF)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (arabic) "طلب صلاحية من موقع" else "Site permission request",
                fontSize = 19.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF073B3A),
            )
            OriginLine(origin)
            Text(
                if (arabic) "الموقع ده بيطلب استخدام: $names. «مرة واحدة» للطلب ده بس ومش هتتحفظ، و«دايمًا» و«حظر» هيتحفظوا للموقع ده لوحده وتقدر تلغيهم من الدرع."
                else "This site wants to use: $names. “Once” is for this request only and is not saved; “Always” and “Block” are saved for this site only and can be undone from the shield.",
                fontSize = 13.sp, color = Color(0xFF55665F),
            )
            Button(
                onClick = { onChoice(SitePermissionChoice.ONCE) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06424A)),
            ) { Text(if (arabic) "مرة واحدة" else "Allow once") }
            OutlinedButton(
                onClick = { onChoice(SitePermissionChoice.ALWAYS) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (arabic) "دايمًا لهذا الموقع" else "Always for this site") }
            OutlinedButton(
                onClick = { onChoice(SitePermissionChoice.BLOCK) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (arabic) "حظر لهذا الموقع" else "Block for this site",
                    color = Color(0xFF8C1D18),
                )
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (arabic) "إلغاء الطلب" else "Cancel request",
                    color = Color(0xFF68766F),
                )
            }
        }
    }
}

/**
 * Native JavaScript alert/confirm/prompt. App UI with the page origin
 * isolated LTR at the top, so a page cannot imitate an app dialog.
 * onResult(true, text) confirms; onResult(false, null) is the cancel
 * result (back, outside tap, or the cancel button).
 */
@Composable
internal fun JsDialog(
    arabic: Boolean,
    origin: String,
    kind: JsDialogKind,
    message: String,
    defaultValue: String,
    onResult: (confirmed: Boolean, text: String?) -> Unit,
) {
    var entered by remember(origin, kind, message) { mutableStateOf(defaultValue) }
    Dialog(onDismissRequest = { onResult(false, null) }) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Color(0xFFFFF6DF)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                when (kind) {
                    JsDialogKind.ALERT ->
                        if (arabic) "رسالة من الموقع" else "Message from site"
                    JsDialogKind.CONFIRM ->
                        if (arabic) "تأكيد من الموقع" else "Confirmation from site"
                    JsDialogKind.PROMPT ->
                        if (arabic) "الموقع بيطلب إدخال" else "Site asks for input"
                },
                fontSize = 17.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF073B3A),
            )
            OriginLine(origin)
            if (message.isNotBlank()) {
                Text(message, fontSize = 15.sp, color = Color(0xFF17302E))
            }
            if (kind == JsDialogKind.PROMPT) {
                OutlinedTextField(
                    value = entered,
                    onValueChange = { entered = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (arabic) "إدخالك" else "Your input") },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (kind != JsDialogKind.ALERT) {
                    OutlinedButton(
                        onClick = { onResult(false, null) },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (arabic) "إلغاء" else "Cancel") }
                }
                Button(
                    onClick = {
                        onResult(
                            true,
                            if (kind == JsDialogKind.PROMPT) entered else null,
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF06424A),
                    ),
                ) { Text(if (arabic) "موافق" else "OK") }
            }
        }
    }
}

/**
 * Shield section: every site permission for the current origin with its
 * remembered state, editable in place. Allow / Block store a decision
 * for this origin only; "ask again" clears it. Nothing here grants
 * anything silently: choosing Allow also triggers the Android runtime
 * permission request from the caller, on this explicit tap.
 */
@Composable
internal fun ShieldSitePermissions(
    arabic: Boolean,
    origin: String,
    decisions: Map<SitePermission, StoredSiteDecision>,
    onSetDecision: (SitePermission, StoredSiteDecision?) -> Unit,
) {
    Text(
        if (arabic) "صلاحيات الموقع ده" else "Permissions for this site",
        fontWeight = FontWeight.Bold, color = Color(0xFF073B3A),
    )
    OriginLine(origin)
    SitePermission.entries.forEach { permission ->
        val decision = decisions[permission]
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFFFDF6)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sitePermissionIcon(permission), fontSize = 17.sp)
                Text(
                    " " + sitePermissionLabel(arabic, permission),
                    fontWeight = FontWeight.Bold, color = Color(0xFF17302E),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    when (decision) {
                        StoredSiteDecision.ALLOW ->
                            if (arabic) "مسموح دايمًا" else "Always allowed"
                        StoredSiteDecision.BLOCK ->
                            if (arabic) "محظور" else "Blocked"
                        null -> if (arabic) "اسألني كل مرة" else "Ask every time"
                    },
                    fontSize = 12.sp, color = Color(0xFF55665F),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { onSetDecision(permission, StoredSiteDecision.ALLOW) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (arabic) "سماح" else "Allow",
                        fontSize = 13.sp,
                    )
                }
                OutlinedButton(
                    onClick = { onSetDecision(permission, StoredSiteDecision.BLOCK) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (arabic) "حظر" else "Block",
                        fontSize = 13.sp, color = Color(0xFF8C1D18),
                    )
                }
                TextButton(
                    onClick = { onSetDecision(permission, null) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (arabic) "إلغاء القرار" else "Clear decision",
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
    Text(
        if (arabic)
            "القرارات دي للموقع ده لوحده وبتتحفظ على الجهاز بس، ومش بتدخل المزامنة ولا النسخة الاحتياطية. إشعارات المواقع مش معروضة هنا لأن WebView في أندرويد ما بيدعمهاش، فمش بنطلب إذن إشعارات من غير ميزة حقيقية."
        else
            "These decisions are for this site only, stored on this device only, and never enter sync or backup. Site notifications are not offered here because Android WebView does not support them, so we never request a notification permission without a real feature.",
        fontSize = 12.sp, color = Color(0xFF68766F),
    )
}

/**
 * Fullscreen video layer: opaque, above all browser chrome, hosting the
 * WebView custom view. The exit button is app UI and always wired;
 * system Back is handled by the caller and exits fullscreen first.
 */
@Composable
internal fun FullscreenVideoLayer(
    arabic: Boolean,
    customView: View,
    onExit: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> FrameLayout(ctx) },
            update = { container ->
                if (customView.parent !== container) {
                    (customView.parent as? ViewGroup)?.removeView(customView)
                    container.removeAllViews()
                    container.addView(
                        customView,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
            },
        )
        Box(
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                .size(48.dp).clip(CircleShape)
                .background(Color(0xAA000000))
                .semantics {
                    contentDescription =
                        if (arabic) "الخروج من ملء الشاشة" else "Exit fullscreen"
                },
            contentAlignment = Alignment.Center,
        ) {
            TextButton(onClick = onExit) {
                Text("✕", color = Color.White, fontSize = 20.sp)
            }
        }
    }
}
