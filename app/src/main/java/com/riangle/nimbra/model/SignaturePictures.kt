package com.riangle.nimbra.model

import android.graphics.BitmapFactory
import com.riangle.nimbra.R
import com.riangle.nimbra.core.KeptSignaturePicture
import com.riangle.nimbra.core.SignaturePicturePlacement
import com.riangle.nimbra.core.SignaturePictureSize
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.MailError
import java.util.Base64

// A picture in a signature (a logo, mostly), beside its text or above it. The engine keeps the
// picture and writes the HTML; a signature is always saved with its `nimbra-sig:` address, and
// only what is shown has the picture itself. The engine puts it in each message as it is sent.

/** A signature's picture as the editor lays it out. */
data class SignaturePicture(
    val kept: KeptSignaturePicture,
    /** What it shows, for those who cannot see it. */
    val alt: String = "",
    val placement: SignaturePicturePlacement = SignaturePicturePlacement.BESIDE,
    /** Null: a size of its own, set on a computer, kept until another is chosen. */
    val size: SignaturePictureSize? = SignaturePictureSize.MEDIUM,
    /** The width and height it is shown at while [size] is null. */
    val own: Pair<String, String>? = null,
)

/** A signature's HTML taken apart for the text editor: its text, and its picture when it has one there. */
data class SignatureParts(val text: String, val picture: SignaturePicture?)

/** What came of choosing a picture. */
sealed interface PictureAdded {
    data class Kept(val picture: KeptSignaturePicture) : PictureAdded
    /** Why not, as a string resource. */
    data class Refused(val reason: Int) : PictureAdded
}

/** The largest file a picture is made from (core's `MAX_INPUT`). */
const val SIGNATURE_PICTURE_LIMIT = 10 * 1024 * 1024

object SignaturePictures {
    /** What a signature's own picture's address starts with. */
    const val SCHEME = "nimbra-sig:"

    // As the engine writes them (`signature::clean`), so nothing else is taken for one.
    private const val IMAGE = """<img src="(nimbra-sig:[0-9a-f]{64})"(?: alt="([^"]*)")?(?: width="([0-9]+)")?(?: height="([0-9]+)")? style="vertical-align:middle">"""
    private val above = Regex("^<div>$IMAGE</div>(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val beside = Regex(
        """^<table border="0" cellpadding="0" cellspacing="0"><tbody><tr><td valign="middle" style="padding-right:16px">""" +
            IMAGE + """</td><td valign="middle">(.*)</td></tr></tbody></table>$""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val measure = Regex(""" width="([0-9]+)" height="([0-9]+)"""")

    /** The signature's HTML to save: its text with the picture put in. Memory only. */
    fun html(text: String, picture: SignaturePicture, functions: EngineFunctions): String {
        // An editor with nothing in it holds an empty line.
        val written = if (SignatureHTML.text(text).let { it.isComplete && it.text.isBlank() }) "" else text
        val size = picture.size ?: SignaturePictureSize.MEDIUM
        val html = functions.signaturePictureHtml(written, picture.kept, picture.alt.trim(), picture.placement, size)
        val own = picture.own
        if (picture.size != null || own == null) return html
        // The first one is the picture's: it comes before the text either way.
        val at = measure.find(html) ?: return html
        return html.replaceRange(at.range, """ width="${own.first}" height="${own.second}"""")
    }

    /**
     * A saved signature's text and picture, when it is one picture beside its text or above
     * it; null for any other, which is edited as HTML. [pixels] is a kept picture's own size.
     */
    fun parts(html: String, functions: EngineFunctions, pixels: (src: String) -> Pair<Int, Int>?): SignatureParts? {
        val (found, placement) = beside.find(html)?.let { it to SignaturePicturePlacement.BESIDE }
            ?: above.find(html)?.let { it to SignaturePicturePlacement.ABOVE }
            ?: return null
        val (src, alt, width, height, text) = found.destructured
        if (SCHEME in text || !SignatureHTML.text(text).isComplete) return null
        val (pixelWidth, pixelHeight) = pixels(src) ?: return null
        val kept = KeptSignaturePicture(src.removePrefix(SCHEME), src, pixelWidth.toUInt(), pixelHeight.toUInt())
        val picture = SignaturePicture(kept, SignatureHTML.decode(alt), placement)
        // A small picture is the same in more than one size: the middle one first.
        val size = listOf(SignaturePictureSize.MEDIUM, SignaturePictureSize.SMALL, SignaturePictureSize.LARGE)
            .firstOrNull { html(text, picture.copy(size = it), functions) == html }
        if (size != null) return SignatureParts(text, picture.copy(size = size))
        // One at its own size, or whose size is left to the picture, which the editor cannot keep.
        if (width.isEmpty() || height.isEmpty()) return null
        val own = picture.copy(size = null, own = width to height)
        return SignatureParts(text, own).takeIf { html(text, own, functions) == html }
    }

    /** A `data:` image's bytes. */
    fun bytes(dataUri: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(dataUri.substringAfter(";base64,", "").ifEmpty { return null }) }.getOrNull()

    /** Why the engine did not take a picture. Its words are English, so they are told apart here. */
    fun refusal(error: MailError): Int = when {
        error is MailError.Invalid && "too detailed" in error.reason -> R.string.signature_picture_too_detailed
        error is MailError.Invalid && "larger than" in error.reason -> R.string.signature_picture_too_large
        error is MailError.Invalid -> R.string.signature_picture_not_picture
        else -> R.string.signature_picture_not_saved
    }

    /** The picture's size in pixels, from its header. */
    fun pixels(bytes: ByteArray): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return (options.outWidth to options.outHeight).takeIf { it.first > 0 && it.second > 0 }
    }
}

/** Prepares and keeps a picture chosen for a signature ([bytes] null: the file could not be read). Disk. */
suspend fun AppModel.addSignaturePicture(bytes: ByteArray?): PictureAdded {
    if (bytes == null) return PictureAdded.Refused(R.string.signature_picture_unreadable)
    if (bytes.size > SIGNATURE_PICTURE_LIMIT) return PictureAdded.Refused(R.string.signature_picture_too_large)
    val host = host ?: return PictureAdded.Refused(R.string.signature_picture_not_saved)
    return try {
        PictureAdded.Kept(host.call { functions.addSignaturePicture(bytes) })
    } catch (error: MailError) {
        PictureAdded.Refused(SignaturePictures.refusal(error))
    }
}

/** A signature's HTML for the text editor (`SignaturePictures.parts`); as it is when it has no picture there. Disk. */
suspend fun AppModel.signatureParts(
    html: String,
    pixels: (ByteArray) -> Pair<Int, Int>? = SignaturePictures::pixels,
): SignatureParts {
    if (SignaturePictures.SCHEME !in html) return SignatureParts(html, null)
    return engine(null) {
        SignaturePictures.parts(html, functions) { src ->
            functions.signaturePictureDataUri(src)?.let(SignaturePictures::bytes)?.let(pixels)
        }
    } ?: SignatureParts(html, null)
}

/** The kept picture's bytes, to show. Disk. */
suspend fun AppModel.signaturePictureBytes(src: String): ByteArray? =
    engine(null) { functions.signaturePictureDataUri(src)?.let(SignaturePictures::bytes) }

/** A signature's HTML to show, its pictures in it. Never saved. Disk when it has one. */
suspend fun AppModel.signatureShown(html: String): String =
    if (SignaturePictures.SCHEME !in html) html else engine(null) { functions.signatureHtmlShown(html) } ?: html
