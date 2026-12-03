package io.github.tgoeury.escarcelle.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Accès au réseau local. À partir d'Android 17, une app qui cible l'API 37 doit obtenir
 * ACCESS_LOCAL_NETWORK (groupe « Appareils à proximité ») pour joindre une adresse privée
 * comme 192.168.1.19 : sans elle, toute connexion au serveur de la maison échoue.
 * Avant Android 17, la permission INTERNET suffit.
 */
object LocalNetwork {
    const val PERMISSION = Manifest.permission.ACCESS_LOCAL_NETWORK

    fun granted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 37 ||
            ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED
}

/**
 * Renvoie une fonction qui exécute l'action tout de suite si l'accès au réseau local est
 * accordé, sinon le demande d'abord : l'action s'exécute après acceptation, [onDenied] après refus.
 */
@Composable
fun rememberLocalNetworkAccess(onDenied: () -> Unit = {}): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val action = pending
        pending = null
        if (ok) action?.invoke() else onDenied()
    }
    return remember(launcher) {
        { action ->
            if (LocalNetwork.granted(context)) {
                action()
            } else {
                pending = action
                launcher.launch(LocalNetwork.PERMISSION)
            }
        }
    }
}
