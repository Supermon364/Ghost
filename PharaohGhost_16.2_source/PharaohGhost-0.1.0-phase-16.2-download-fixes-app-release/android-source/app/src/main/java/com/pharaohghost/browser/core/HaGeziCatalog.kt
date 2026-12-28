package com.pharaohghost.browser.core

/**
 * HaGeZi main-list store catalogue (owner-approved 2026-12-24).
 *
 * Exactly one Multi tier may be active, plus at most one TIF variant.
 * TIF full is deliberately absent (owner removed it entirely).
 * Files are the official Adblock-format lists, downloaded by the app
 * directly from the HaGeZi GitHub repository only when the user taps
 * download. Nothing is bundled in the APK or hosted by us.
 * Filenames verified against the official HaGeZi CHEATSHEET 2026-12-24.
 */
enum class HaGeziKind { MULTI, TIF }

data class HaGeziList(
    val id: String,
    val fileName: String,
    val kind: HaGeziKind,
    val nameAr: String,
    val nameEn: String,
    val descAr: String,
    val descEn: String,
    val approxEntries: Int,
    val breakageAr: String,
    val breakageEn: String,
    val recommended: Boolean = false,
) {
    val downloadUrl: String
        get() = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/$fileName"
}

object HaGeziCatalog {
    val lists: List<HaGeziList> = listOf(
        HaGeziList(
            "light", "light.txt", HaGeziKind.MULTI,
            "Multi Light · خفيفة", "Multi Light",
            "إعلانات ومتتبعات أساسية، أخف حاجة على الرام وأقل كسر للمواقع.",
            "Basic ads and trackers; lightest on RAM, least breakage.",
            103_641, "كسر مواقع: قليل جدًا", "Breakage: minimal",
        ),
        HaGeziList(
            "normal", "multi.txt", HaGeziKind.MULTI,
            "Multi Normal · عادية", "Multi Normal",
            "توازن هادي: إعلانات ومتتبعات وتصيّد واحتيال.",
            "Calm balance: ads, trackers, phishing and scams.",
            197_464, "كسر مواقع: قليل", "Breakage: low",
        ),
        HaGeziList(
            "pro", "pro.txt", HaGeziKind.MULTI,
            "Multi Pro · قوية", "Multi Pro",
            "شبكة أوسع من العادية، ومناسبة لو بتراجع الاستثناءات بنفسك.",
            "Wider net than Normal; good if you review exceptions yourself.",
            240_122, "كسر مواقع: قليل لمتوسط", "Breakage: low to moderate",
        ),
        HaGeziList(
            "pro-mini", "pro.mini.txt", HaGeziKind.MULTI,
            "Multi Pro mini · موصى به", "Multi Pro mini · Recommended",
            "قوة Pro بحجم أصغر للموبايل والتابلت والرام المحدودة.",
            "Pro-level protection in a smaller size for phones, tablets and limited RAM.",
            124_273, "كسر مواقع: قليل لمتوسط", "Breakage: low to moderate",
            recommended = true,
        ),
        HaGeziList(
            "pro-plus", "pro.plus.txt", HaGeziKind.MULTI,
            "Multi Pro++ · أشد", "Multi Pro++",
            "أشد من Pro، ممكن يكسر روابط إحالة وبعض الخدمات.",
            "Stricter than Pro; may break referral links and some services.",
            267_589, "كسر مواقع: متوسط", "Breakage: moderate",
        ),
        HaGeziList(
            "pro-plus-mini", "pro.plus.mini.txt", HaGeziKind.MULTI,
            "Multi Pro++ mini", "Multi Pro++ mini",
            "شدة Pro++ بحجم أصغر للرام المحدودة.",
            "Pro++ strictness in a smaller size for limited RAM.",
            134_415, "كسر مواقع: متوسط", "Breakage: moderate",
        ),
        HaGeziList(
            "ultimate", "ultimate.txt", HaGeziKind.MULTI,
            "Multi Ultimate · الأقصى", "Multi Ultimate",
            "أقصى تنظيف، وممكن يأثر على فيسبوك وواتساب وخدمات معروفة.",
            "Maximum cleanup; can affect Facebook, WhatsApp and known services.",
            293_263, "كسر مواقع: عالي", "Breakage: high",
        ),
        HaGeziList(
            "ultimate-mini", "ultimate.mini.txt", HaGeziKind.MULTI,
            "Multi Ultimate mini", "Multi Ultimate mini",
            "أقصى شدة بحجم أصغر، للخبراء بس.",
            "Maximum strictness in a smaller size; experts only.",
            138_670, "كسر مواقع: عالي", "Breakage: high",
        ),
        HaGeziList(
            "tif-mini", "tif.mini.txt", HaGeziKind.TIF,
            "TIF mini · تهديدات", "TIF mini · Threats",
            "إضافة ضد البرمجيات الخبيثة والتصيّد والاحتيال، بحجم صغير.",
            "Add-on against malware, phishing and scams, in a small size.",
            125_098, "إضافة أمان فوق أي Multi", "Security add-on over any Multi tier",
        ),
        HaGeziList(
            "tif-medium", "tif.medium.txt", HaGeziKind.TIF,
            "TIF Medium · تهديدات أوسع", "TIF Medium · Broader threats",
            "تغطية تهديدات أوسع للأجهزة القادرة.",
            "Broader threat coverage for capable devices.",
            279_891, "إضافة أمان، أتقل على الرام", "Security add-on, heavier on RAM",
        ),
    )

    fun byId(id: String?): HaGeziList? = lists.firstOrNull { it.id == id }
    val multi: List<HaGeziList> get() = lists.filter { it.kind == HaGeziKind.MULTI }
    val tif: List<HaGeziList> get() = lists.filter { it.kind == HaGeziKind.TIF }
}

/** Merge snapshots; user exceptions are layered on top by the caller. */
fun FilterSnapshot.mergedWith(other: FilterSnapshot, sourceName: String): FilterSnapshot =
    FilterSnapshot(
        blockedHosts = blockedHosts + other.blockedHosts,
        exceptionHosts = exceptionHosts + other.exceptionHosts,
        rejectedRules = rejectedRules + other.rejectedRules,
        sourceName = sourceName,
    )

fun FilterSnapshot.withUserExceptions(hosts: Set<String>): FilterSnapshot =
    if (hosts.isEmpty()) this
    else copy(exceptionHosts = exceptionHosts + hosts.mapNotNull { FilterSnapshot.normalizeHost(it) })

/**
 * A downloaded list is only activated if it parsed into a sane number
 * of host rules. This guards against truncated downloads, HTML error
 * pages and format changes silently replacing a working list.
 */
fun FilterSnapshot.isSaneHaGeziList(): Boolean =
    blockedHosts.size in 10_000..1_500_000 &&
        rejectedRules <= blockedHosts.size / 4
