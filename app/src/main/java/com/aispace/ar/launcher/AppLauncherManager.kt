package com.aispace.ar.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.aispace.ar.spatialmemory.LauncherAppMetaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AppCategory(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    RECENT("Recent"),
    PRODUCTIVITY("Productivity"),
    COMMUNICATION("Communication"),
    MEDIA("Media"),
    UTILITIES("Utilities")
}

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val icon: ImageBitmap?,
    val isFavorite: Boolean = false,
    val isPinnedToDock: Boolean = false,
    val lastOpenedAt: Long = 0L,
    val openCount: Int = 0
)

class AppLauncherManager(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    suspend fun discoverLaunchableApps(metaList: List<LauncherAppMetaEntity>): List<InstalledAppEntry> =
        withContext(Dispatchers.IO) {
            val metaMap = metaList.associateBy { it.packageName }
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }

            val seen = HashSet<String>()
            resolved.mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null

                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                val drawable = runCatching { info.loadIcon(pm) }.getOrNull()
                val iconBitmap = drawable?.let { drawableToImageBitmap(it) }
                val meta = metaMap[pkg]
                val appInfo = info.activityInfo?.applicationInfo
                val category = classifyApp(pkg, label, appInfo)

                InstalledAppEntry(
                    packageName = pkg,
                    label = label,
                    category = category,
                    icon = iconBitmap,
                    isFavorite = meta?.isFavorite ?: false,
                    isPinnedToDock = meta?.isPinnedToDock ?: false,
                    lastOpenedAt = meta?.lastOpenedAt ?: 0L,
                    openCount = meta?.openCount ?: 0
                )
            }.sortedWith(
                compareByDescending<InstalledAppEntry> { it.isPinnedToDock }
                    .thenByDescending { it.isFavorite }
                    .thenBy { it.label.lowercase() }
            )
        }

    fun launchApp(packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun findBestMatchPackage(query: String, apps: List<InstalledAppEntry>): InstalledAppEntry? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        return apps.firstOrNull { it.label.lowercase() == q }
            ?: apps.firstOrNull { it.label.lowercase().contains(q) }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(q) }
    }

    private fun classifyApp(pkg: String, label: String, appInfo: ApplicationInfo?): AppCategory {
        val p = pkg.lowercase()
        val l = label.lowercase()
        return when {
            p.contains("whatsapp") || p.contains("gm") || p.contains("mail") ||
                p.contains("messaging") || p.contains("telegram") || p.contains("discord") ||
                l.contains("mail") || l.contains("chat") -> AppCategory.COMMUNICATION

            p.contains("youtube") || p.contains("gallery") || p.contains("camera") ||
                p.contains("spotify") || p.contains("music") || p.contains("video") ||
                p.contains("netflix") || l.contains("camera") || l.contains("gallery") -> AppCategory.MEDIA

            p.contains("chrome") || p.contains("docs") || p.contains("drive") ||
                p.contains("notes") || p.contains("calendar") || p.contains("maps") ||
                p.contains("openai") || p.contains("anthropic") -> AppCategory.PRODUCTIVITY

            appInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> when (appInfo.category) {
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.PRODUCTIVITY
                ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.COMMUNICATION
                ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> AppCategory.MEDIA
                else -> AppCategory.UTILITIES
            }

            else -> AppCategory.UTILITIES
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap? {
        return try {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                val bmp = drawable.bitmap
                if (bmp.width <= 96 && bmp.height <= 96) {
                    bmp.asImageBitmap()
                } else {
                    Bitmap.createScaledBitmap(bmp, 72, 72, true).asImageBitmap()
                }
            } else {
                val size = 72
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
                bmp.asImageBitmap()
            }
        } catch (_: Throwable) {
            null
        }
    }
}
