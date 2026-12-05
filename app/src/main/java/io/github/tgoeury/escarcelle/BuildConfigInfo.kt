package io.github.tgoeury.escarcelle

import android.content.Context

object BuildConfigInfo {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    /** versionCode installé : comparé à celui de la version disponible sur le serveur (ADR-047). */
    fun versionCode(context: Context): Long =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrNull() ?: 0L

    /** Valeur de l'en-tête X-Escarcelle-App. */
    fun appHeader(context: Context): String = "android/${versionCode(context)}/${versionName(context)}"
}
