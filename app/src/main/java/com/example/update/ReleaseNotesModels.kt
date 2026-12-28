package com.example.update

import androidx.annotation.StringRes
import com.example.R

data class InstalledAppVersion(
    val versionCode: Int,
    val versionName: String,
    val firstInstallTime: Long = 0L,
    val lastUpdateTime: Long = 0L
)

data class ReleaseNoteEntry(
    val versionCode: Int,
    val versionName: String,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    @StringRes val releaseDateRes: Int? = null,
    val newFeatures: List<Int> = emptyList(),
    val improvements: List<Int> = emptyList(),
    val bugFixes: List<Int> = emptyList(),
    @StringRes val maintenanceMessageRes: Int? = null,
    val isFallback: Boolean = false
) {
    val hasCategorizedChanges: Boolean
        get() = newFeatures.isNotEmpty() || improvements.isNotEmpty() || bugFixes.isNotEmpty()
}

/**
 * Offline, version-specific release notes registry.
 * Only lists real, implemented capabilities and fixes present in each version.
 */
object ReleaseNotesCatalog {

    private val entries: List<ReleaseNoteEntry> = listOf(
        ReleaseNoteEntry(
            versionCode = 1,
            versionName = "1.0",
            titleRes = R.string.update_notif_title,
            summaryRes = R.string.update_v1_summary,
            releaseDateRes = R.string.update_v1_date,
            newFeatures = listOf(
                R.string.update_v1_feat_local_share,
                R.string.update_v1_feat_guest_vip,
                R.string.update_v1_feat_auto_update_notif
            ),
            improvements = listOf(
                R.string.update_v1_imp_gallery_grid,
                R.string.update_v1_imp_vip_countdown,
                R.string.update_v1_imp_settings_persistence
            ),
            bugFixes = listOf(
                R.string.update_v1_fix_share_tls_dedup,
                R.string.update_v1_fix_release_apk_signing
            )
        )
    )

    fun allEntriesDescending(): List<ReleaseNoteEntry> =
        entries.sortedByDescending { it.versionCode }

    fun findByVersionCode(versionCode: Int): ReleaseNoteEntry? =
        entries.firstOrNull { it.versionCode == versionCode }

    fun resolveForVersion(version: InstalledAppVersion): ReleaseNoteEntry {
        return entries.firstOrNull { it.versionCode == version.versionCode }
            ?: entries.firstOrNull { it.versionName == version.versionName }
            ?: fallbackMaintenanceEntry(version)
    }

    fun fallbackMaintenanceEntry(version: InstalledAppVersion): ReleaseNoteEntry {
        return ReleaseNoteEntry(
            versionCode = version.versionCode,
            versionName = version.versionName,
            titleRes = R.string.update_notif_title,
            summaryRes = R.string.update_maintenance_summary,
            releaseDateRes = null,
            newFeatures = emptyList(),
            improvements = emptyList(),
            bugFixes = emptyList(),
            maintenanceMessageRes = R.string.update_maintenance_message,
            isFallback = true
        )
    }
}
