package io.github.tgoeury.escarcelle.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "escarcelle")

/** Thème de l'app : Nocturne (système, clair, sombre) ou charte homeOS des services de la maison. */
enum class ThemeMode { SYSTEM, LIGHT, DARK, HOMEOS }

/** Réglages du téléphone (A-13 : la personne est mémorisée, pas de connexion à refaire). */
data class Settings(
    val serverUrl: String? = null,
    val token: String? = null,
    val deviceId: String? = null,
    val personId: String? = null,
    val onboarded: Boolean = false,
    val cursor: Long = 0,
    val lastSyncAt: Long? = null,
    val lastSyncError: String? = null,
    val lastReachable: Boolean? = null,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val notifyBudget: Boolean = true,
    val notifyGoals: Boolean = true,
    val notifyWeekly: Boolean = true,
    val defaultAccountId: String? = null,
    val apiVersion: Int? = null,
) {
    val paired: Boolean get() = serverUrl != null && token != null
}

class Prefs(private val context: Context) {
    private object K {
        val serverUrl = stringPreferencesKey("server_url")
        val token = stringPreferencesKey("token")
        val deviceId = stringPreferencesKey("device_id")
        val personId = stringPreferencesKey("person_id")
        val onboarded = booleanPreferencesKey("onboarded")
        val cursor = longPreferencesKey("cursor")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val lastSyncError = stringPreferencesKey("last_sync_error")
        val lastReachable = booleanPreferencesKey("last_reachable")
        val theme = stringPreferencesKey("theme")
        val notifyBudget = booleanPreferencesKey("notify_budget")
        val notifyGoals = booleanPreferencesKey("notify_goals")
        val notifyWeekly = booleanPreferencesKey("notify_weekly")
        val defaultAccountId = stringPreferencesKey("default_account_id")
        val apiVersion = intPreferencesKey("api_version")
        val sentNotifications = stringSetPreferencesKey("sent_notifications")
        val updateLastCheck = longPreferencesKey("update_last_check")
        val updateNotifiedCode = longPreferencesKey("update_notified_code")
    }

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            serverUrl = p[K.serverUrl],
            token = p[K.token],
            deviceId = p[K.deviceId],
            personId = p[K.personId],
            onboarded = p[K.onboarded] ?: false,
            cursor = p[K.cursor] ?: 0,
            lastSyncAt = p[K.lastSyncAt],
            lastSyncError = p[K.lastSyncError],
            lastReachable = p[K.lastReachable],
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            notifyBudget = p[K.notifyBudget] ?: true,
            notifyGoals = p[K.notifyGoals] ?: true,
            notifyWeekly = p[K.notifyWeekly] ?: true,
            defaultAccountId = p[K.defaultAccountId],
            apiVersion = p[K.apiVersion],
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun paired(url: String, token: String, deviceId: String, apiVersion: Int) = context.store.edit {
        it[K.serverUrl] = url
        it[K.token] = token
        it[K.deviceId] = deviceId
        it[K.apiVersion] = apiVersion
        it[K.cursor] = 0
    }

    suspend fun setServerUrl(url: String) = context.store.edit { it[K.serverUrl] = url }
    suspend fun setPerson(id: String?) = context.store.edit { if (id == null) it.remove(K.personId) else it[K.personId] = id }
    suspend fun setOnboarded(done: Boolean) = context.store.edit { it[K.onboarded] = done }
    suspend fun setCursor(cursor: Long) = context.store.edit { it[K.cursor] = cursor }
    suspend fun setTheme(mode: ThemeMode) = context.store.edit { it[K.theme] = mode.name }
    suspend fun setDefaultAccount(id: String?) =
        context.store.edit { if (id == null) it.remove(K.defaultAccountId) else it[K.defaultAccountId] = id }

    suspend fun setNotifications(budget: Boolean? = null, goals: Boolean? = null, weekly: Boolean? = null) =
        context.store.edit { p ->
            budget?.let { p[K.notifyBudget] = it }
            goals?.let { p[K.notifyGoals] = it }
            weekly?.let { p[K.notifyWeekly] = it }
        }

    suspend fun syncResult(at: Long, reachable: Boolean, error: String?) = context.store.edit {
        if (reachable && error == null) it[K.lastSyncAt] = at
        it[K.lastReachable] = reachable
        if (error == null) it.remove(K.lastSyncError) else it[K.lastSyncError] = error
    }

    /** Notifications déjà envoyées (clé = limite/objectif + période), pour ne pas les répéter. */
    suspend fun sentNotifications(): Set<String> = context.store.data.first()[K.sentNotifications].orEmpty()

    suspend fun markNotified(keys: Collection<String>) = context.store.edit {
        val all = (it[K.sentNotifications].orEmpty() + keys).toList()
        it[K.sentNotifications] = all.takeLast(300).toSet()
    }

    // ── Mise à jour de l'appli (ADR-047) ─────────────────────────────────────────────────
    suspend fun updateLastCheck(): Long = context.store.data.first()[K.updateLastCheck] ?: 0L
    suspend fun updateNotifiedCode(): Long = context.store.data.first()[K.updateNotifiedCode] ?: 0L
    suspend fun setUpdateChecked(at: Long) = context.store.edit { it[K.updateLastCheck] = at }
    suspend fun setUpdateNotified(versionCode: Long) = context.store.edit { it[K.updateNotifiedCode] = versionCode }

    /** Oublie le serveur et toutes les préférences (réinitialisation complète). */
    suspend fun clear() = context.store.edit { it.clear() }
}
