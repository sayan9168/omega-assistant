package com.omega.assistant.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build

/** Permission metadata visible to the user; it is not evidence of network behavior. */
data class AppPermissionSummary(
    val appName: String,
    val packageName: String,
    val grantedDangerousPermissions: List<String>
)

/** Scans launcher-visible apps only; deliberately avoids QUERY_ALL_PACKAGES. */
object AppPrivacyScanner {
    fun scan(context: Context): List<AppPermissionSummary> {
        val packageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchers = if (Build.VERSION.SDK_INT >= 33) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

        return launchers
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .mapNotNull { packageName ->
                try {
                    val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
                        packageManager.getPackageInfo(
                            packageName,
                            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
                    }
                    val granted = packageInfo.requestedPermissions.orEmpty().filter { permission ->
                        val dangerous = runCatching {
                            val info = if (Build.VERSION.SDK_INT >= 33) {
                                packageManager.getPermissionInfo(permission, PackageManager.PermissionInfoFlags.of(0L))
                            } else {
                                @Suppress("DEPRECATION")
                                packageManager.getPermissionInfo(permission, 0)
                            }
                            (info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE) == PermissionInfo.PROTECTION_DANGEROUS
                        }.getOrDefault(false)
                        dangerous && packageManager.checkPermission(permission, packageName) == PackageManager.PERMISSION_GRANTED
                    }.map { it.substringAfterLast('.').lowercase().replace('_', ' ') }

                    val rawName = packageInfo.applicationInfo?.loadLabel(packageManager)?.toString() ?: packageName
                    val appName = ScreenTextSafety.sanitizeScreenLabel(rawName)
                        .take(MAX_APP_NAME_CHARS).ifBlank { "Unknown app" }
                    AppPermissionSummary(appName, packageName, granted)
                } catch (_: Exception) {
                    null
                }
            }
            .sortedBy { it.appName.lowercase() }
            .take(MAX_VISIBLE_APPS)
    }

    const val MAX_VISIBLE_APPS = 100
    const val MAX_APP_NAME_CHARS = 80
}
