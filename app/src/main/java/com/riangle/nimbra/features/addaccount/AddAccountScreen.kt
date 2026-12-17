package com.riangle.nimbra.features.addaccount

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Brand
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.MicrosoftLogo
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.engine.OAuthProvider

/**
 * 09 · Add account: a welcome in Welcome's voice (its glow, the serif title), then Google,
 * Microsoft and another address as cards, each saying what it covers.
 */
@Composable
fun AddAccountScreen(
    isSigningIn: Boolean,
    onClose: () -> Unit,
    onSignIn: (OAuthProvider) -> Unit,
    onOtherAddress: () -> Unit,
    /**
     * The Gmail form, with an app password: the Google card's, while Google's sign-in is
     * closed to new accounts (`OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW`).
     */
    onGmail: () -> Unit,
) {
    val colors = NimbraTheme.colors
    // Off until the sheet is up, then each part comes in after the one above it.
    var arrived by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { arrived = true }
    // The provider being signed in with: its card shows it is working.
    var signingIn by remember { mutableStateOf<OAuthProvider?>(null) }
    LaunchedEffect(isSigningIn) { if (!isSigningIn) signingIn = null }
    val signIn = { provider: OAuthProvider ->
        signingIn = provider
        onSignIn(provider)
    }

    // The close button sits over the page, which scrolls (and its glow shows) under it.
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val visible = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = visible)
                    .padding(start = 20.dp, end = 20.dp, top = CLOSE_BAR + 8.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Column(Modifier.widthIn(max = WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
                    Hero(arrived)
                    Column(
                        Modifier.padding(top = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ProviderCard(
                            title = stringResource(R.string.add_account_google),
                            detail = stringResource(
                                if (OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW) R.string.add_account_google_detail else R.string.add_account_google_app_password,
                            ),
                            isWorking = isSigningIn && signingIn == OAuthProvider.Google,
                            enabled = !isSigningIn,
                            onClick = { if (OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW) signIn(OAuthProvider.Google) else onGmail() },
                            modifier = Modifier.arrival(arrived, order = 2),
                        ) {
                            Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(22.dp))
                        }
                        ProviderCard(
                            title = stringResource(R.string.add_account_microsoft),
                            detail = stringResource(R.string.add_account_microsoft_detail),
                            isWorking = isSigningIn && signingIn == OAuthProvider.Microsoft,
                            enabled = !isSigningIn,
                            onClick = { signIn(OAuthProvider.Microsoft) },
                            modifier = Modifier.arrival(arrived, order = 3),
                        ) {
                            MicrosoftLogo()
                        }
                        ProviderCard(
                            title = stringResource(R.string.another_address),
                            detail = stringResource(R.string.add_account_other_detail),
                            isWorking = false,
                            enabled = !isSigningIn,
                            onClick = onOtherAddress,
                            modifier = Modifier.arrival(arrived, order = 4),
                        ) {
                            Icon(NimbraIcon.Mail, tint = colors.accent)
                        }
                    }
                    Row(
                        Modifier
                            .padding(top = 24.dp)
                            .arrival(arrived, order = 5)
                            .semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(NimbraIcon.Lock, size = 13.dp, tint = colors.textTertiary)
                        Text(stringResource(R.string.private_by_default), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
            GlassIconButton(NimbraIcon.X, stringResource(R.string.close), onClose)
        }
    }
}

/** The providers fanned out over the glow, the title and the line on privacy. */
@Composable
private fun Hero(arrived: Boolean) {
    val colors = NimbraTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
            Glow(arrived)
            ProviderFan(arrived)
        }
        val title = stringResource(R.string.add_account_title)
        val word = stringResource(R.string.add_account_title_word)
        Text(
            text = buildAnnotatedString {
                val at = title.lastIndexOf(word)
                if (at < 0) {
                    append(title)
                } else {
                    append(title.substring(0, at))
                    withStyle(SpanStyle(fontStyle = NimbraTextStyle.LargeTitleItalic.style.fontStyle)) { append(word) }
                    append(title.substring(at + word.length))
                }
            },
            style = NimbraTextStyle.LargeTitle.style,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.arrival(arrived, order = 1).semantics { heading() },
        )
        Text(
            stringResource(R.string.add_account_subtitle),
            style = NimbraTextStyle.Subhead.style,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp).arrival(arrived, order = 1),
        )
    }
}

/** Welcome's sky: violet into rose behind the fan, fading before the cards. */
@Composable
private fun Glow(arrived: Boolean) {
    val colors = NimbraTheme.colors
    val shown by animateFloatAsState(if (arrived) 1f else 0f, tween(600), label = "glow")
    Box(
        Modifier
            // Takes no room: drawn around the fan's center, past its edges.
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(520.dp.roundToPx(), 420.dp.roundToPx()))
                layout(0, 0) { placeable.place(-placeable.width / 2, -placeable.height / 2) }
            }
            .alpha(shown)
            .blur(36.dp)
            .clearAndSetSemantics {}
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        0f to colors.accent.copy(alpha = 0.32f),
                        0.5f to colors.accentRose.copy(alpha = 0.10f),
                        1f to Color.Transparent,
                        radius = 220.dp.toPx(),
                    ),
                )
            },
    )
}

/**
 * Google, Microsoft and a mail glyph on raised tiles, fanned out and overlapping: what can be
 * added, at a glance. They rise into place as the sheet comes up.
 */
@Composable
private fun ProviderFan(arrived: Boolean) {
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
        FanTile(arrived, angle = -10f, lift = 6.dp, order = 0) {
            Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(28.dp))
        }
        FanTile(arrived, angle = 0f, lift = (-4).dp, order = 1, fill = Brand.button, modifier = Modifier.zIndex(1f)) {
            Icon(NimbraIcon.Mail, size = 28.dp, tint = Color.White)
        }
        FanTile(arrived, angle = 10f, lift = 6.dp, order = 2) {
            MicrosoftLogo(size = 27.dp)
        }
    }
}

@Composable
private fun FanTile(
    arrived: Boolean,
    angle: Float,
    lift: Dp,
    order: Int,
    modifier: Modifier = Modifier,
    fill: Brush? = null,
    logo: @Composable () -> Unit,
) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(TILE_RADIUS)
    val progress = remember { Animatable(if (arrived) 1f else 0f) }
    LaunchedEffect(arrived) {
        if (arrived && progress.value < 1f) {
            kotlinx.coroutines.delay(50L * order)
            progress.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow))
        }
    }
    val opacity by animateFloatAsState(if (arrived) 1f else 0f, tween(300, delayMillis = 50 * order), label = "tile")
    Box(
        modifier
            .graphicsLayer {
                val p = progress.value
                rotationZ = angle * p
                translationY = (18.dp.toPx() + (lift.toPx() - 18.dp.toPx()) * p)
                alpha = opacity
            }
            .size(TILE_SIZE)
            .dropShadow(shape, Shadow(radius = 28.dp, color = Color.Black.copy(alpha = 0.22f), offset = DpOffset(0.dp, 8.dp)))
            .clip(shape)
            .background(colors.surfaceRaised)
            .then(if (fill != null) Modifier.background(fill) else Modifier.background(colors.surfaceHover))
            .border(1.dp, colors.borderSubtle, shape),
        contentAlignment = Alignment.Center,
    ) {
        logo()
    }
}

/**
 * A way to add an account: its logo on a tile, its name and what it covers, and a chevron
 * (a spinner while it signs in). Gives under the finger: a touch smaller and dimmer.
 */
@Composable
private fun ProviderCard(
    title: String,
    detail: String,
    isWorking: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    logo: @Composable () -> Unit,
) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val tileShape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(180), label = "press")
    Row(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (pressed) 0.85f else 1f
            }
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceHover)
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(tileShape)
                .background(colors.surfaceRaised)
                .border(1.dp, colors.borderSubtle, tileShape),
            contentAlignment = Alignment.Center,
        ) { logo() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
            Text(detail, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        }
        Crossfade(isWorking, Modifier.width(20.dp), animationSpec = tween(200), label = "working") { working ->
            Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                if (working) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = colors.textSecondary, strokeWidth = 2.dp)
                } else {
                    Icon(NimbraIcon.Next, size = 16.dp, tint = colors.textTertiary)
                }
            }
        }
    }
}

/** Fades and rises into place, after the parts before it. */
@Composable
private fun Modifier.arrival(arrived: Boolean, order: Int): Modifier {
    val progress by animateFloatAsState(
        if (arrived) 1f else 0f,
        tween(550, delayMillis = 120 + 60 * order),
        label = "arrival",
    )
    return graphicsLayer {
        alpha = progress
        translationY = 14.dp.toPx() * (1f - progress)
    }
}

private val WIDTH = 440.dp

/** The close button's bar: the button and the room above it. */
private val CLOSE_BAR = 52.dp
private val TILE_SIZE = 68.dp
private val TILE_RADIUS = 20.dp
