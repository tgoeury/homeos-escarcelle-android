package io.github.tgoeury.escarcelle

import android.app.Application
import io.github.tgoeury.escarcelle.data.sync.SyncScheduler
import kotlinx.coroutines.launch

class EscarcelleApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.scope.launch {
            if (container.prefs.current().paired) {
                SyncScheduler.periodic(this@EscarcelleApp)
                SyncScheduler.soon(this@EscarcelleApp, delaySeconds = 0)
            }
        }
    }
}
