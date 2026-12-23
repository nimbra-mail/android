package com.riangle.nimbra.features.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.KeptSignaturePicture
import com.riangle.nimbra.core.SignaturePicturePlacement
import com.riangle.nimbra.core.SignaturePictureSize
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SegmentedControl
import com.riangle.nimbra.features.compose.Attachments
import com.riangle.nimbra.features.thread.web.MailWebView
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.PictureAdded
import com.riangle.nimbra.model.SignaturePicture
import com.riangle.nimbra.model.addSignaturePicture
import com.riangle.nimbra.model.signaturePictureBytes
import com.riangle.nimbra.model.signatureShown
import kotlinx.coroutines.launch

/** The longest description the engine keeps of a picture. */
private const val ALT_LIMIT = 200

private val placements = listOf(
    SignaturePicturePlacement.BESIDE to R.string.signature_picture_beside,
    SignaturePicturePlacement.ABOVE to R.string.signature_picture_above,
)

private val sizes = listOf(
    SignaturePictureSize.SMALL to R.string.signature_picture_small,
    SignaturePictureSize.MEDIUM to R.string.signature_picture_medium,
    SignaturePictureSize.LARGE to R.string.signature_picture_large,
)

/**
 * The signature's picture (a logo, mostly): added from the system's photo picker, which needs
 * no permission, then where it stands, how large, and what it shows. On the desktop it is put
 * in at the cursor and dragged; here it is beside the text or above it.
 */
@Composable
fun SignaturePictureCard(model: AppModel, picture: SignaturePicture?, onChange: (SignaturePicture?) -> Unit) {
    val colors = NimbraTheme.colors
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    var isAdding by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<Int?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isAdding = true
        refusal = null
        scope.launch {
            // HEIC, which the engine does not read, comes back as JPEG.
            val bytes = Attachments.photos(resolver, listOf(uri), "photo").firstOrNull()?.bytes
            when (val added = model.addSignaturePicture(bytes)) {
                is PictureAdded.Kept -> onChange(SignaturePicture(added.picture))
                is PictureAdded.Refused -> refusal = added.reason
            }
            isAdding = false
        }
    }

    GroupCard(Modifier.padding(top = 4.dp)) {
        if (picture == null) {
            ListRow(
                stringResource(if (isAdding) R.string.signature_picture_adding else R.string.signature_picture_add),
                icon = NimbraIcon.Image,
                divider = false,
                enabled = !isAdding,
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            )
        } else {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Picture(model, picture)
                SegmentedControl(
                    options = placements.map { (placement, label) -> placement to stringResource(label) },
                    selection = picture.placement,
                    onSelect = { onChange(picture.copy(placement = it)) },
                )
                SegmentedControl<SignaturePictureSize?>(
                    options = sizes.map { (size, label) -> size to stringResource(label) },
                    selection = picture.size,
                    onSelect = { onChange(picture.copy(size = it, own = null)) },
                )
            }
            FieldRow(
                label = stringResource(R.string.signature_picture_alt),
                value = picture.alt,
                onValueChange = { typed -> onChange(picture.copy(alt = typed.replace('\n', ' ').take(ALT_LIMIT))) },
                divider = true,
                placeholder = stringResource(R.string.signature_picture_alt_placeholder),
            )
            ListRow(
                stringResource(R.string.remove_picture),
                icon = NimbraIcon.Trash,
                titleColor = colors.accentRose,
                iconColor = colors.accentRose,
                onClick = { onChange(null) },
            )
        }
    }
    val refused = refusal
    if (refused != null) {
        Text(
            stringResource(refused),
            style = NimbraTextStyle.Subhead.style,
            color = colors.accentRose,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        GroupFootnote(stringResource(R.string.signature_picture_footnote))
    }
}

/** The picture itself, no larger than its own pixels. */
@Composable
private fun Picture(model: AppModel, picture: SignaturePicture) {
    val image by produceState<ImageBitmap?>(null, picture.kept.src) {
        value = model.signaturePictureBytes(picture.kept.src)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
    }
    val name = picture.alt.ifBlank { stringResource(R.string.signature_picture) }
    Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
        image?.let {
            val height = with(LocalDensity.current) { it.height.toDp() }
            Image(it, name, Modifier.heightIn(max = minOf(height, 96.dp)), contentScale = ContentScale.Fit)
        }
    }
}

/** A signature with a picture as it is sent, in the same locked-down view a message is read in. */
@Composable
fun PicturePreview(model: AppModel, html: String) {
    val isDark = NimbraTheme.colors.isDark
    val shown by produceState<String?>(null, html) { value = model.signatureShown(html) }
    Box(Modifier.fillMaxWidth().heightIn(min = 176.dp).clip(RoundedCornerShape(18.dp))) {
        shown?.let {
            MailWebView(
                html = it,
                // Images from the web stay out, as everywhere until they are asked for.
                images = false,
                dark = isDark,
                darken = isDark,
                textScale = 1f,
                fetch = { null },
                open = {},
                ready = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Keeps the picture being laid out while the phone turns or the app is put away. */
val PictureSaver = Saver<SignaturePicture?, List<String>>(
    save = { picture ->
        picture?.run {
            listOf(
                kept.id, kept.src, kept.width.toString(), kept.height.toString(), alt, placement.name,
                size?.name.orEmpty(), own?.first.orEmpty(), own?.second.orEmpty(),
            )
        } ?: emptyList()
    },
    restore = { saved ->
        if (saved.isEmpty()) {
            null
        } else {
            SignaturePicture(
                KeptSignaturePicture(saved[0], saved[1], saved[2].toUInt(), saved[3].toUInt()),
                saved[4],
                SignaturePicturePlacement.valueOf(saved[5]),
                saved[6].takeIf { it.isNotEmpty() }?.let(SignaturePictureSize::valueOf),
                (saved[7] to saved[8]).takeIf { saved[7].isNotEmpty() },
            )
        }
    },
)
