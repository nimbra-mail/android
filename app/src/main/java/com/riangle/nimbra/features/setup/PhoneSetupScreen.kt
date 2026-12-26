package com.riangle.nimbra.features.setup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SecondaryButton
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.features.settings.BACKUP_TYPE
import com.riangle.nimbra.features.settings.displayName
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.PhoneSetupProblem
import com.riangle.nimbra.model.PhoneSetupStep
import com.riangle.nimbra.model.closePhoneSetup
import com.riangle.nimbra.model.scanPhoneSetupAgain
import com.riangle.nimbra.model.scannedPhoneSetup
import com.riangle.nimbra.model.setUpFromFile
import java.io.FileNotFoundException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the camera screen shows. */
private enum class Shown { Camera, Refused, NoCamera, NotFound, Interrupted, Newer }

/**
 * Set up from my computer (iOS: PhoneSetupView): the camera over the whole screen, reading the
 * code Nimbra shows on the computer, then what went wrong, each with its way out. The camera is
 * asked for when this opens; refused or missing, Use a file imports a backup instead. A window
 * of its own, as it opens over Settings' sheet too.
 */
@Composable
fun PhoneSetupScreen(model: AppModel, step: PhoneSetupStep) {
    val close = { model.closePhoneSetup() }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        var isAllowed by remember { mutableStateOf(context.allowsCamera()) }
        var isRefused by rememberSaveable { mutableStateOf(false) }
        var isUnavailable by remember { mutableStateOf(false) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            isAllowed = allowed
            isRefused = !allowed
        }
        var hasAsked by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (isAllowed || hasAsked) return@LaunchedEffect
            hasAsked = true
            permission.launch(Manifest.permission.CAMERA)
        }
        // Allowed in the system's settings while the app was away.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { isAllowed = context.allowsCamera() } }

        val shown = when (step) {
            is PhoneSetupStep.Failed -> when (step.problem) {
                PhoneSetupProblem.NotFound -> Shown.NotFound
                PhoneSetupProblem.Interrupted -> Shown.Interrupted
                PhoneSetupProblem.Newer -> Shown.Newer
            }
            PhoneSetupStep.Connecting -> Shown.Camera
            else -> when {
                isUnavailable -> Shown.NoCamera
                isRefused && !isAllowed -> Shown.Refused
                else -> Shown.Camera
            }
        }
        val again = {
            isUnavailable = false
            model.scanPhoneSetupAgain()
        }

        val dark = NimbraTheme.colors.isDark
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            // The picture is dark in both themes; the pages are the theme's.
            window?.let {
                val bars = WindowCompat.getInsetsController(it, it.decorView)
                bars.isAppearanceLightStatusBars = !dark && shown != Shown.Camera
                bars.isAppearanceLightNavigationBars = !dark && shown != Shown.Camera
                // The screen fills the window: nothing under it to dim.
                it.setDimAmount(0f)
            }
        }

        var backProgress by remember { mutableFloatStateOf(0f) }
        PredictiveBackHandler { progress ->
            try {
                progress.collect { backProgress = it.progress }
                close()
            } catch (cancelled: CancellationException) {
                backProgress = 0f
                throw cancelled
            }
        }
        AnimatedContent(
            shown,
            Modifier.fillMaxSize().graphicsLayer {
                val scale = 1f - 0.1f * backProgress
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(28.dp * backProgress)
                clip = backProgress > 0f
            },
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) },
            label = "phone setup",
        ) { page ->
            when (page) {
                Shown.Camera -> Scan(
                    isOn = isAllowed,
                    isConnecting = step == PhoneSetupStep.Connecting,
                    onCode = { model.scannedPhoneSetup(it) },
                    onUnavailable = { isUnavailable = true },
                    onClose = close,
                )
                Shown.Refused -> Problem(model, R.string.setup_camera_refused, R.string.setup_camera_refused_detail, R.string.open_settings, close) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                Shown.NoCamera -> Problem(model, R.string.setup_no_camera, R.string.setup_no_camera_detail, R.string.setup_scan_again, close, again)
                Shown.NotFound -> Problem(model, R.string.setup_not_found, R.string.setup_not_found_detail, R.string.setup_scan_again, close, again)
                Shown.Interrupted -> Problem(model, R.string.setup_interrupted, R.string.setup_interrupted_detail, R.string.setup_scan_again, close, again)
                Shown.Newer -> Problem(model, R.string.setup_newer, null, R.string.setup_scan_again, close, again)
            }
        }
    }
}

/** The camera's picture, the corners to put the code in, and what to do, or that the settings are on their way. */
@Composable
private fun Scan(isOn: Boolean, isConnecting: Boolean, onCode: (String) -> Unit, onUnavailable: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (isOn) CameraPreview(onCode, onUnavailable)
        // White on the picture, whatever the theme, with the light kept off the words.
        NimbraTheme(dark = true) {
            Canvas(Modifier.fillMaxSize()) {
                val dark = Color.Black.copy(alpha = 0.7f)
                val top = SHADE.toPx()
                drawRect(Brush.verticalGradient(0f to dark, 0.5f to dark, 1f to Color.Transparent, endY = top), size = Size(size.width, top))
                // The hint grows with the font size, up from the bottom.
                val hint = SHADE.toPx() * 1.4f * fontScale.coerceAtLeast(1f)
                val from = size.height - hint
                drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, 0.45f to dark, 1f to dark, startY = from, endY = size.height),
                    Offset(0f, from), Size(size.width, hint),
                )
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                SheetNavBar(stringResource(R.string.setup_scan_title), SheetLeading.Close, onClose)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Frame(Modifier.size(FRAME))
                }
                AnimatedContent(
                    isConnecting,
                    Modifier.widthIn(max = PAGE_WIDTH).padding(horizontal = 24.dp, vertical = 20.dp),
                    transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) },
                    label = "hint",
                ) { connecting ->
                    Column(
                        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (connecting) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            Text(
                                stringResource(if (connecting) R.string.setup_connecting else R.string.setup_point),
                                style = NimbraTextStyle.BodyMedium.style, color = Color.White, textAlign = TextAlign.Center,
                            )
                        }
                        Text(
                            stringResource(R.string.setup_point_detail),
                            style = NimbraTextStyle.Subhead.style, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** Four white corners. */
@Composable
private fun Frame(modifier: Modifier) {
    Canvas(modifier) {
        val arm = 40.dp.toPx()
        val radius = 18.dp.toPx()
        val line = 4.dp.toPx()
        val corner = Path().apply {
            moveTo(0f, arm)
            lineTo(0f, radius)
            arcTo(Rect(Offset.Zero, Size(radius * 2, radius * 2)), 180f, 90f, false)
            lineTo(arm, 0f)
        }
        repeat(4) { quarter ->
            drawContext.canvas.save()
            drawContext.transform.rotate(90f * quarter, center)
            drawPath(corner, Color.White, style = Stroke(line))
            drawContext.canvas.restore()
        }
    }
}

/** What went wrong and what to do about it: [action], or Use a file, which is Settings › Backup's Import…. */
@Composable
private fun Problem(model: AppModel, title: Int, detail: Int?, action: Int, onClose: () -> Unit, onAction: () -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) { context.contentResolver.displayName(uri) } ?: uri.lastPathSegment.orEmpty()
            model.setUpFromFile(name) { context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(name) }
        }
    }
    Column(Modifier.fillMaxSize().background(colors.bgList).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetNavBar(stringResource(R.string.setup_scan_title), SheetLeading.Close, onClose)
        Column(
            Modifier.weight(1f).widthIn(max = PAGE_WIDTH).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(title), style = NimbraTextStyle.Subject.style, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
            if (detail != null) Text(stringResource(detail), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary)
        }
        Column(Modifier.widthIn(max = PAGE_WIDTH).padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(stringResource(action), onAction)
            SecondaryButton(stringResource(R.string.setup_use_a_file), { picker.launch(arrayOf(BACKUP_TYPE)) })
        }
    }
}

private fun android.content.Context.allowsCamera(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** The most a page's words and buttons take across, on a tablet. */
internal val PAGE_WIDTH = 440.dp
private val FRAME = 240.dp
/** The darkened bands behind the title and the hint. */
private val SHADE = 150.dp
