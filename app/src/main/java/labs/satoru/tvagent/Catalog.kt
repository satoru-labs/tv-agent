package labs.satoru.tvagent

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

internal class Catalog(private val context: Context) {
    private val pm = context.packageManager

    // Resolve every session. The model only sees ephemeral numbers and display names.
    @Suppress("DEPRECATION")
    fun installed(): List<App> {
        val apps = linkedMapOf<String, App>()
        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            val matches = if (intent.action == Settings.ACTION_SETTINGS)
                listOfNotNull(pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY))
            else pm.queryIntentActivities(intent, 0)
            for (result in matches) {
                val info = result.activityInfo ?: continue
                val pkg = info.packageName
                if (!info.enabled || !info.exported || !info.applicationInfo.enabled ||
                    pkg == context.packageName || pkg in apps ||
                    (info.permission != null && context.checkSelfPermission(info.permission) != PackageManager.PERMISSION_GRANTED)) continue
                val label = info.loadLabel(pm).toString().replace(Regex("[\\p{C}\\s]+"), " ").trim().take(48)
                if (label.isEmpty()) continue
                apps[pkg] = App(label, pkg, info.name, intent.categories?.firstOrNull().orEmpty(),
                    requireNotNull(intent.action))
            }
        }
        return apps.values.sortedBy { it.name }
    }

    fun launch(app: App) {
        check(app in installed()) { "application changed" }
        // Reuse the exact launch capability that Android resolved for this session.
        val intent = Intent(app.launchAction)
        if (app.category.isNotEmpty()) intent.addCategory(app.category)
        intent.component = ComponentName(app.pkg, app.activity)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    }
}
