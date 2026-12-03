package io.github.tgoeury.escarcelle.ocr

import io.github.tgoeury.escarcelle.core.Money
import java.time.LocalDate

/** Champs extraits d'un ticket ou d'une facture (A-04) ; chacun peut manquer. */
data class ReceiptFields(val total: Long?, val date: LocalDate?, val merchant: String?)

/**
 * Extraction par règles du total, de la date et du commerçant à partir des lignes lues par
 * l'OCR (ADR-007). Pensé pour les tickets et factures français, tolérant à l'anglais.
 */
object ReceiptParser {
    private val amountRe = Regex("""(?<![\d.,])(\d{1,3}(?:[ .\u00A0\u202F]\d{3})*|\d+)[.,](\d{2})(?!\d)""")
    private val totalKeys = listOf(
        "net a payer", "total ttc", "montant ttc", "total a payer", "a payer", "montant du", "total eur",
        "total", "montant", "cb", "carte bancaire", "paiement", "amount due", "grand total",
    )
    private val ignoreKeys = listOf("tva", "ht", "rendu", "monnaie", "remise", "economie", "fidelite", "points", "sous-total", "sous total", "vat", "change")
    private val headerNoise = listOf(
        "ticket", "facture", "bienvenue", "merci", "caisse", "siret", "tel", "tél", "www", "http", "client", "n°", "copie", "duplicata", "invoice", "receipt",
    )
    private val months = mapOf(
        "janv" to 1, "jan" to 1, "fev" to 2, "févr" to 2, "fevr" to 2, "feb" to 2, "mars" to 3, "mar" to 3, "avr" to 4, "apr" to 4,
        "mai" to 5, "may" to 5, "juin" to 6, "jun" to 6, "juil" to 7, "jul" to 7, "aout" to 8, "août" to 8, "aug" to 8,
        "sept" to 9, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12, "déc" to 12,
    )

    fun parse(lines: List<String>, today: LocalDate = LocalDate.now()): ReceiptFields =
        ReceiptFields(total(lines), date(lines, today), merchant(lines))

    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    fun amounts(line: String): List<Long> = amountRe.findAll(line).mapNotNull { m ->
        Money.parseOrNull(m.groupValues[1].replace(Regex("[ .\u00A0\u202F]"), "") + "," + m.groupValues[2])
    }.toList()

    /** Total : ligne d'un mot-clé (le plus fort l'emporte), montant sur la ligne ou la suivante. */
    fun total(lines: List<String>): Long? {
        var best: Pair<Int, Long>? = null
        lines.forEachIndexed { i, raw ->
            val l = norm(raw)
            if (ignoreKeys.any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(l) } && "ttc" !in l) return@forEachIndexed
            val rank = totalKeys.indexOfFirst { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(l) }
            if (rank < 0) return@forEachIndexed
            val value = amounts(raw).lastOrNull() ?: lines.getOrNull(i + 1)?.let { amounts(it).lastOrNull() } ?: return@forEachIndexed
            if (value <= 0) return@forEachIndexed
            if (best == null || rank < best!!.first || (rank == best!!.first && value > best!!.second)) best = rank to value
        }
        best?.let { return it.second }
        // À défaut : le plus grand montant d'une ligne qui n'est ni de la TVA ni du rendu.
        return lines.filterNot { l -> ignoreKeys.any { norm(l).contains(it) } }.flatMap(::amounts).filter { it > 0 }.maxOrNull()
    }

    fun date(lines: List<String>, today: LocalDate = LocalDate.now()): LocalDate? {
        val candidates = mutableListOf<LocalDate>()
        for (raw in lines) {
            val l = norm(raw)
            Regex("""\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{2,4})\b""").findAll(l).forEach { m ->
                val (d, mo, y) = m.destructured
                val year = if (y.length == 2) 2000 + y.toInt() else y.toInt()
                safe(year, mo.toInt(), d.toInt())?.let(candidates::add)
            }
            Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""").findAll(l).forEach { m ->
                val (y, mo, d) = m.destructured
                safe(y.toInt(), mo.toInt(), d.toInt())?.let(candidates::add)
            }
            Regex("""\b(\d{1,2})\s+([a-z]{3,5})\.?\s+(\d{4})\b""").findAll(l).forEach { m ->
                val (d, name, y) = m.destructured
                months[name]?.let { mo -> safe(y.toInt(), mo, d.toInt())?.let(candidates::add) }
            }
        }
        return candidates.firstOrNull { !it.isAfter(today.plusDays(1)) && it.isAfter(today.minusYears(2)) }
    }

    private fun safe(y: Int, m: Int, d: Int): LocalDate? = try {
        LocalDate.of(y, m, d)
    } catch (e: Exception) {
        null
    }

    /** Commerçant : première ligne de l'en-tête qui ressemble à un nom (pas d'adresse, pas de bruit). */
    fun merchant(lines: List<String>): String? = lines.take(8).map { it.trim() }.firstOrNull { line ->
        val l = norm(line)
        val letters = line.count { it.isLetter() }
        letters >= 3 && letters >= line.length / 2 && headerNoise.none { l.startsWith(it) || l.contains("$it ") } &&
            amounts(line).isEmpty() && !Regex("\\d{5}").containsMatchIn(line)
    }?.let(::titleCase)

    private fun titleCase(s: String): String = s.lowercase().split(Regex("\\s+")).joinToString(" ") { w ->
        w.replaceFirstChar { it.titlecase() }
    }

}
