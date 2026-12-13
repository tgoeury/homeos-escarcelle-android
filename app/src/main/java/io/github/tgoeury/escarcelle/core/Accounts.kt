package io.github.tgoeury.escarcelle.core

import java.time.LocalDate

/** Mouvement d'un compte : une opération non supprimée, réduite à son effet sur le solde. */
data class Movement(val day: LocalDate, val direction: Direction, val amount: Long)

/** Miroir de `domain/accounts.py` : solde d'un compte depuis son dernier recalage. */
object Accounts {
    /**
     * Solde au jour [today] : montant du recalage + entrées − sorties datées après le recalage
     * (le solde « au JJ/MM » inclut déjà ce jour-là) et au plus tard [today]. Null si non recalé.
     */
    fun balance(balanceDate: LocalDate?, balanceAmount: Long?, movements: Iterable<Movement>, today: LocalDate): Long? {
        if (balanceDate == null || balanceAmount == null) return null
        var total = balanceAmount
        for (m in movements) {
            if (m.day > balanceDate && m.day <= today) {
                total += if (m.direction == Direction.IN) m.amount else -m.amount
            }
        }
        return total
    }
}
