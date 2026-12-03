package io.github.tgoeury.escarcelle.core

import java.text.Normalizer

/** Miroir de `domain/labels.py` : libellés de commerçants et de relevés (vecteurs normalize.json). */
object Labels {
    private val prefix = Regex(
        "^(?:(?:facture\\s+)?carte(?:\\s+\\w)?\\s+du\\s+\\d{4,8}|cb|carte|paiement(?:\\s+par\\s+carte)?|prlv(?:\\s+sepa)?" +
            "|prelevement(?:\\s+sepa)?|vir(?:\\s+sepa)?(?:\\s+(?:recu|emis|inst))?|virement(?:\\s+(?:recu|emis|sepa))?" +
            "|achat(?:\\s+cb)?|retrait(?:\\s+dab)?)\\s+",
    )
    private val dates = Regex("\\b\\d{1,2}[/.]\\d{1,2}(?:[/.]\\d{2,4})?\\b")
    private val nonLetters = Regex("[^a-z ]+")
    private val masked = Regex("\\bx{2,}\\b")
    private val spaces = Regex("\\s+")

    fun normalize(text: String): String {
        var t = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        var previous: String? = null
        while (previous != t) {
            previous = t
            t = prefix.replace(t.trim(), "")
        }
        t = dates.replace(t, " ")
        t = nonLetters.replace(t, " ")
        t = masked.replace(t, " ")
        return spaces.replace(t, " ").trim()
    }
}
