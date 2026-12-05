package io.github.tgoeury.escarcelle.update

import java.io.File
import java.security.MessageDigest

/** Règles pures de la mise à jour (ADR-047), testées sans Android. */
object UpdateRules {
    /** Délai minimal entre deux vérifications en arrière-plan. */
    const val BACKGROUND_INTERVAL_MS = 24L * 60 * 60 * 1000

    fun isNewer(installed: Long, available: Long): Boolean = available > installed

    fun backgroundCheckDue(lastCheck: Long, now: Long): Boolean =
        lastCheck <= 0L || now < lastCheck || now - lastCheck >= BACKGROUND_INTERVAL_MS

    /** Une seule notification par version disponible. */
    fun shouldNotify(installed: Long, available: Long, alreadyNotified: Long): Boolean =
        isNewer(installed, available) && available != alreadyNotified

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sameDigest(expected: String, actual: String): Boolean = expected.trim().equals(actual, ignoreCase = true)
}
