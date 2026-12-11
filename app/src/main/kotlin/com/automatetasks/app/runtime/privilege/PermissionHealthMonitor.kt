package com.automatetasks.app.runtime.privilege

import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.automatetasks.app.core.model.PrivilegeLevel

data class HealthSnapshot(
    val isIgnoringBatteryOptimizations: Boolean,
    val standbyBucketLabel: String,
    val highestPrivilegeLevel: PrivilegeLevel,
    val isShizukuReady: Boolean,
    val hasWriteSecureSettings: Boolean,
    val isAccessibilityEnabled: Boolean,
    val isRestrictedSettingsApplicable: Boolean,
    val android16ProtectionGracefulMode: Boolean,
)

class PermissionHealthMonitor(
    private val context: Context,
    private val privilegeManager: PrivilegeManager,
) {

    fun captureSnapshot(): HealthSnapshot {
        val ignoringBattery = queryIgnoringBatteryOptimizations()
        val standbyLabel = queryStandbyBucketLabel()
        val highestPrivilege = privilegeManager.getExecutionPrivilegeLevel()
        val shizukuReady = privilegeManager.isShizukuAuthorized()
        val writeSecure = privilegeManager.hasWriteSecureSettingsPermission()
        val accessibilityEnabled = privilegeManager.isAccessibilityEnabled()
        val restrictedSettingsApplicable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val android16GracefulMode = Build.VERSION.SDK_INT >= ANDROID_16_API_LEVEL

        return HealthSnapshot(
            isIgnoringBatteryOptimizations = ignoringBattery,
            standbyBucketLabel = standbyLabel,
            highestPrivilegeLevel = highestPrivilege,
            isShizukuReady = shizukuReady,
            hasWriteSecureSettings = writeSecure,
            isAccessibilityEnabled = accessibilityEnabled,
            isRestrictedSettingsApplicable = restrictedSettingsApplicable,
            android16ProtectionGracefulMode = android16GracefulMode,
        )
    }

    fun mapStandbyBucket(bucket: Int): String = when (bucket) {
        STANDBY_BUCKET_EXEMPTED -> "Exempted"
        UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "Active"
        UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "Working Set"
        UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "Frequent"
        UsageStatsManager.STANDBY_BUCKET_RARE -> "Rare"
        STANDBY_BUCKET_RESTRICTED -> "Restricted"
        else -> "Unknown ($bucket)"
    }

    private fun queryIgnoringBatteryOptimizations(): Boolean = try {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    } catch (_: Throwable) {
        false
    }

    private fun queryStandbyBucketLabel(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return "Unavailable"
        }
        return try {
            val usageStatsManager =
                context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                    ?: return "Unknown"
            mapStandbyBucket(usageStatsManager.appStandbyBucket)
        } catch (_: Throwable) {
            "Unknown"
        }
    }

    companion object {
        private const val ANDROID_16_API_LEVEL = 36
        private const val STANDBY_BUCKET_EXEMPTED = 5
        private const val STANDBY_BUCKET_RESTRICTED = 45
    }
}
