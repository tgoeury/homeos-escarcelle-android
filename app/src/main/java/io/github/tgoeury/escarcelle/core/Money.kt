package io.github.tgoeury.escarcelle.core

/**
 * Montants en centimes entiers (ADR-016). Miroir de `server/src/escarcelle/domain/money.py` :
 * même comportement, vérifié par les vecteurs de test communs (money.json).
 */
object Money {
    class AmountException(message: String) : IllegalArgumentException(message)

    // \p{Z} : espaces Unicode, dont insécables (U+00A0) et fines insécables (U+202F).
    // Pas de drapeau (?U) : accepté par la JVM des tests, refusé par le moteur ICU d'Android.
    private val noise = Regex("[\\s\\p{Z}€$£]|EUR", RegexOption.IGNORE_CASE)
    private val digits = Regex("^[0-9]+$")

    /** « 23,40 », « 1 234.5 € », « 1.234,56 », « -12 » → centimes. */
    fun parse(text: String): Long {
        var raw = noise.replace(text.trim(), "")
        var sign = 1L
        if (raw.startsWith("-") || raw.startsWith("−")) {
            sign = -1
            raw = raw.substring(1)
        } else if (raw.startsWith("+")) {
            raw = raw.substring(1)
        }
        if (raw.isEmpty()) throw AmountException("montant vide : $text")

        var whole = raw
        var cents = ""
        if (',' in raw && '.' in raw) {
            val decimalSep = if (raw.lastIndexOf(',') > raw.lastIndexOf('.')) ',' else '.'
            val thousandsSep = if (decimalSep == ',') '.' else ','
            val cleaned = raw.replace(thousandsSep.toString(), "")
            val at = cleaned.lastIndexOf(decimalSep)
            whole = cleaned.substring(0, at)
            cents = cleaned.substring(at + 1)
        } else {
            for (sep in listOf(',', '.')) {
                if (sep in raw) {
                    val parts = raw.split(sep)
                    if (parts.size == 2 && parts[1].length in 1..2) {
                        whole = parts[0]
                        cents = parts[1]
                    } else {
                        whole = raw.replace(sep.toString(), "")
                    }
                }
            }
        }
        if (whole.isEmpty()) whole = "0"
        if (!digits.matches(whole) || (cents.isNotEmpty() && !digits.matches(cents)) || cents.length > 2) {
            throw AmountException("montant illisible : $text")
        }
        return sign * (whole.toLong() * 100 + (cents.padEnd(2, '0').ifEmpty { "0" }).toLong())
    }

    fun parseOrNull(text: String): Long? = try {
        parse(text)
    } catch (_: AmountException) {
        null
    } catch (_: NumberFormatException) {
        null
    }

    /** « 1 234,50 € » (fr) ou « €1,234.50 » (en). */
    fun format(cents: Long, locale: String = "fr", currency: String = "EUR", showCents: Boolean = true): String {
        val symbol = when (currency) {
            "EUR" -> "€"
            "USD" -> "$"
            "GBP" -> "£"
            else -> currency
        }
        val sign = if (cents < 0) "-" else ""
        val abs = Math.abs(cents)
        val whole = abs / 100
        val rest = abs % 100
        val wholeText = "%,d".format(java.util.Locale.ROOT, whole)
        return if (locale.startsWith("fr")) {
            val grouped = wholeText.replace(",", "\u202F") // espace fine insécable
            if (showCents) "$sign$grouped,${"%02d".format(rest)}\u00A0$symbol" else "$sign$grouped\u00A0$symbol"
        } else {
            if (showCents) "$sign$symbol$wholeText.${"%02d".format(rest)}" else "$sign$symbol$wholeText"
        }
    }
}
