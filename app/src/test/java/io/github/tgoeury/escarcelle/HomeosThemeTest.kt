package io.github.tgoeury.escarcelle

import androidx.compose.ui.graphics.Color
import io.github.tgoeury.escarcelle.data.prefs.ThemeMode
import io.github.tgoeury.escarcelle.ui.theme.HomeosPalette
import io.github.tgoeury.escarcelle.ui.theme.HomeosTokens
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToLong

/**
 * Thème homeOS : la copie de la charte graphique homeOS est intacte, et l'app en reprend les
 * valeurs.
 *
 * La charte de référence vit hors de ce dépôt (SmartHome/[prod] homeos_theme) ; son sync.py
 * copie ses jetons et ses polices sous homeos/ et écrit homeos-theme.lock.json. Ces tests
 * refusent une copie retouchée à la main, une couleur de HomeosTokens qui ne correspond plus aux
 * jetons --hos-* (charte mise à jour : reporter la valeur dans Theme.kt) et une police TTF qui
 * n'a pas été reconvertie (relancer tools/import_homeos_fonts.py).
 */
class HomeosThemeTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "homeos-theme.lock.json").isFile }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    private fun json(name: String) = Json.parseToJsonElement(File(root, name).readText()).jsonObject

    /** Jetons --hos-* du bloc :root de la copie de la charte, commentaires retirés. */
    private val tokens: Map<String, String> by lazy {
        val css = File(root, "homeos/homeos-tokens.css").readText()
        val body = Regex(""":root\s*\{(.*?)\n}""", RegexOption.DOT_MATCHES_ALL).find(css)!!.groupValues[1]
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        Regex("""--hos-([a-z0-9-]+)\s*:\s*([^;]+);""").findAll(body)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
    }

    /** Couleur CSS (#rrggbb ou rgba(r,g,b,a)) en ARGB, alpha arrondi au 1/255 le plus proche. */
    private fun argb(css: String): Long {
        Regex("""#([0-9a-fA-F]{6})""").matchEntire(css)?.let { return 0xFF000000 or it.groupValues[1].toLong(16) }
        val rgba = Regex("""rgba\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*([\d.]+)\s*\)""").matchEntire(css)
            ?: error("couleur non reconnue : $css")
        val (r, g, b) = rgba.groupValues.subList(1, 4).map { it.toLong() }
        val a = (rgba.groupValues[4].toDouble() * 255).roundToLong()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    @Test
    fun charteCopyIsUntouched() {
        val files = json("homeos-theme.lock.json")["files"]!!.jsonObject
        assertTrue("verrou vide : relancer sync.py dans la charte homeOS", files.isNotEmpty())
        for ((rel, digest) in files) {
            val file = File(root, rel)
            assertTrue("$rel manquant : relancer sync.py dans la charte homeOS", file.isFile)
            assertEquals(
                "$rel a été modifié dans ce dépôt : modifier la charte homeOS puis lancer sync.py",
                digest.jsonPrimitive.content, sha256(file),
            )
        }
    }

    @Test
    fun colorsMatchCharteTokens() {
        val expected = mapOf(
            "bg0" to HomeosTokens.BG0, "bg1" to HomeosTokens.BG1, "bg2" to HomeosTokens.BG2, "bg3" to HomeosTokens.BG3,
            "cyan" to HomeosTokens.CYAN, "cyan2" to HomeosTokens.CYAN2, "cyan-dim" to HomeosTokens.CYAN_DIM,
            "yellow" to HomeosTokens.YELLOW, "red" to HomeosTokens.RED, "green" to HomeosTokens.GREEN,
            "orange" to HomeosTokens.ORANGE, "text" to HomeosTokens.TEXT, "text-mid" to HomeosTokens.TEXT_MID,
            "text-dim" to HomeosTokens.TEXT_DIM, "border" to HomeosTokens.BORDER,
        )
        for ((name, value) in expected) {
            val css = tokens[name] ?: error("jeton --hos-$name absent de la charte")
            assertEquals("--hos-$name ($css) : reporter la valeur dans HomeosTokens (Theme.kt)",
                "%08X".format(argb(css)), "%08X".format(value))
        }
    }

    @Test
    fun shapesAndGridMatchCharteTokens() {
        for ((name, dp) in listOf("cut-sm" to HomeosTokens.CUT_SM, "cut-md" to HomeosTokens.CUT_MD, "cut-lg" to HomeosTokens.CUT_LG)) {
            val px = Regex("""calc\(100% - (\d+)px\)""").find(tokens.getValue(name))!!.groupValues[1].toFloat()
            assertEquals("--hos-$name : reporter la taille dans HomeosTokens", px, dp.value)
        }
        assertEquals(tokens.getValue("grid-size").removeSuffix("px").toFloat(), HomeosTokens.GRID_SIZE.value)
    }

    @Test
    fun fontsAreConvertedFromCurrentCharte() {
        val fonts = json("homeos-fonts.lock.json")["fonts"]!!.jsonObject
        assertEquals(4, fonts.size)
        for ((ttf, entry) in fonts) {
            val e = entry.jsonObject
            val source = File(root, e.getValue("from").jsonPrimitive.content)
            assertEquals("$source a changé dans la charte : relancer tools/import_homeos_fonts.py",
                e.getValue("source_sha256").jsonPrimitive.content, sha256(source))
            assertEquals("$ttf ne vient pas de tools/import_homeos_fonts.py",
                e.getValue("sha256").jsonPrimitive.content, sha256(File(root, ttf)))
        }
    }

    @Test
    fun homeosThemeIsOfferedAndUsesCharteColors() {
        assertEquals(ThemeMode.HOMEOS, ThemeMode.valueOf(ThemeMode.HOMEOS.name)) // nom enregistré dans DataStore
        assertEquals(Color(HomeosTokens.BG0), HomeosPalette.bg)
        assertEquals(Color(HomeosTokens.BG2), HomeosPalette.surface)
        assertEquals(Color(HomeosTokens.CYAN), HomeosPalette.accent)
        assertEquals(Color(HomeosTokens.YELLOW), HomeosPalette.accentHigh)
        assertEquals(Color(HomeosTokens.RED), HomeosPalette.alert)
        assertTrue(HomeosPalette.isDark && HomeosPalette.hud)
    }
}
