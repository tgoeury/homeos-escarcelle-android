package io.github.tgoeury.escarcelle.data

import io.github.tgoeury.escarcelle.core.Clock
import io.github.tgoeury.escarcelle.core.Ids
import io.github.tgoeury.escarcelle.data.local.Doc
import io.github.tgoeury.escarcelle.data.local.DocDao
import io.github.tgoeury.escarcelle.data.model.AccountData
import io.github.tgoeury.escarcelle.data.model.AttachmentData
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.GoalData
import io.github.tgoeury.escarcelle.data.model.GoalEntryData
import io.github.tgoeury.escarcelle.data.model.HOUSEHOLD_ID
import io.github.tgoeury.escarcelle.data.model.HouseholdData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.MerchantRuleData
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.PersonData
import io.github.tgoeury.escarcelle.data.model.RecurringData
import io.github.tgoeury.escarcelle.data.model.SettlementData
import io.github.tgoeury.escarcelle.data.model.WireJson
import io.github.tgoeury.escarcelle.data.prefs.Prefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate

/**
 * Accès typé aux objets locaux. Toute écriture est locale d'abord : l'objet est marqué à
 * envoyer et la synchronisation est demandée (elle attendra le réseau du serveur).
 */
class Repository(
    private val dao: DocDao,
    private val prefs: Prefs,
    private val requestSync: () -> Unit,
) {
    private fun <T> decode(doc: Doc, serializer: KSerializer<T>): Item<T>? = try {
        Item(
            id = doc.id,
            data = WireJson.decodeFromString(serializer, doc.data),
            updatedAt = doc.updatedAt,
            updatedBy = doc.updatedBy,
            pending = doc.dirty,
            syncError = doc.syncError,
            meta = doc.meta?.let { m ->
                (WireJson.parseToJsonElement(m) as? JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull }
            }.orEmpty(),
        )
    } catch (e: Exception) {
        null // objet d'une version future du serveur : ignoré plutôt que de planter
    }

    fun <T> observe(entity: String, serializer: KSerializer<T>): Flow<List<Item<T>>> =
        dao.observe(entity).map { docs -> docs.mapNotNull { decode(it, serializer) } }

    fun <T> observeBetween(entity: String, serializer: KSerializer<T>, from: LocalDate, to: LocalDate): Flow<List<Item<T>>> =
        dao.observeBetween(entity, from.toString(), to.toString()).map { docs -> docs.mapNotNull { decode(it, serializer) } }

    fun <T> observeOne(entity: String, id: String, serializer: KSerializer<T>): Flow<Item<T>?> =
        dao.observeOne(entity, id).map { doc -> doc?.takeIf { !it.deleted }?.let { decode(it, serializer) } }

    suspend fun <T> all(entity: String, serializer: KSerializer<T>): List<Item<T>> =
        dao.all(entity).mapNotNull { decode(it, serializer) }

    suspend fun <T> get(entity: String, id: String, serializer: KSerializer<T>): Item<T>? =
        dao.get(entity, id)?.takeIf { !it.deleted }?.let { decode(it, serializer) }

    /** Crée ou remplace l'objet `id` (nouvel identifiant si null) ; renvoie l'identifiant. */
    suspend fun <T> save(entity: String, data: T, serializer: KSerializer<T>, id: String? = null): String {
        val objectId = id ?: Ids.uuid7()
        val previous = dao.get(entity, objectId)
        val settings = prefs.current()
        val json = WireJson.encodeToString(serializer, data)
        val day = (WireJson.parseToJsonElement(json) as? JsonObject)?.get("date")?.let { (it as? JsonPrimitive)?.contentOrNull }
        dao.put(
            Doc(
                entity = entity,
                id = objectId,
                data = json,
                meta = previous?.meta,
                // Toujours croissant, même si l'horloge du téléphone recule.
                updatedAt = maxOf(Clock.nowMs(), (previous?.updatedAt ?: 0) + 1),
                updatedBy = settings.personId,
                deviceId = settings.deviceId,
                deleted = false,
                revision = previous?.revision ?: 0,
                dirty = true,
                syncError = null,
                day = day,
            ),
        )
        requestSync()
        return objectId
    }

    suspend fun delete(entity: String, id: String) {
        val previous = dao.get(entity, id) ?: return
        val settings = prefs.current()
        dao.put(
            previous.copy(
                updatedAt = maxOf(Clock.nowMs(), previous.updatedAt + 1),
                updatedBy = settings.personId,
                deviceId = settings.deviceId,
                deleted = true,
                dirty = true,
                syncError = null,
            ),
        )
        requestSync()
    }

    // ── Accès nommés ─────────────────────────────────────────────────────────────────────
    val household: Flow<HouseholdData> =
        observeOne(Entity.HOUSEHOLD, HOUSEHOLD_ID, HouseholdData.serializer()).map { it?.data ?: HouseholdData() }
    val persons = observe(Entity.PERSON, PersonData.serializer())
    val accounts = observe(Entity.ACCOUNT, AccountData.serializer())
    val lines = observe(Entity.BUDGET_LINE, BudgetLineData.serializer())
    val limits = observe(Entity.BUDGET_LIMIT, BudgetLimitData.serializer())
    val operations = observe(Entity.OPERATION, OperationData.serializer())
    val recurring = observe(Entity.RECURRING, RecurringData.serializer())
    val goals = observe(Entity.GOAL, GoalData.serializer())
    val goalEntries = observe(Entity.GOAL_ENTRY, GoalEntryData.serializer())
    val settlements = observe(Entity.SETTLEMENT, SettlementData.serializer())
    val attachments = observe(Entity.ATTACHMENT, AttachmentData.serializer())
    val merchantRules = observe(Entity.MERCHANT_RULE, MerchantRuleData.serializer())
    val pendingCount: Flow<Int> = dao.observeDirtyCount()
    val errorCount: Flow<Int> = dao.observeErrorCount()

    fun operationsBetween(from: LocalDate, to: LocalDate) =
        observeBetween(Entity.OPERATION, OperationData.serializer(), from, to)

    suspend fun householdNow(): HouseholdData =
        get(Entity.HOUSEHOLD, HOUSEHOLD_ID, HouseholdData.serializer())?.data ?: HouseholdData()

    suspend fun saveHousehold(data: HouseholdData) =
        save(Entity.HOUSEHOLD, data, HouseholdData.serializer(), HOUSEHOLD_ID)

    suspend fun saveOperation(data: OperationData, id: String? = null) =
        save(Entity.OPERATION, data, OperationData.serializer(), id)

    suspend fun clearAll() = dao.clear()
}
