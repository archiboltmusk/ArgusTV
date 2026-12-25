package app.argus.tv.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class InstalledTvApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isLeanback: Boolean
)

/**
 * Discovers installed TV and family-essential apps, pinning favorites first so
 * nobody ever digs through cluttered system menus.
 */
object AppLauncherRepo {
    private val priorityOrder = listOf(
        "com.nuvio.tv",
        "org.videolan.vlc",
        "org.smarttube.beta",
        "org.smarttube.stable",
        "com.google.android.youtube.tv",
        "com.neilturner.aerialviews",
        "net.damota.android.tvcalibration",
        "com.android.tv.settings",
        "com.htc.luminaos"
    )

    fun loadApps(context: Context): List<InstalledTvApp> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val seen = LinkedHashMap<String, InstalledTvApp>()

        fun collect(category: String, isLeanback: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            for (ri in resolved) {
                val pkg = ri.activityInfo.packageName
                if (pkg == selfPkg || seen.containsKey(pkg)) continue
                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
                val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                seen[pkg] = InstalledTvApp(pkg, label, icon, isLeanback)
            }
        }

        collect(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        collect(Intent.CATEGORY_LAUNCHER, false)

        return seen.values.sortedWith(
            compareBy<InstalledTvApp> {
                val idx = priorityOrder.indexOf(it.packageName)
                if (idx >= 0) idx else priorityOrder.size
            }.thenBy { it.label.lowercase() }
        )
    }

    fun launch(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
