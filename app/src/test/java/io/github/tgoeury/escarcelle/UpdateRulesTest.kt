package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.update.UpdateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Mise à jour de l'appli depuis le serveur (ADR-047). */
class UpdateRulesTest {
    @Test
    fun `seule une version plus recente est proposee`() {
        assertTrue(UpdateRules.isNewer(installed = 10, available = 11))
        assertFalse(UpdateRules.isNewer(installed = 11, available = 11))
        assertFalse(UpdateRules.isNewer(installed = 12, available = 11))
    }

    @Test
    fun `verification en arriere-plan au plus une fois par jour`() {
        val day = UpdateRules.BACKGROUND_INTERVAL_MS
        assertTrue(UpdateRules.backgroundCheckDue(lastCheck = 0, now = 1_000))
        assertFalse(UpdateRules.backgroundCheckDue(lastCheck = 1_000, now = 1_000 + day - 1))
        assertTrue(UpdateRules.backgroundCheckDue(lastCheck = 1_000, now = 1_000 + day))
        assertTrue(UpdateRules.backgroundCheckDue(lastCheck = 5_000, now = 1_000)) // horloge reculée
    }

    @Test
    fun `une seule notification par version`() {
        assertTrue(UpdateRules.shouldNotify(installed = 10, available = 11, alreadyNotified = 0))
        assertFalse(UpdateRules.shouldNotify(installed = 10, available = 11, alreadyNotified = 11))
        assertTrue(UpdateRules.shouldNotify(installed = 10, available = 12, alreadyNotified = 11))
        assertFalse(UpdateRules.shouldNotify(installed = 12, available = 12, alreadyNotified = 0))
    }

    @Test
    fun `empreinte sha256 du fichier telecharge`() {
        val file = File.createTempFile("apk", ".bin").apply { writeText("abc"); deleteOnExit() }
        val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(expected, UpdateRules.sha256(file))
        assertTrue(UpdateRules.sameDigest(expected.uppercase(), UpdateRules.sha256(file)))
        assertFalse(UpdateRules.sameDigest("0".repeat(64), UpdateRules.sha256(file)))
    }
}
