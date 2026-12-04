package io.github.tgoeury.escarcelle.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.data.model.AllocationData
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.MerchantRuleData
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.ShareData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Type de saisie présenté à l'utilisateur (A-01, A-19, A-20). */
enum class EntryType { OUT, IN, TRANSFER }
enum class InKind { REFUND, INCOME }

data class SplitRow(val lineId: String?, val amountText: String)

data class EditorState(
    val id: String? = null,
    val type: EntryType = EntryType.OUT,
    val inKind: InKind = InKind.REFUND,
    val transferIn: Boolean = true,
    val transferRole: String = "neutral",
    val topupLineId: String? = null,
    val topupPeriod: String = "month",
    val goalId: String? = null,
    val counterpartAccountId: String? = null,
    val amountText: String = "",
    val origin: String = "",
    val note: String = "",
    val date: LocalDate = LocalDate.now(),
    val accountId: String? = null,
    val paidBy: String? = null,
    val shared: Boolean = true,
    val lineId: String? = null,
    /** Poids de la personne courante (%), null = règle du foyer. */
    val myShare: Int? = null,
    /** Ventilation sur plusieurs lignes (A-02) ; vide = une seule ligne (`lineId`). */
    val split: List<SplitRow> = emptyList(),
    val source: String = "manual",
    /** Échéance réglée par cette opération (A-09) : la retire du « à venir ». */
    val recurringId: String? = null,
    val loaded: Boolean = false,
    /** Ticket ou facture à joindre à l'enregistrement (A-04). */
    val attachment: io.github.tgoeury.escarcelle.ocr.PendingFile? = null,
    val scanning: Boolean = false,
    val scanFailed: Boolean = false,
) {
    val amount: Long get() = Money.parseOrNull(amountText.replace('.', ',')) ?: 0
    val splitTotal: Long get() = split.sumOf { Money.parseOrNull(it.amountText) ?: 0 }
    val needsLine: Boolean get() = type == EntryType.OUT || (type == EntryType.IN && inKind == InKind.REFUND)

    fun valid(): Boolean = amount > 0 && when {
        split.isNotEmpty() -> split.all { it.lineId != null && (Money.parseOrNull(it.amountText) ?: 0) > 0 } && splitTotal == amount &&
            split.map { it.lineId }.toSet().size == split.size
        needsLine -> lineId != null
        type == EntryType.TRANSFER && transferRole == "goal" -> goalId != null
        else -> true
    }
}

class EditorViewModel(private val c: AppContainer, private val operationId: String?) : ViewModel() {
    val lookups: StateFlow<Lookups> = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val goals = c.repository.goals.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state

    init {
        viewModelScope.launch { _state.value = initial() }
    }

    /**
     * Formulaire de départ : l'opération telle qu'enregistrée, ou un formulaire vierge.
     * Le ViewModel survit à la fermeture de la feuille (il vit avec l'activité) : la saisie en
     * cours est donc gardée tant qu'elle n'est pas enregistrée, et repart d'ici après.
     */
    private suspend fun initial(): EditorState {
        val settings = c.prefs.current()
        val existing = operationId?.let { c.repository.get(Entity.OPERATION, it, OperationData.serializer()) }
        return if (existing != null) fromOperation(existing) else EditorState(
            paidBy = settings.personId,
            accountId = settings.defaultAccountId,
            loaded = true,
        )
    }

    private fun fromOperation(item: Item<OperationData>): EditorState {
        val d = item.data
        val type = when (d.kind) {
            "expense" -> EntryType.OUT
            "transfer" -> EntryType.TRANSFER
            else -> EntryType.IN
        }
        val me = lookups.value.me
        return EditorState(
            id = item.id,
            type = type,
            inKind = if (d.kind == "income") InKind.INCOME else InKind.REFUND,
            transferIn = d.direction == "in",
            transferRole = d.transferRole ?: "neutral",
            topupLineId = d.topupLineId,
            topupPeriod = d.topupPeriod ?: "month",
            goalId = d.goalId,
            counterpartAccountId = d.counterpartAccountId,
            amountText = centsToKeypad(d.amount),
            origin = d.origin.orEmpty(),
            note = d.note.orEmpty(),
            date = LocalDate.parse(d.date),
            accountId = d.accountId,
            paidBy = d.paidBy,
            shared = d.shared,
            lineId = d.allocations.singleOrNull()?.budgetLineId,
            myShare = d.shares.takeIf { it.isNotEmpty() }?.let { shares ->
                val total = shares.sumOf { it.weight }
                shares.firstOrNull { it.personId == me }?.let { Math.round(it.weight * 100f / total) }
            },
            split = if (d.allocations.size > 1) d.allocations.map { SplitRow(it.budgetLineId, centsToKeypad(it.amount)) } else emptyList(),
            source = d.source,
            recurringId = d.recurringId,
            loaded = true,
        )
    }

    fun update(transform: (EditorState) -> EditorState) = _state.update(transform)

    /** Pavé numérique du design : chiffres, virgule, effacement ; 2 décimales, 7 chiffres au plus. */
    fun press(key: Char) = _state.update { s ->
        var a = s.amountText
        when (key) {
            '⌫' -> a = a.dropLast(1)
            ',' -> if ('.' !in a) a = (a.ifEmpty { "0" }) + "."
            else -> {
                if ('.' in a && a.substringAfter('.').length >= 2) return@update s
                if (a.replace(".", "").length >= 7) return@update s
                a = if (a == "0") key.toString() else a + key
            }
        }
        s.copy(amountText = a)
    }

    /** Commerçant connu → ligne de budget suggérée (règles apprises, A-04/S-05). */
    fun onOrigin(text: String) {
        _state.update { it.copy(origin = text) }
        if (_state.value.lineId != null || text.length < 3) return
        viewModelScope.launch {
            val key = normalizeMerchant(text)
            val rule = c.repository.merchantRules.first().filter { key.contains(it.data.pattern) }
                .maxByOrNull { it.data.hits }
            if (rule != null) _state.update { if (it.lineId == null) it.copy(lineId = rule.data.budgetLineId) else it }
        }
    }

    fun build(s: EditorState = _state.value): OperationData? {
        if (!s.valid()) return null
        val l = lookups.value
        val partner = l.others().firstOrNull()?.id
        val shares = if (s.shared && s.myShare != null && l.me != null && partner != null) {
            listOf(ShareData(l.me!!, s.myShare), ShareData(partner, 100 - s.myShare))
        } else {
            emptyList()
        }
        val allocations = when {
            s.type == EntryType.TRANSFER -> emptyList()
            s.split.isNotEmpty() -> s.split.map { AllocationData(it.lineId!!, Money.parseOrNull(it.amountText)!!) }
            s.lineId != null -> listOf(AllocationData(s.lineId, s.amount))
            else -> emptyList()
        }
        val (direction, kind) = when (s.type) {
            EntryType.OUT -> "out" to "expense"
            EntryType.IN -> "in" to (if (s.inKind == InKind.REFUND) "refund" else "income")
            EntryType.TRANSFER -> (if (s.transferIn) "in" else "out") to "transfer"
        }
        val role = if (s.type == EntryType.TRANSFER) {
            val allowed = if (s.transferIn) setOf("income", "topup", "neutral") else setOf("neutral", "goal")
            if (s.transferRole in allowed) s.transferRole else "neutral"
        } else {
            null
        }
        return OperationData(
            date = s.date.toString(),
            direction = direction,
            kind = kind,
            amount = s.amount,
            origin = s.origin.trim().ifEmpty { null },
            note = s.note.trim().ifEmpty { null },
            accountId = s.accountId,
            paidBy = s.paidBy,
            shared = s.shared,
            source = s.source,
            recurringId = s.recurringId,
            transferRole = role,
            counterpartAccountId = if (s.type == EntryType.TRANSFER) s.counterpartAccountId else null,
            topupLineId = if (role == "topup") s.topupLineId else null,
            topupPeriod = if (role == "topup") s.topupPeriod else null,
            goalId = if (role == "goal") s.goalId else null,
            allocations = allocations,
            shares = shares,
        )
    }

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        val s = _state.value
        val data = build(s) ?: return@launch
        val opId = c.repository.saveOperation(data, s.id)
        s.attachment?.let { c.attach(opId, it) }
        learn(s)
        _state.value = initial() // enregistrée : la prochaine saisie repart d'un formulaire vierge
        onDone()
    }

    /** Lecture d'un ticket ou d'une facture : préremplit montant, date, commerçant et ligne. */
    fun scan(uri: android.net.Uri, name: String? = null) = viewModelScope.launch {
        _state.update { it.copy(scanning = true, scanFailed = false) }
        val result = runCatching { c.scanner.scan(uri, name) }.getOrNull()
        if (result == null) {
            _state.update { it.copy(scanning = false, scanFailed = true) }
            return@launch
        }
        val f = result.fields
        _state.update { s ->
            s.copy(
                scanning = false,
                attachment = result.file,
                source = if (s.id == null) "ocr" else s.source,
                amountText = f.total?.let(::centsToKeypad) ?: s.amountText,
                date = f.date ?: s.date,
                type = if (s.id == null) EntryType.OUT else s.type,
            )
        }
        f.merchant?.let { if (_state.value.origin.isBlank()) onOrigin(it) }
    }

    fun dropAttachment() = _state.update { it.copy(attachment = null) }

    /** Pièces jointes déjà enregistrées pour cette opération. */
    val attachments = c.repository.attachments.let { flow ->
        kotlinx.coroutines.flow.combine(flow, _state) { list, s -> list.filter { s.id != null && it.data.operationId == s.id } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun fetchAttachment(id: String, mime: String) = c.fetchAttachment(id, mime)

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        _state.value.id?.let { c.repository.delete(Entity.OPERATION, it) }
        _state.value = initial()
        onDone()
    }

    private suspend fun learn(s: EditorState) {
        val line = s.lineId ?: return
        if (s.origin.isBlank() || !s.needsLine || s.split.isNotEmpty()) return
        val pattern = normalizeMerchant(s.origin)
        if (pattern.length < 3) return
        val existing = c.repository.merchantRules.first().firstOrNull { it.data.pattern == pattern }
        c.repository.save(
            Entity.MERCHANT_RULE,
            MerchantRuleData(pattern, line, (existing?.data?.hits ?: 0) + 1),
            MerchantRuleData.serializer(),
            existing?.id,
        )
    }

    companion object {
        fun centsToKeypad(cents: Long): String {
            val whole = cents / 100
            val rest = cents % 100
            return if (rest == 0L) whole.toString() else "$whole.${"%02d".format(rest).trimEnd('0')}"
        }

        /** « CB CARREFOUR MARKET 12/11 » → « carrefour market » : même règle que le serveur. */
        fun normalizeMerchant(text: String): String = io.github.tgoeury.escarcelle.core.Labels.normalize(text)
    }
}
