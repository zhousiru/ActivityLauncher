package de.szalkowski.activitylauncher.tv

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import de.szalkowski.activitylauncher.R

internal fun AppCompatActivity.showDeveloperOptions() {
    val firmware = "${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n${Build.DISPLAY}"
    // AOSP TvSettings also registers the older com.android.settings action.
    val actions = listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "com.android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
    val targets =
        actions.flatMap { action ->
            packageManager.queryIntentActivities(Intent(action), PackageManager.MATCH_DEFAULT_ONLY).mapNotNull { result ->
                val info = result.activityInfo
                val system = info.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (!system || !info.exported) return@mapNotNull null
                Intent(action).setComponent(ComponentName(info.packageName, info.name))
            }
        }.distinctBy { it.component }

    val dialog =
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.tv_developer_options) + "\n" + firmware)
            .setNegativeButton(android.R.string.cancel, null)
    if (targets.isEmpty()) {
        dialog.setMessage(R.string.tv_developer_options_missing)
    } else {
        val names = targets.map { requireNotNull(it.component).flattenToShortString() }
        dialog.setItems(names.toTypedArray()) { _, index ->
            val target = targets[index]
            try {
                startActivity(target)
            } catch (_: ActivityNotFoundException) {
                showSettingsError(names[index])
            } catch (_: SecurityException) {
                showSettingsError(names[index])
            }
        }
    }
    dialog.show()
}

private fun AppCompatActivity.showSettingsError(component: String) {
    AlertDialog.Builder(this)
        .setMessage(getString(R.string.tv_developer_options_unavailable, component))
        .setPositiveButton(android.R.string.ok, null)
        .show()
}
