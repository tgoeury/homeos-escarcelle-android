package io.github.tgoeury.escarcelle.ui

import io.github.tgoeury.escarcelle.core.Accounts
import io.github.tgoeury.escarcelle.core.Balance
import io.github.tgoeury.escarcelle.core.Budget
import io.github.tgoeury.escarcelle.core.Direction
import io.github.tgoeury.escarcelle.core.Kind
import io.github.tgoeury.escarcelle.core.Limit
import io.github.tgoeury.escarcelle.core.Movement
import io.github.tgoeury.escarcelle.core.LimitStatus
import io.github.tgoeury.escarcelle.core.Operation
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.Planned
import io.github.tgoeury.escarcelle.core.Settlement
import io.github.tgoeury.escarcelle.core.Window
import io.github.tgoeury.escarcelle.data.model.AccountData
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.RecurringData
import io.github.tgoeury.escarcelle.data.model.SettlementData
import io.github.tgoeury.escarcelle.data.toDomain
import io.github.tgoeury.escarcelle.data.plannedDues
import io.github.tgoeury.escarcelle.data.toDomainLines
import java.time.LocalDate

/** Enveloppe du mois : dépensé, échéances à venir (ADR-044) et limite. */
data class Envelope(val spent: Long, val planned: Long, val limit: Long) {
    /** Reste à dépenser une fois payées les échéances à venir. */
    val remaining: Long get() = (limit - spent - planned).coerceAtLeast(0)
}

/** Solde d'un compte recalé, pour la carte « Comptes » de l'accueil. */
data class AccountBalance(val id: String, val name: String, val balance: Long, val balanceDate: LocalDate)

/**
 * Solde du compte au jour [day] depuis son dernier recalage (miroir de `calc.balance_at`) ;
 * null s'il n'est pas recalé ou si le recalage est postérieur à [day].
 */
fun accountBalanceAt(account: Item<AccountData>, operations: List<Item<OperationData>>, day: LocalDate): Long? {
    val since = account.data.balanceDate?.let(LocalDate::parse) ?: return null
    if (since > day) return null
    val movements = operations.filter { it.data.accountId == account.id }.mapNotNull { op ->
        val date = runCatching { LocalDate.parse(op.data.date) }.getOrNull() ?: return@mapNotNull null
        Movement(date, Direction.of(op.data.direction), op.data.amount)
    }
    return Accounts.balance(since, account.data.balanceAmount, movements, day)
}

/** Comptes non archivés et recalés, dans l'ordre de [accounts], avec leur solde du jour. */
fun accountBalances(accounts: List<Item<AccountData>>, operations: List<Item<OperationData>>, today: LocalDate): List<AccountBalance> =
    accounts.filter { !it.data.archived }.mapNotNull { acc ->
        val balance = accountBalanceAt(acc, operations, today) ?: return@mapNotNull null
        AccountBalance(acc.id, acc.data.name, balance, LocalDate.parse(acc.data.balanceDate))
    }

/** Calculs partagés par les écrans, sur les données locales (identiques au serveur, ADR-012). */
class BudgetCalc(
    val lookups: Lookups,
    private val operationItems: List<Item<OperationData>>,
    limitItems: List<Item<BudgetLimitData>>,
    val today: LocalDate = LocalDate.now(),
    private val recurring: List<Item<RecurringData>> = emptyList(),
) {
    /** Comptes joints, si le foyer fonctionne en mode « compte joint » (ADR-045). */
    val jointAccounts: Set<String> = if (lookups.household.jointAccountMode) {
        lookups.accounts.filter { it.data.ownerId == null }.map { it.id }.toSet()
    } else {
        emptySet()
    }
    val ops: List<Operation> = operationItems.mapNotNull { it.toDomain(lookups.household, lookups.activeIds, jointAccounts) }
    val lines = lookups.lines.toDomainLines()
    val limits: List<Limit> = limitItems.filter { it.data.active }.mapNotNull { it.toDomain() }
    private val threshold = lookups.household.alertThresholdPct
    private val duesCache = mutableMapOf<Window, List<Planned>>()

    fun consumption(window: Window, lineId: String? = null, personId: String? = null) =
        Budget.consumption(ops, lines, window, lineId, personId)

    /** Échéances des factures rattachées à une ligne, pas encore payées, sur la fenêtre. */
    fun dues(window: Window): List<Planned> = duesCache.getOrPut(window) {
        plannedDues(recurring, operationItems, lookups.household, lookups.activeIds, window, today)
    }

    fun planned(window: Window, lineId: String? = null, personId: String? = null): Long =
        Budget.planned(dues(window), lines, window, lineId, personId)

    fun status(limit: Limit, day: LocalDate = today): LimitStatus =
        Budget.limitStatus(limit, ops, lines, day, today, threshold, dues(Budget.limitWindow(limit, day)))

    /** Limites (du foyer par défaut) d'une ligne, ou globales si lineId = null. */
    fun limitsOf(lineId: String?, personId: String? = null) = limits.filter { it.lineId == lineId && it.personId == personId }

    fun statusesOf(lineId: String?, day: LocalDate = today, personId: String? = null): List<LimitStatus> =
        limitsOf(lineId, personId)
            .filter { it.period != PeriodType.CUSTOM || Budget.limitWindow(it, day).contains(day) }
            .sortedBy { it.period.ordinal }
            .map { status(it, day) }

    /** Limite mensuelle globale, sinon somme des limites mensuelles des lignes parentes. */
    fun monthlyEnvelope(day: LocalDate = today): Envelope? {
        val month = Periods.windowFor(PeriodType.MONTH, day)
        limitsOf(null).firstOrNull { it.period == PeriodType.MONTH }?.let { s ->
            val st = status(s, day)
            return Envelope(st.consumed, st.planned, st.amount)
        }
        val top = lookups.topLevel().mapNotNull { line -> limitsOf(line.id).firstOrNull { it.period == PeriodType.MONTH } }
        if (top.isEmpty()) return null
        val statuses = top.map { status(it, day) }
        return Envelope(consumption(month), planned(month), statuses.sumOf { it.amount })
    }

    fun accountBalances(): List<AccountBalance> = accountBalances(lookups.accounts, operationItems, today)

    fun balanceAt(accountId: String, day: LocalDate): Long? =
        lookups.accounts.firstOrNull { it.id == accountId }?.let { accountBalanceAt(it, operationItems, day) }

    fun balances(settlements: List<Item<SettlementData>>): Map<String, Long> = Balance.balances(
        ops,
        settlements.map { Settlement(it.data.fromPersonId, it.data.toPersonId, it.data.amount) },
        lookups.activeIds,
    )

    fun incomes(window: Window): Long = ops.filter {
        window.contains(it.day) && it.shared &&
            (it.kind == Kind.INCOME || (it.kind == Kind.TRANSFER && it.transferRole == io.github.tgoeury.escarcelle.core.TransferRole.INCOME))
    }.sumOf { it.amount }
}
