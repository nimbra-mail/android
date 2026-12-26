package com.riangle.nimbra.features.welcome

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.app.AppLayout
import com.riangle.nimbra.app.WindowShape
import com.riangle.nimbra.app.duo.DuoPosture
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.MicrosoftLogo
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.ProviderButton
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.engine.OAuthProvider

/**
 * 01 · Welcome: connect the first account. Laid out for the [window] (iOS: WelcomeView): the
 * phone's (the words, then the sign-ins at the bottom); a tablet's, the words and the buttons
 * together a little below the middle; a foldable's open screen, the words on the left half and
 * the sign-ins on the right (book), or above and below the crease (tabletop).
 */
@Composable
fun WelcomeScreen(
    isSigningIn: Boolean,
    onSignIn: (OAuthProvider) -> Unit,
    onOtherAddress: () -> Unit,
    /** The Gmail form, with an app password: Google's button while its sign-in is closed to new accounts. */
    onGmail: () -> Unit,
    /** Set up from my computer: its settings and accounts, by scanning a code. */
    onSetUp: () -> Unit,
    window: WindowShape? = null,
) {
    val colors = NimbraTheme.colors
    val isTablet = window != null && window.isTablet && window.layout != AppLayout.Compact
    val posture = window?.takeIf { !isTablet }?.posture
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.bgList)) {
        val width = maxWidth
        val height = maxHeight
        // Where the glow sits: over the icon (Figma: the Glow ellipse's centre).
        val glow = when {
            isTablet -> Offset(0.5f, 0.48f)
            posture == DuoPosture.Landscape -> Offset(0.25f, 273f / 626)
            posture == DuoPosture.Portrait -> Offset(0.5f, 270f / 890)
            else -> null
        }
        val size = with(density) { Offset(width.toPx(), height.toPx()) }
        // A soft sky behind the icon, like the desktop's first screen.
        Box(
            Modifier
                .fillMaxSize()
                .blur(40.dp)
                .background(
                    Brush.radialGradient(
                        0f to colors.accent.copy(alpha = 0.34f),
                        0.5f to colors.accentRose.copy(alpha = 0.08f),
                        1f to Color.Transparent,
                        center = glow?.let { Offset(it.x * size.x, it.y * size.y) } ?: Offset.Unspecified,
                        radius = if (glow == null) 780f else with(density) { (if (isTablet) 420.dp else 260.dp).toPx() },
                    ),
                ),
        )
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val safeHeight = height - safe.calculateTopPadding() - safe.calculateBottomPadding()
        val buttons = @Composable { Buttons(isSigningIn, onSignIn, onOtherAddress, onGmail, onSetUp) }
        when {
            isTablet -> Column(
                Modifier.fillMaxSize().safeDrawingPadding().offset(y = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(72.dp, Alignment.CenterVertically),
            ) {
                Hero(subtitle = R.string.welcome_subtitle_tablet, subtitleWidth = 440.dp)
                Box(Modifier.width(ActionsWidth)) { buttons() }
            }
            // 01 · Welcome · Open landscape: the icon and the words on the left half, the
            // sign-ins on the right, each centred in its half, clear of the crease.
            posture == DuoPosture.Landscape -> Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(width / 2), contentAlignment = Alignment.Center) { Hero() }
                Box(Modifier.weight(1f).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.widthIn(max = ActionsWidth)) { buttons() }
                }
            }
            // 01 · Welcome · Open portrait: the icon and the words end 64 above the crease, the
            // sign-ins start 96 below it.
            posture == DuoPosture.Portrait -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(height / 2).padding(bottom = 64.dp), contentAlignment = Alignment.BottomCenter) { Hero() }
                Box(Modifier.widthIn(max = ActionsWidth).padding(top = 96.dp).padding(horizontal = 20.dp)) { buttons() }
            }
            else -> Column(
                // As tall as the screen, the words in the middle of what the buttons leave, or
                // scrolled when the largest text takes more.
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).heightIn(min = safeHeight).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(16.dp))
                Hero()
                Box(Modifier.widthIn(max = ActionsWidth).padding(top = 16.dp, bottom = 16.dp)) { buttons() }
            }
        }
    }
}

/** The kit's 354 dp buttons' width. */
private val ActionsWidth = 354.dp

/** The sign-ins: Google, Microsoft, another address, and the promise under them; then the quiet row for who has Nimbra on a computer. */
@Composable
private fun Buttons(isSigningIn: Boolean, onSignIn: (OAuthProvider) -> Unit, onOtherAddress: () -> Unit, onGmail: () -> Unit, onSetUp: () -> Unit) {
    val colors = NimbraTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // While Google reviews Nimbra, a new Gmail account comes in with an app password
        // (`OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW`).
        val google = { if (OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW) onSignIn(OAuthProvider.Google) else onGmail() }
        ProviderButton(stringResource(R.string.continue_with_google), google, enabled = !isSigningIn) {
            Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(20.dp))
        }
        ProviderButton(stringResource(R.string.continue_with_microsoft), { onSignIn(OAuthProvider.Microsoft) }, enabled = !isSigningIn) {
            MicrosoftLogo()
        }
        Text(
            stringResource(R.string.use_another_address),
            style = NimbraTextStyle.BodyMedium.style,
            color = colors.accent,
            modifier = Modifier
                .padding(top = 2.dp)
                .clickable(enabled = !isSigningIn, role = Role.Button, onClick = onOtherAddress)
                .padding(8.dp),
        )
        // Centred like the lines above when a language takes two lines to say it (Russian).
        Text(stringResource(R.string.private_by_default), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, textAlign = TextAlign.Center)
        Column {
            RowDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = !isSigningIn, role = Role.Button, onClick = onSetUp).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NimbraIcon.Smartphone, tint = colors.accent)
                Text(stringResource(R.string.setup_from_computer), style = NimbraTextStyle.BodyMedium.style, color = colors.textPrimary)
            }
        }
    }
}

/** The icon, "Connect your inbox", and where the mail stays ([subtitle], wrapped at [subtitleWidth]). */
@Composable
private fun Hero(subtitle: Int = R.string.welcome_subtitle, subtitleWidth: Dp = 300.dp) {
    val colors = NimbraTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Image(painterResource(R.drawable.app_icon_preview), contentDescription = null, modifier = Modifier.size(112.dp))
        val title = stringResource(R.string.connect_your_inbox)
        val word = stringResource(R.string.connect_your_inbox_word)
        Text(
            text = buildAnnotatedString {
                val at = title.indexOf(word)
                if (at < 0) {
                    append(title)
                } else {
                    append(title.substring(0, at))
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(word) }
                    append(title.substring(at + word.length))
                }
            },
            style = NimbraTextStyle.LargeTitle.style,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(subtitle),
            style = NimbraTextStyle.Subhead.style,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = subtitleWidth),
        )
    }
}
