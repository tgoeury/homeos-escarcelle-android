package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.data.model.AccountData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.WireJson
import io.github.tgoeury.escarcelle.ui.AccountBalance
import io.github.tgoeury.escarcelle.ui.accountBalanceAt
import io.github.tgoeury.escarcelle.ui.accountBalances
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Solde des comptes par recalage, calculé sur les données locales du téléphone. */
class AccountBalancesTest {
    private val today = LocalDate.parse("2026-12-13")

    private fun <T> item(id: String, data: T) = Item(id, data, 0L, null, false, null)

    private fun op(account: String?, date: String, direction: String, amount: Long) =
        item("op-$account-$date-$amount", OperationData(date = date, direction = direction, kind = "expense", amount = amount, accountId = account))

    private val accounts = listOf(
        item("joint", AccountData(name = "Compte joint", balanceDate = "2026-12-08", balanceAmount = 103890)),
        item("old", AccountData(name = "Ancien", archived = true, balanceDate = "2026-12-08", balanceAmount = 100)),
        item("perso", AccountData(name = "Perso")),
    )
    private val ops = listOf(
        op("joint", "2026-12-08", "out", 500), // jour du recalage : déjà dans le solde
        op("joint", "2026-12-09", "out", 4250),
        op("joint", "2026-12-10", "in", 150000),
        op("joint", "2026-12-14", "out", 999), // futur
        op("old", "2026-12-09", "out", 10),
        op("perso", "2026-12-09", "out", 10),
        op(null, "2026-12-09", "out", 10),
    )

    @Test
    fun listsOnlyLiveCalibratedAccounts() {
        assertEquals(
            listOf(AccountBalance("joint", "Compte joint", 249640, LocalDate.parse("2026-12-08"))),
            accountBalances(accounts, ops, today),
        )
    }

    @Test
    fun balanceAtIsNullBeforeCalibration() {
        val joint = accounts[0]
        assertNull(accountBalanceAt(joint, ops, LocalDate.parse("2026-12-07")))
        assertEquals(103890L - 4250, accountBalanceAt(joint, ops, LocalDate.parse("2026-12-09")))
        assertNull(accountBalanceAt(accounts[2], ops, today))
    }

    @Test
    fun wireFormat() {
        val old = WireJson.decodeFromString(AccountData.serializer(), """{"name":"Joint"}""")
        assertNull(old.balanceDate)
        assertNull(old.balanceAmount)
        val encoded = WireJson.encodeToString(AccountData.serializer(), AccountData(name = "Joint"))
        assertTrue(encoded, encoded.contains("\"balance_date\":null"))
        assertTrue(encoded, encoded.contains("\"balance_amount\":null"))
    }
}
