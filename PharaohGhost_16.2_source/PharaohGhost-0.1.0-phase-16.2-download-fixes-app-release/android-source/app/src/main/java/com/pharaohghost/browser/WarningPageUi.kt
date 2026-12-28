package com.pharaohghost.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pharaohghost.browser.core.SafeThreat
import com.pharaohghost.browser.core.SslReason
import com.pharaohghost.browser.core.WarningAction
import com.pharaohghost.browser.core.WarningKind
import com.pharaohghost.browser.core.WarningPageState
import com.pharaohghost.browser.core.availableWarningActions

/**
 * Phase 11 native warning pages (SSL and Safe Browsing only; the
 * blocked-domain page was removed in 14.1 — a listed domain now
 * cancels the navigation with a small transient notice instead).
 * Colours are locked constants here:
 * no theme token reaches this file, so no theme can soften a warning.
 * The domain is always rendered LTR-isolated so it cannot be spoofed
 * by surrounding RTL text. The column scrolls and is width-capped so
 * large system fonts and tablets do not break the layout.
 */
@Composable
internal fun WarningPage(
    arabic: Boolean,
    warning: WarningPageState,
    onBackToSafety: () -> Unit,
    onProceedSession: () -> Unit,
) {
    var detailsShown by remember(warning) { mutableStateOf(false) }
    val pageBackground = Color(0xFFFDECEA)
    val accent = Color(0xFFB3261E)
    val accentSoft = Color(0xFFF9DEDC)
    val ink = Color(0xFF2B1710)

    val title = when (warning.kind) {
        WarningKind.SSL -> if (arabic) "الاتصال مش آمن" else "Your connection is not private"
        WarningKind.SAFE_BROWSING -> if (arabic) "الموقع ده خطر" else "Dangerous site ahead"
    }
    val body = when (warning.kind) {
        WarningKind.SSL -> if (arabic) {
            "شهادة الأمان بتاعة الموقع ده فيها مشكلة، فالمتصفح وقف الصفحة. " +
                "لو دخلت، ممكن حد في النص يشوف أو يغيّر اللي تبعته، زي كلمات السر وبيانات الدفع. " +
                "مفيش دخول من هنا، وده مقصود لحمايتك."
        } else {
            "This site's security certificate has a problem, so the browser stopped the page. " +
                "If you entered, someone in the middle could see or change what you send, " +
                "such as passwords and payment details. There is no way in from here, on purpose."
        }
        WarningKind.SAFE_BROWSING -> when (warning.safeThreat) {
            SafeThreat.PHISHING -> if (arabic) {
                "Google Safe Browsing علّم على الموقع ده كتصيّد: صفحة شبه الحقيقية بتحاول تسرق بياناتك."
            } else {
                "Google Safe Browsing flagged this site for phishing: a fake page trying to steal your data."
            }
            SafeThreat.MALWARE -> if (arabic) {
                "Google Safe Browsing علّم على الموقع ده كبرمجيات خبيثة ممكن تضر جهازك أو بياناتك."
            } else {
                "Google Safe Browsing flagged this site for malware that can harm your device or data."
            }
            SafeThreat.UNWANTED_SOFTWARE -> if (arabic) {
                "Google Safe Browsing علّم على الموقع ده كبرامج غير مرغوبة بتغيّر جهازك أو تجربتك من غير ما تحس."
            } else {
                "Google Safe Browsing flagged this site for unwanted software that changes your device without you noticing."
            }
            SafeThreat.BILLING -> if (arabic) {
                "Google Safe Browsing علّم على الموقع ده كاحتيال دفع: ممكن يطلب منك فلوس أو بيانات دفع بالخداع."
            } else {
                "Google Safe Browsing flagged this site for billing fraud: it may trick you into paying or sharing payment details."
            }
            else -> if (arabic) {
                "Google Safe Browsing علّم على الموقع ده كخطر أمان."
            } else {
                "Google Safe Browsing flagged this site as a security risk."
            }
        }
    }
    val sslReasonText = when (warning.sslReason) {
        SslReason.EXPIRED -> if (arabic) "السبب: شهادة الأمان منتهية الصلاحية."
            else "Reason: the security certificate has expired."
        SslReason.NOT_YET_VALID -> if (arabic) "السبب: شهادة الأمان لسه ما بدأتش صلاحيتها."
            else "Reason: the security certificate is not valid yet."
        SslReason.HOSTNAME_MISMATCH -> if (arabic) "السبب: الشهادة معمولة لدومين تاني غير ده."
            else "Reason: the certificate was issued for a different domain."
        SslReason.UNTRUSTED -> if (arabic) "السبب: جهة إصدار الشهادة مش موثوقة."
            else "Reason: the certificate issuer is not trusted."
        SslReason.DATE_INVALID -> if (arabic) "السبب: تاريخ شهادة الأمان غير صالح."
            else "Reason: the security certificate date is invalid."
        SslReason.INVALID, SslReason.UNKNOWN, null ->
            if (arabic) "السبب: شهادة الأمان غير صالحة."
            else "Reason: the security certificate is invalid."
    }

    Box(
        modifier = Modifier.fillMaxSize().background(pageBackground),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) {
                Text("!", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            }
            Text(title, color = accent, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            // Domain isolated LTR so RTL text can never spoof it.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(accentSoft).padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        warning.host,
                        color = ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(body, color = ink, fontSize = 17.sp, lineHeight = 26.sp)
            if (warning.kind == WarningKind.SSL) {
                Text(sslReasonText, color = ink, fontSize = 16.sp, lineHeight = 24.sp)
            }
            if (warning.kind == WarningKind.SAFE_BROWSING && detailsShown) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color.White).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (arabic) "لو كملت، إيه اللي ممكن يحصل؟" else "What could happen if you continue?",
                        color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (arabic) {
                            "ممكن الموقع يسرق كلمة سرك أو بيانات دفعك، أو ينزّل برامج ضارة على جهازك. " +
                                "المتابعة هتبقى للدومين ده بس وفي الجلسة دي بس، وبتتمسح أول ما تقفل التطبيق، " +
                                "والدومين هيفضل معلّم بالأحمر في الشريط طول ما انت عليه."
                        } else {
                            "The site could steal your password or payment details, or download harmful " +
                                "software to your device. Continuing applies to this domain only, for this " +
                                "session only, and is forgotten when you close the app. The domain stays " +
                                "marked red in the bar while you are on it."
                        },
                        color = ink, fontSize = 16.sp, lineHeight = 24.sp,
                    )
                }
            }
            availableWarningActions(warning.kind, detailsShown).forEach { action ->
                when (action) {
                    WarningAction.BACK_TO_SAFETY -> Button(
                        onClick = onBackToSafety,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            if (arabic) "رجوع للأمان" else "Back to safety",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    WarningAction.DETAILS -> OutlinedButton(
                        onClick = { detailsShown = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(
                            if (arabic) "التفاصيل" else "Details",
                            color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                    WarningAction.PROCEED_SESSION -> OutlinedButton(
                        onClick = onProceedSession,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(
                            if (arabic) "أفهم الخطر، متابعة لهذه الجلسة فقط"
                            else "I understand the risk, continue for this session only",
                            color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
