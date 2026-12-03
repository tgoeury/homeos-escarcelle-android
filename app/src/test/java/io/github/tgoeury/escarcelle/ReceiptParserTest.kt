package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.ocr.ReceiptParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Tickets fictifs mais réalistes (mise en page des enseignes françaises courantes). */
class ReceiptParserTest {
    private val today = LocalDate.of(2026, 11, 24)

    @Test
    fun supermarket() {
        val lines = """
            CARREFOUR MARKET
            12 RUE DE LA GARE 69003 LYON
            TEL 04 72 00 00 00
            LAIT DEMI ECREME        1,15
            PAIN DE MIE             2,39
            POMMES GOLDEN 1,2KG     3,10
            SOUS-TOTAL              6,64
            REMISE FIDELITE        -0,50
            TOTAL TTC               6,14
            CB                      6,14
            TVA 5,5%  HT 5,82  TVA 0,32
            24/11/2026 18:02  CAISSE 4
        """.trimIndent().lines()
        val r = ReceiptParser.parse(lines, today)
        assertEquals(614L, r.total)
        assertEquals(LocalDate.of(2026, 11, 24), r.date)
        assertEquals("Carrefour Market", r.merchant)
    }

    @Test
    fun restaurantWithTotalOnNextLine() {
        val lines = """
            Bienvenue chez
            La Petite Pizzeria
            Table 4 - 2 couverts
            Margherita 11,50
            Regina 13,00
            Total à payer
            24,50 €
            Ticket n° 1234 du 21.11.26
        """.trimIndent().lines()
        val r = ReceiptParser.parse(lines, today)
        assertEquals(2450L, r.total)
        assertEquals(LocalDate.of(2026, 11, 21), r.date)
        assertEquals("La Petite Pizzeria", r.merchant)
    }

    @Test
    fun invoiceWithThousandsAndTextDate() {
        val lines = """
            FACTURE
            Garage Martin
            Date : 3 nov. 2026
            Révision 450,00
            Pneus 1 120,00
            Total HT 1 308,33
            TVA 20 % 261,67
            Net à payer 1 570,00 EUR
        """.trimIndent().lines()
        val r = ReceiptParser.parse(lines, today)
        assertEquals(157000L, r.total)
        assertEquals(LocalDate.of(2026, 11, 3), r.date)
        assertEquals("Garage Martin", r.merchant)
    }

    @Test
    fun fallbackAndImplausibleDates() {
        val r = ReceiptParser.parse(listOf("BOULANGERIE", "Baguette 1,20", "Croissant 1,10", "Le 31/12/2030", "Rendu 7,70"), today)
        assertEquals(120L, r.total)  // pas de mot-clé : plus grand montant hors rendu
        assertEquals(null, r.date)  // date dans le futur : ignorée
        assertEquals("Boulangerie", r.merchant)
    }
}
