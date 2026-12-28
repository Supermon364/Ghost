package com.pharaohghost.browser.core

/**
 * Separate phone/tablet design profiles (owner decision 2026-12-24).
 * A phone shows phone design controls only; a tablet shows tablet
 * controls only. Profiles sync separately and never overwrite each other.
 */
enum class DeviceClass { PHONE, TABLET }

fun deviceClassFor(smallestScreenWidthDp: Int): DeviceClass =
    if (smallestScreenWidthDp >= 600) DeviceClass.TABLET else DeviceClass.PHONE

/** Window layout follows current width (split-screen/fold), not device class. */
enum class WindowLayout { COMPACT_BOTTOM_BAR, TABLET_TOP_TWO_ROW }

fun windowLayoutFor(widthDp: Int): WindowLayout =
    if (widthDp >= 600) WindowLayout.TABLET_TOP_TWO_ROW else WindowLayout.COMPACT_BOTTOM_BAR

data class DesignTokens(
    val backgroundArgb: Long = 0xFFFFF6DF,
    val surfaceArgb: Long = 0xFFFFFDF6,
    val primaryArgb: Long = 0xFF06424A,
    val accentArgb: Long = 0xFFB8860B,
    val textArgb: Long = 0xFF17302E,
    val cornerRadiusDp: Int = 22,
    val barAtBottom: Boolean = true,          // phone profile only
    val expandedRow: Boolean = true,          // phone profile only
    val shortcutColumns: Int = 4,
    val tabletTabChipCompact: Boolean = true, // tablet profile only
    val mascotVisible: Boolean = true,
)

data class DesignProfiles(
    val phone: DesignTokens = DesignTokens(),
    val tablet: DesignTokens = DesignTokens(
        barAtBottom = false,
        expandedRow = false,
        shortcutColumns = 6,
        tabletTabChipCompact = true,
    ),
) {
    fun forDevice(deviceClass: DeviceClass): DesignTokens = when (deviceClass) {
        DeviceClass.PHONE -> phone
        DeviceClass.TABLET -> tablet
    }

    /** Editing one profile must never mutate the other. */
    fun edited(deviceClass: DeviceClass, transform: (DesignTokens) -> DesignTokens): DesignProfiles =
        when (deviceClass) {
            DeviceClass.PHONE -> copy(phone = transform(phone))
            DeviceClass.TABLET -> copy(tablet = transform(tablet))
        }
}
