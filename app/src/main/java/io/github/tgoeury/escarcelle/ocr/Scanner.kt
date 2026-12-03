package io.github.tgoeury.escarcelle.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.tgoeury.escarcelle.core.Ids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/** Fichier prêt à être joint à l'opération lors de son enregistrement. */
data class PendingFile(val path: String, val mime: String, val name: String?)

data class ScanResult(val fields: ReceiptFields, val file: PendingFile)

/**
 * Lecture d'un ticket ou d'une facture sur le téléphone (A-04, ADR-007) : aucune image ne
 * quitte le téléphone avant la synchro avec le serveur de la maison.
 */
class Scanner(private val context: Context) {
    private val pendingDir = File(context.filesDir, "attachments").apply { mkdirs() }

    /** Fichier temporaire où l'appareil photo du système enregistre la prise de vue. */
    fun captureFile(): File = File(context.cacheDir, "captures").apply { mkdirs() }.let { File(it, "capture-${System.currentTimeMillis()}.jpg") }

    suspend fun scan(uri: Uri, name: String? = null): ScanResult = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        val pdf = mime == "application/pdf"
        val bitmap = if (pdf) renderPdf(uri) else decode(uri)
        val lines = recognize(bitmap)
        val file = File(pendingDir, "pending-${Ids.uuid7()}.${if (pdf) "pdf" else "jpg"}")
        if (pdf) {
            context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        } else {
            // ~1600 px, JPEG 80 % : ~150 Ko, lisible pour une garantie ou un litige (ADR-021).
            val scaled = scale(bitmap, 1600)
            file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        }
        ScanResult(ReceiptParser.parse(lines), PendingFile(file.path, if (pdf) "application/pdf" else "image/jpeg", name))
    }

    private fun decode(uri: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val max = maxOf(info.size.width, info.size.height)
        if (max > 2400) decoder.setTargetSampleSize(Math.ceil(max / 2400.0).toInt())
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }

    /** Première page d'une facture PDF, rendue à ~2000 px de haut sur fond blanc. */
    private fun renderPdf(uri: Uri): Bitmap {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")!!
        descriptor.use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(0).use { page ->
                    val factor = 2000f / page.height
                    val bitmap = Bitmap.createBitmap((page.width * factor).toInt(), (page.height * factor).toInt(), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap
                }
            }
        }
    }

    private suspend fun recognize(bitmap: Bitmap): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { line -> line.boundingBox?.let { it to line.text } }
            return mergeRows(pieces)
        } finally {
            recognizer.close()
        }
    }

    private fun scale(bitmap: Bitmap, max: Int): Bitmap {
        val ratio = max.toFloat() / maxOf(bitmap.width, bitmap.height)
        return if (ratio >= 1f) bitmap else Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt(), (bitmap.height * ratio).toInt(), true)
    }

    companion object {
        /**
         * Regroupe en rangées les morceaux lus à la même hauteur (libellé à gauche, montant à
         * droite), de haut en bas puis de gauche à droite : « TOTAL TTC … 6,14 » sur une ligne.
         */
        fun mergeRows(pieces: List<Pair<Rect, String>>): List<String> {
            val rows = mutableListOf<MutableList<Pair<Rect, String>>>()
            for (piece in pieces.sortedBy { it.first.centerY() }) {
                val row = rows.lastOrNull()
                val ref = row?.first()?.first
                if (ref != null && Math.abs(piece.first.centerY() - ref.centerY()) < ref.height() * 0.6) row.add(piece) else rows.add(mutableListOf(piece))
            }
            return rows.map { row -> row.sortedBy { it.first.left }.joinToString("  ") { it.second } }
        }
    }
}
