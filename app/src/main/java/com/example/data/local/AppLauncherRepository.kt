package com.example.data.local

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.example.data.model.LauncherAppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppLauncherRepository(private val context: Context) {

    suspend fun loadInstalledApps(): List<LauncherAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val selfPackage = context.packageName
        val resolved = runCatching {
            pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        }.getOrElse {
            runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
        }

        resolved
            .mapNotNull { info ->
                val activity = info.activityInfo ?: return@mapNotNull null
                if (activity.packageName == selfPackage) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                    .ifBlank { activity.packageName }
                LauncherAppItem(
                    packageName = activity.packageName,
                    activityName = activity.name,
                    label = label,
                    isSpotify = activity.packageName == "com.spotify.music"
                )
            }
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .sortedWith(compareByDescending<LauncherAppItem> { it.isSpotify }.thenBy { it.label.lowercase() })
    }

    fun isDefaultHomeLauncher(): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolved = runCatching {
            context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull()
        return resolved?.activityInfo?.packageName == context.packageName
    }

    fun buildLaunchAppIntent(app: LauncherAppItem): Intent {
        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(app.packageName, app.activityName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
    }

    fun buildHomeSettingsIntent(): Intent {
        return Intent(Settings.ACTION_HOME_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
