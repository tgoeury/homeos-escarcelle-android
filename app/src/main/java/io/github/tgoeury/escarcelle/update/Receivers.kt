package io.github.tgoeury.escarcelle.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import io.github.tgoeury.escarcelle.EscarcelleApp

/** Statut renvoyé par PackageInstaller pour la session ouverte par [Updater]. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as EscarcelleApp).container.updater
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            // Première mise à jour (ou Android < 12) : écran de confirmation du système.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm == null) {
                    updater.onInstallFailed(null)
                } else {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            // Le système relance l'appli à jour : rien à faire ici (voir PackageReplacedReceiver).
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.onInstallAborted()
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w("Escarcelle", "installation refusée ($status) : $message")
                updater.onInstallFailed(message)
            }
        }
    }
}

/** L'appli vient d'être mise à jour : on efface l'APK téléchargé et on le signale. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val updater = (context.applicationContext as EscarcelleApp).container.updater
        updater.cleanUp()
        updater.notifyInstalled()
    }
}
