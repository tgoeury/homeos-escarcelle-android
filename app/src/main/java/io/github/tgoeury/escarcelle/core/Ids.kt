package io.github.tgoeury.escarcelle.core

import java.security.SecureRandom
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

object Ids {
    private val random = SecureRandom()

    /** UUIDv7 (RFC 9562) : triable dans le temps, créé sur le téléphone sans coordination (ADR-008). */
    fun uuid7(nowMs: Long = System.currentTimeMillis()): String {
        val bytes = ByteArray(10).also(random::nextBytes)
        val randA = ((bytes[0].toLong() and 0xFF) shl 4) or ((bytes[1].toLong() and 0xF0) shr 4)
        var randB = 0L
        for (i in 2 until 10) randB = (randB shl 8) or (bytes[i].toLong() and 0xFF)
        val msb = (nowMs and 0xFFFFFFFFFFFFL) shl 16 or (0x7L shl 12) or (randA and 0xFFF)
        val lsb = (randB and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE // variante 10
        return UUID(msb, lsb).toString()
    }
}

object Clock {
    /** Maintenant, au milliseconde près (précision échangée avec le serveur). */
    fun nowMs(): Long = System.currentTimeMillis()

    fun iso(ms: Long): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(ms).truncatedTo(ChronoUnit.MILLIS))
            .let { if (it.length == 20) it.dropLast(1) + ".000Z" else it }

    fun parseIso(text: String): Long = Instant.parse(text).toEpochMilli()
}
