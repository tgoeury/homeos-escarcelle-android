package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.data.remote.ApiFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/** Adresse du serveur saisie à la main dans l'écran d'appairage. */
class ServerAddressTest {
    @Test
    fun `IP seule - schema et port par defaut ajoutes`() {
        assertEquals("http://192.168.1.19:8100/", ApiFactory.normalize("192.168.1.19"))
        assertEquals("http://192.168.1.19:8100/", ApiFactory.normalize("  192.168.1.19/ "))
    }

    @Test
    fun `IP et port - schema ajoute`() {
        assertEquals("http://192.168.1.19:8100/", ApiFactory.normalize("192.168.1.19:8100"))
        assertEquals("http://raspberrypi.local:9000/", ApiFactory.normalize("raspberrypi.local:9000"))
    }

    @Test
    fun `adresse complete - gardee telle quelle`() {
        assertEquals("http://192.168.1.19:8100/", ApiFactory.normalize("http://192.168.1.19:8100"))
        assertEquals("https://escarcelle.maison/", ApiFactory.normalize("https://escarcelle.maison"))
        assertEquals("http://192.168.1.19/", ApiFactory.normalize("http://192.168.1.19"))
    }
}
