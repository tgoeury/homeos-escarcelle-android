package io.github.tgoeury.escarcelle.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Champs modifiables des objets, au format exact de l'API du serveur (`data` de l'enveloppe
 * {id, data, meta}). Les noms JSON suivent le serveur ; ne pas ajouter de champ inconnu de lui :
 * il refuserait la modification (schémas en extra="forbid").
 */
val WireJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

object Entity {
    const val HOUSEHOLD = "household"
    const val PERSON = "person"
    const val ACCOUNT = "account"
    const val BUDGET_LINE = "budget_line"
    const val BUDGET_LIMIT = "budget_limit"
    const val GOAL = "goal"
    const val RECURRING = "recurring"
    const val OPERATION = "operation"
    const val GOAL_ENTRY = "goal_entry"
    const val SETTLEMENT = "settlement"
    const val ATTACHMENT = "attachment"
    const val MERCHANT_RULE = "merchant_rule"

    /** Ordre d'envoi : les références avant ce qui les vise (le serveur trie aussi). */
    val ORDER = listOf(
        HOUSEHOLD, PERSON, ACCOUNT, BUDGET_LINE, BUDGET_LIMIT, GOAL, RECURRING,
        OPERATION, GOAL_ENTRY, SETTLEMENT, ATTACHMENT, MERCHANT_RULE,
    )
}

const val HOUSEHOLD_ID = "00000000-0000-7000-8000-000000000001"

@Serializable
data class HouseholdData(
    val name: String = "",
    val currency: String = "EUR",
    val locale: String = "fr",
    @SerialName("alert_threshold_pct") val alertThresholdPct: Int = 90,
    @SerialName("match_tolerance_days") val matchToleranceDays: Int = 3,
    @SerialName("goal_warning_days") val goalWarningDays: Int = 14,
    @SerialName("default_split") val defaultSplit: Map<String, Int> = emptyMap(),
    @SerialName("public_url") val publicUrl: String? = null,
    /** Mode « compte joint » (ADR-045) : un compte sans titulaire est le pot commun. */
    @SerialName("joint_account_mode") val jointAccountMode: Boolean = false,
)

@Serializable
data class PersonData(
    val name: String,
    val color: String? = null,
    val position: Int = 0,
    val active: Boolean = true,
)

@Serializable
data class AccountData(
    val name: String,
    val bank: String? = null,
    val kind: String = "checking",
    @SerialName("owner_id") val ownerId: String? = null,
    @SerialName("iban_hint") val ibanHint: String? = null,
    val archived: Boolean = false,
    /** Dernier recalage « Ajuster au solde de la banque » : date ISO et solde en centimes signés. */
    @SerialName("balance_date") val balanceDate: String? = null,
    @SerialName("balance_amount") val balanceAmount: Long? = null,
)

@Serializable
data class BudgetLineData(
    val name: String,
    val kind: String = "expense",
    @SerialName("parent_id") val parentId: String? = null,
    val icon: String? = null,
    val color: String? = null,
    val position: Int = 0,
    val archived: Boolean = false,
    @SerialName("seed_key") val seedKey: String? = null,
)

@Serializable
data class BudgetLimitData(
    @SerialName("budget_line_id") val budgetLineId: String? = null,
    @SerialName("person_id") val personId: String? = null,
    val period: String,
    val amount: Long,
    @SerialName("starts_on") val startsOn: String? = null,
    @SerialName("ends_on") val endsOn: String? = null,
    val active: Boolean = true,
)

@Serializable
data class AllocationData(
    @SerialName("budget_line_id") val budgetLineId: String,
    val amount: Long,
)

@Serializable
data class ShareData(
    @SerialName("person_id") val personId: String,
    val weight: Int,
)

@Serializable
data class OperationData(
    val date: String,
    val direction: String,
    val kind: String,
    val amount: Long,
    val origin: String? = null,
    val note: String? = null,
    @SerialName("account_id") val accountId: String? = null,
    @SerialName("paid_by") val paidBy: String? = null,
    val shared: Boolean = true,
    val source: String = "manual",
    @SerialName("recurring_id") val recurringId: String? = null,
    @SerialName("transfer_role") val transferRole: String? = null,
    @SerialName("counterpart_account_id") val counterpartAccountId: String? = null,
    @SerialName("counterpart_operation_id") val counterpartOperationId: String? = null,
    @SerialName("topup_line_id") val topupLineId: String? = null,
    @SerialName("topup_period") val topupPeriod: String? = null,
    @SerialName("goal_id") val goalId: String? = null,
    val allocations: List<AllocationData> = emptyList(),
    val shares: List<ShareData> = emptyList(),
)

@Serializable
data class RecurringData(
    val name: String,
    val kind: String = "bill",
    val icon: String? = null,
    val amount: Long,
    val estimated: Boolean = false,
    val frequency: String = "monthly",
    @SerialName("anchor_date") val anchorDate: String,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("account_id") val accountId: String? = null,
    @SerialName("budget_line_id") val budgetLineId: String? = null,
    @SerialName("paid_by") val paidBy: String? = null,
    val shared: Boolean = true,
    val active: Boolean = true,
)

@Serializable
data class GoalData(
    val name: String,
    val icon: String? = null,
    val target: Long,
    val deadline: String? = null,
    @SerialName("person_id") val personId: String? = null,
    val note: String? = null,
    val archived: Boolean = false,
)

@Serializable
data class GoalEntryData(
    @SerialName("goal_id") val goalId: String,
    val date: String,
    val amount: Long,
    @SerialName("person_id") val personId: String? = null,
    val note: String? = null,
)

@Serializable
data class SettlementData(
    @SerialName("from_person_id") val fromPersonId: String,
    @SerialName("to_person_id") val toPersonId: String,
    val amount: Long,
    val date: String,
    val note: String? = null,
)

@Serializable
data class AttachmentData(
    @SerialName("operation_id") val operationId: String? = null,
    val mime: String,
    @SerialName("original_name") val originalName: String? = null,
)

@Serializable
data class MerchantRuleData(
    val pattern: String,
    @SerialName("budget_line_id") val budgetLineId: String,
    val hits: Int = 0,
)

/** Objet typé, avec ses métadonnées utiles à l'interface. */
data class Item<T>(
    val id: String,
    val data: T,
    val updatedAt: Long,
    val updatedBy: String?,
    val pending: Boolean,
    val syncError: String?,
    val meta: Map<String, String?> = emptyMap(),
)
