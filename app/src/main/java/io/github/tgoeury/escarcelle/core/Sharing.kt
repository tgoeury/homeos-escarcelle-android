package io.github.tgoeury.escarcelle.core

/** Miroir de `domain/sharing.py` : quotes-parts des opérations partagées. */
object Sharing {
    /** Ratio de l'opération, sinon règle du foyer (si elle couvre tout le monde), sinon parts égales. */
    fun resolveWeights(
        operationShares: Map<String, Int>?,
        defaultSplit: Map<String, Int>?,
        activePersons: Collection<String>,
    ): Map<String, Int> {
        val persons = activePersons.toSortedSet()
        if (!operationShares.isNullOrEmpty() && operationShares.values.any { it > 0 }) {
            return operationShares.filterValues { it > 0 }
        }
        if (!defaultSplit.isNullOrEmpty() && defaultSplit.filterValues { it > 0 }.keys.containsAll(persons)) {
            return defaultSplit.filterValues { it > 0 }
        }
        return persons.associateWith { 1 }
    }

    /** Répartition au centime près (plus fort reste, départage alphabétique). */
    fun splitCents(amount: Long, weights: Map<String, Int>): Map<String, Long> {
        val positive = weights.filterValues { it > 0 }
        require(positive.isNotEmpty()) { "aucun poids positif" }
        val total = positive.values.sumOf { it.toLong() }
        val sign = if (amount < 0) -1 else 1
        val base = Math.abs(amount)
        val shares = positive.mapValues { (_, w) -> base * w / total }.toMutableMap()
        val order = positive.keys.sortedWith(compareBy<String>({ -(base * positive.getValue(it) % total) }, { it }))
        val missing = (base - shares.values.sum()).toInt()
        for (key in order.take(missing)) shares[key] = shares.getValue(key) + 1
        return shares.mapValues { (_, v) -> sign * v }
    }
}
