package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.KeptSignaturePicture
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SignaturePicturePlacement
import com.riangle.nimbra.core.SignaturePictureSize
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A picture in a signature: laid out, taken apart again to edit, shown, and always saved by its address. */
class SignaturePicturesTest {
    private val functions = FakeFunctions()
    private val kept = KeptSignaturePicture("a".repeat(64), "nimbra-sig:" + "a".repeat(64), 200u, 100u)
    private val pixels = { _: String -> 200 to 100 }

    @Test fun aSignatureOpensAsItWasLaidOut() {
        for (placement in SignaturePicturePlacement.entries) {
            for (size in SignaturePictureSize.entries) {
                val picture = SignaturePicture(kept, "Ana & \"Co\"", placement, size)
                val html = SignaturePictures.html("<div>Ana <b>Lima</b></div>", picture, functions)
                assertEquals(SignatureParts("<div>Ana <b>Lima</b></div>", picture), SignaturePictures.parts(html, functions, pixels))
            }
        }
    }

    @Test fun anEmptyEditorIsNoText() {
        val html = SignaturePictures.html("<div><br></div>", SignaturePicture(kept), functions)
        val parts = SignaturePictures.parts(html, functions, pixels)!!
        assertEquals("", parts.text)
        assertEquals(SignaturePicturePlacement.ABOVE, parts.picture!!.placement)
    }

    @Test fun aSizeOfItsOwnStaysUntilAnotherIsChosen() {
        val html = SignaturePictures.html("<div>Ana</div>", SignaturePicture(kept), functions)
            .replace("width=\"128\" height=\"64\"", "width=\"150\" height=\"75\"")
        val parts = SignaturePictures.parts(html, functions, pixels)!!
        assertNull(parts.picture!!.size)
        assertEquals(html, SignaturePictures.html(parts.text, parts.picture!!, functions))
        val large = SignaturePictures.html(parts.text, parts.picture!!.copy(size = SignaturePictureSize.LARGE, own = null), functions)
        assertTrue("height=\"96\"" in large)
    }

    @Test fun anyOtherLayoutIsEditedAsHtml() {
        val image = "<img src=\"${kept.src}\" width=\"128\" height=\"64\" style=\"vertical-align:middle\">"
        val others = listOf(
            // In the middle of the text, twice, over a list, from the web, or no longer kept.
            "<div>Ana</div><div>$image</div>",
            "<div>$image</div><div>$image</div>",
            "<div>$image</div><ul><li>Ana</li></ul>",
            "<div><img src=\"https://e.test/l.png\" style=\"vertical-align:middle\"></div>Ana",
        )
        for (html in others) assertNull(html, SignaturePictures.parts(html, functions, pixels))
        assertNull(SignaturePictures.parts("<div>$image</div>Ana", functions) { null })
        // Its size is left to the picture: taking it apart would lose that.
        assertNull(SignaturePictures.parts("<div><img src=\"${kept.src}\" style=\"vertical-align:middle\"></div>Ana", functions, pixels))
    }

    @Test fun aPictureIsSavedByItsAddressAndShownItself() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail)))
        val app = FakeEngine.model(engine, this, functions).also { it.start() }
        val added = app.addSignaturePicture(byteArrayOf(1, 2, 3)) as PictureAdded.Kept
        val html = SignaturePictures.html("<div>Ana</div>", SignaturePicture(added.picture), functions)
        app.saveSignature(null, "g1", "Work", html, isDefault = true)
        val saved = app.state.value.signatures["g1"]!!.single().html
        assertTrue(added.picture.src in saved)
        assertFalse("data:" in saved)
        val shown = app.signatureShown(saved)
        assertTrue("src=\"data:image/png;base64,AQID\"" in shown)
        assertFalse(SignaturePictures.SCHEME in shown)
        assertEquals("<div>Ana</div>", app.signatureParts(saved) { 200 to 100 }.text)
        assertEquals(listOf<Byte>(1, 2, 3), app.signaturePictureBytes(added.picture.src)!!.toList())
    }

    @Test fun aRefusedPictureSaysWhyInTheUsersLanguage() = runTest {
        val app = FakeEngine.model(FakeEngine(listOf(gmail)), this, functions).also { it.start() }
        suspend fun reason(bytes: ByteArray?) = (app.addSignaturePicture(bytes) as PictureAdded.Refused).reason
        assertEquals(R.string.signature_picture_unreadable, reason(null))
        assertEquals(R.string.signature_picture_too_large, reason(ByteArray(SIGNATURE_PICTURE_LIMIT + 1)))
        // The engine's own words (core's `PictureError`).
        for ((words, said) in listOf(
            "the file is not a PNG, JPEG, GIF or WebP picture" to R.string.signature_picture_not_picture,
            "the picture is too detailed to send in a signature" to R.string.signature_picture_too_detailed,
            "the picture is larger than 10 MB" to R.string.signature_picture_too_large,
        )) {
            functions.pictureRefused = NimbraException.Invalid(words)
            assertEquals(said, reason(byteArrayOf(1)))
        }
        functions.pictureRefused = NimbraException.Failed("the picture could not be saved")
        assertEquals(R.string.signature_picture_not_saved, reason(byteArrayOf(1)))
        assertNull(app.state.value.alert)
    }
}
