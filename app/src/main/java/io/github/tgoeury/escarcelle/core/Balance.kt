package io.github.tgoeury.escarcelle.core

/** Miroir de `domain/balance.py` : équilibre entre personnes (A-10). */
data class Settlement(val fromPerson: String, val toPerson: String, val amount: Long)

object Balance {
    /** Positif : les autres doivent à cette personne. Somme nulle. Compte joint exclu (ADR-045). */
    fun balances(operations: Iterable<Operation>, settlements: Iterable<Settlement>, persons: Collection<String>): Map<String, Long> {
        val result = persons.associateWith { 0L }.toMutableMap()
        for (op in operations) {
            val payer = op.paidBy ?: continue
            if (!op.shared || op.joint || op.weights.isEmpty()) continue
            val sign = when (op.kind) {
                Kind.EXPENSE -> 1
                Kind.REFUND -> -1
                else -> continue
            }
            result[payer] = (result[payer] ?: 0) + sign * op.amount
            for ((person, share) in Sharing.splitCents(op.amount, op.weights)) {
                result[person] = (result[person] ?: 0) - sign * share
            }
        }
        for (s in settlements) {
            result[s.fromPerson] = (result[s.fromPerson] ?: 0) + s.amount
            result[s.toPerson] = (result[s.toPerson] ?: 0) - s.amount
        }
        return result
    }

    fun suggestSettlements(balance: Map<String, Long>): List<Settlement> {
        val debtors = balance.filterValues { it < 0 }.keys.sortedWith(compareBy({ balance.getValue(it) }, { it }))
        val creditors = balance.filterValues { it > 0 }.keys.sortedWith(compareBy({ -balance.getValue(it) }, { it }))
        val owes = debtors.associateWith { -balance.getValue(it) }.toMutableMap()
        val due = creditors.associateWith { balance.getValue(it) }.toMutableMap()
        val out = mutableListOf<Settlement>()
        var i = 0
        var j = 0
        while (i < debtors.size && j < creditors.size) {
            val d = debtors[i]
            val c = creditors[j]
            val amount = minOf(owes.getValue(d), due.getValue(c))
            out += Settlement(d, c, amount)
            owes[d] = owes.getValue(d) - amount
            due[c] = due.getValue(c) - amount
            if (owes[d] == 0L) i++
            if (due[c] == 0L) j++
        }
        return out
    }
}
