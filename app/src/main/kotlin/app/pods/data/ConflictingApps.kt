package app.pods.data

import android.content.Context
import android.content.pm.PackageManager

/** Other AirPods apps that also hold the single AAP connection. Declared in <queries> in the manifest. */
object ConflictingApps {
    private val known = mapOf(
        "eu.darken.capod" to "CAPod",
        "me.kavishdevar.librepods" to "LibrePods",
    )

    fun installed(context: Context): List<String> = known.mapNotNull { (pkg, name) ->
        runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            if (info.enabled) name else null
        }.getOrNull()
    }
}
