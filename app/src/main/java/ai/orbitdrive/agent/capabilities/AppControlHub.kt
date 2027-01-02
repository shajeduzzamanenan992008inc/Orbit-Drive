package ai.orbitdrive.agent.capabilities

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import ai.orbitdrive.agent.security.AuditCategory
import ai.orbitdrive.agent.security.AuditOutcome
import ai.orbitdrive.agent.security.ModeAAuditLog
import java.util.Calendar
import java.util.Locale

enum class AppFilterMode(val labelEn: String, val labelBn: String) {
    ALL("All", "সব"),
    FAVORITES("Favorites", "প্রিয়"),
    USER("User", "ইউজার"),
    SYSTEM("System", "সিস্টেম")
}

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val versionName: String,
    val isSystemApp: Boolean
)

data class AppUsageSummary(
    val packageName: String,
    val totalTimeForegroundMs: Long,
    val lastTimeUsedMs: Long
)

/**
 * Rootless App Control & Usage Launcher using strictly public Android APIs:
 * - Launcher catalog via PackageManager.queryIntentActivities
 * - Search, filter (All/Favorites/User/System), and local favorites persistence
 * - Official App Info, official ACTION_DELETE uninstall prompt (never silent),
 *   and official package installer Intent (never silent)
 * - Foreground app detection & today's usage stats via UsageStatsManager
 *   strictly gated behind Usage Access (AppOpsManager).
 */
object AppControlHub {
    private const val PREFS_NAME = "orbitdrive_app_control"
    private const val KEY_FAVORITES = "favorite_packages"

    /**
     * Pure filtering helper (JVM-unit-testable without Android Context).
     */
    fun filterApps(
        apps: List<InstalledAppEntry>,
        query: String,
        filterMode: AppFilterMode,
        favorites: Set<String>
    ): List<InstalledAppEntry> {
        val q = query.trim().lowercase(Locale.US)
        return apps.filter { entry ->
            val modeOk = when (filterMode) {
                AppFilterMode.ALL -> true
                AppFilterMode.FAVORITES -> entry.packageName in favorites
                AppFilterMode.USER -> !entry.isSystemApp
                AppFilterMode.SYSTEM -> entry.isSystemApp
            }
            if (!modeOk) return@filter false
            if (q.isEmpty()) return@filter true
            entry.label.lowercase(Locale.US).contains(q) ||
                entry.packageName.lowercase(Locale.US).contains(q)
        }.sortedWith(
            compareByDescending<InstalledAppEntry> { it.packageName in favorites }
                .thenBy { it.label.lowercase(Locale.US) }
        )
    }

    fun getFavorites(context: Context): Set<String> = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_FAVORITES, emptySet())
            ?.toSet()
            ?: emptySet()
    }.getOrDefault(emptySet())

    fun toggleFavorite(context: Context, packageName: String): Set<String> {
        val clean = packageName.trim()
        if (clean.isEmpty()) return getFavorites(context)
        val current = getFavorites(context).toMutableSet()
        if (!current.add(clean)) current.remove(clean)
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_FAVORITES, current)
                .apply()
        }
        return current
    }

    @Suppress("DEPRECATION")
    fun listLauncherApps(context: Context): List<InstalledAppEntry> = runCatching {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            pm.queryIntentActivities(intent, 0)
        }
        val seen = HashSet<String>()
        val result = ArrayList<InstalledAppEntry>(resolved.size)
        for (info in resolved) {
            val act = info.activityInfo ?: continue
            val pkg = act.packageName ?: continue
            if (!seen.add(pkg)) continue
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            val pkgInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    pm.getPackageInfo(pkg, 0)
                }
            }.getOrNull()
            val appFlags = act.applicationInfo?.flags ?: 0
            val isSystem = (appFlags and ApplicationInfo.FLAG_SYSTEM) != 0
            val version = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: "—"
            result.add(
                InstalledAppEntry(
                    packageName = pkg,
                    label = label.ifBlank { pkg },
                    versionName = version,
                    isSystemApp = isSystem
                )
            )
        }
        result.sortedBy { it.label.lowercase(Locale.US) }
    }.getOrDefault(emptyList())

    fun launchApp(context: Context, packageName: String): Boolean {
        val clean = packageName.trim()
        if (clean.isEmpty()) return false
        val ok = runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(clean) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        ModeAAuditLog.record(
            category = AuditCategory.APP_CONTROL,
            action = "launch_app",
            outcome = if (ok) AuditOutcome.ALLOWED else AuditOutcome.FAILED,
            detail = if (ok) "Launched $clean" else "Could not launch $clean",
            context = context
        )
        return ok
    }

    fun openAppInfo(context: Context, packageName: String): Boolean {
        val clean = packageName.trim()
        if (clean.isEmpty()) return false
        val ok = runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$clean")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        ModeAAuditLog.record(
            category = AuditCategory.APP_CONTROL,
            action = "open_app_info",
            outcome = if (ok) AuditOutcome.ALLOWED else AuditOutcome.FAILED,
            detail = "App Info requested for $clean",
            context = context
        )
        return ok
    }

    /**
     * Launches Android's official user-confirmed uninstall prompt (never silent).
     */
    fun openUninstallConfirmation(context: Context, packageName: String): Boolean {
        val clean = packageName.trim()
        if (clean.isEmpty()) return false
        val ok = runCatching {
            val intent = Intent(
                Intent.ACTION_DELETE,
                Uri.parse("package:$clean")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        ModeAAuditLog.record(
            category = AuditCategory.APP_CONTROL,
            action = "uninstall_prompt",
            outcome = if (ok) AuditOutcome.CONFIRMED else AuditOutcome.FAILED,
            detail = "Opened official uninstall confirmation for $clean",
            context = context
        )
        return ok
    }

    /**
     * Launches Android's official APK installer UI (never silent install).
     */
    fun openApkInstaller(context: Context, apkUri: Uri): Boolean {
        val ok = runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        ModeAAuditLog.record(
            category = AuditCategory.APP_CONTROL,
            action = "apk_install_prompt",
            outcome = if (ok) AuditOutcome.CONFIRMED else AuditOutcome.FAILED,
            detail = if (ok) "Opened official APK installer prompt" else "Failed to open APK installer",
            context = context
        )
        return ok
    }

    fun detectForegroundPackage(context: Context): String? {
        if (!ModeACapabilityRegistry.isUsageAccessGranted(context)) return null
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
            val end = System.currentTimeMillis()
            val start = end - 5 * 60 * 1000L
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
                ?: return null
            stats.maxByOrNull { it.lastTimeUsed }?.packageName
        }.getOrNull()
    }

    fun getTodayUsageStats(context: Context, limit: Int = 5): List<AppUsageSummary> {
        if (!ModeACapabilityRegistry.isUsageAccessGranted(context)) return emptyList()
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, now)
                ?: return emptyList()
            stats
                .filter { it.totalTimeInForeground > 0L }
                .groupBy { it.packageName }
                .map { (pkg, entries) ->
                    AppUsageSummary(
                        packageName = pkg,
                        totalTimeForegroundMs = entries.sumOf { it.totalTimeInForeground },
                        lastTimeUsedMs = entries.maxOf { it.lastTimeUsed }
                    )
                }
                .sortedByDescending { it.totalTimeForegroundMs }
                .take(limit.coerceIn(1, 20))
        }.getOrDefault(emptyList())
    }
}
