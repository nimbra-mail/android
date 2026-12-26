package com.riangle.nimbra.features.compose

import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SearchField
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.features.templates.NoTemplates
import com.riangle.nimbra.features.templates.templateRows
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.TemplatesState
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.forgetDeletedTemplate
import com.riangle.nimbra.model.isEmpty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The templates' panel in the keyboard's place, and how the two swap: the panel is as tall as the
 * keyboard was, and its room is kept until the keyboard is back, so the message and the bar over
 * it do not move.
 */
@Stable
class TemplatesPanelState internal constructor(
    private val scope: CoroutineScope,
    /** Hides the keyboard, the message's too. */
    private val hideKeyboard: () -> Unit,
    /** Whether the composer's window has the focus: a sheet just closed has it for a moment more. */
    private val hasWindow: () -> Boolean,
    /** The keyboard's height now, and the one it is going to, in pixels. */
    private val imeNow: () -> Int,
    private val imeTarget: () -> Int,
) {
    /** The panel is asked for: the bar's icon is on. */
    var isShown by mutableStateOf(false)
        private set
    /** Search made it tall, over the whole composer. */
    var isTall by mutableStateOf(false)
    /** The height it takes the keyboard's place at, in pixels. */
    internal var height by mutableIntStateOf(0)
    private val open = Animatable(0f)
    private var swap: Job? = null

    /** The room it takes at the foot, in pixels. */
    val room: Int get() = (height * open.value).toInt()

    /** The panel for the keyboard. With no keyboard up it slides in. */
    fun show() {
        val replaces = imeNow() > 0
        isShown = true
        swap?.cancel()
        swap = scope.launch { if (replaces) open.snapTo(1f) else open.animateTo(1f, tween(250)) }
        hideKeyboard()
    }

    /** The panel goes, and no keyboard comes (Back). */
    fun close() {
        isShown = false
        isTall = false
        swap?.cancel()
        swap = scope.launch { open.animateTo(0f, tween(250)) }
    }

    /** The keyboard for the panel: [ask] brings it, unless it is coming already. */
    fun giveWay(ask: () -> Unit) {
        isShown = false
        isTall = false
        swap?.cancel()
        swap = scope.launch {
            // Asked for before, the keyboard would not come.
            withTimeoutOrNull(1000) { snapshotFlow { hasWindow() }.first { it } }
            ask()
            // Not there (a keyboard of keys): the room goes all the same.
            withTimeoutOrNull(700) { snapshotFlow { imeTarget() > 0 && imeNow() == imeTarget() }.first { it } }
            if (imeNow() >= height) open.snapTo(0f) else open.animateTo(0f, tween(200))
        }
    }

    /** The search closed: the panel at its own height again. */
    fun shorten() {
        isTall = false
        hideKeyboard()
    }
}

/** The keyboard's height by the window's width, kept for the next message: an upright screen's is not a wide one's. */
private val keyboardHeights = mutableMapOf<Int, Int>()

/** [isCovered]: a sheet over the composer has the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberTemplatesPanel(isCovered: Boolean): TemplatesPanelState {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val windowInfo = LocalWindowInfo.current
    val window = windowInfo.containerSize
    val navigation = WindowInsets.navigationBars.getBottom(density)
    val panel = remember(scope, view, windowInfo) {
        // Compose's own controller does nothing while the message, a web page, has the focus.
        val hide = { view.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0); Unit }
        TemplatesPanelState(scope, hide, { windowInfo.isWindowFocused }, { ime.getBottom(density) }, { target.getBottom(density) })
    }
    // As tall as the keyboard, once it has been up; the message keeps some room all the same.
    fun fitted(height: Int) = minOf(height, (window.height * MOST_OF_WINDOW).toInt())
    LaunchedEffect(window, navigation, panel) {
        panel.height = fitted(keyboardHeights[window.width] ?: (with(density) { USUAL_HEIGHT.roundToPx() } + navigation))
        snapshotFlow { target.getBottom(density).takeIf { it == ime.getBottom(density) } ?: 0 }.collect { height ->
            // A strip of suggestions over a keyboard of keys is not its height.
            if (height > with(density) { LEAST_HEIGHT.roundToPx() } && !panel.isTall) {
                keyboardHeights[window.width] = height
                if (!panel.isShown) panel.height = fitted(height)
            }
        }
    }
    // A tap in a field or the message brings the keyboard by itself: the panel gives way.
    LaunchedEffect(panel.isShown, panel.isTall, isCovered) {
        if (!panel.isShown || panel.isTall || isCovered) return@LaunchedEffect
        snapshotFlow { target.getBottom(density) > 0 }.dropWhile { it }.first { it }
        panel.giveWay {}
    }
    return panel
}

private val USUAL_HEIGHT = 288.dp
private val LEAST_HEIGHT = 160.dp
private const val MOST_OF_WINDOW = 0.6f

/** The room under the composer: the keyboard's, or the panel's in its place. */
@Composable
fun TemplatesPanelState.insets(): WindowInsets {
    val panel = this
    return WindowInsets.ime.union(WindowInsets.navigationBars).union(
        remember(panel) {
            object : WindowInsets {
                override fun getLeft(density: Density, layoutDirection: androidx.compose.ui.unit.LayoutDirection) = 0
                override fun getTop(density: Density) = 0
                override fun getRight(density: Density, layoutDirection: androidx.compose.ui.unit.LayoutDirection) = 0
                override fun getBottom(density: Density) = panel.room
            }
        },
    )
}

/**
 * The composer's templates (iOS: TemplatesPanel): the panel at the foot, in the keyboard's place,
 * and made tall by its search. A template tapped goes in the message ([onPick]); Save as template…
 * ([onSave]) is grey with nothing written ([canSave]), and says why when tapped.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.TemplatesPanel(
    panel: TemplatesPanelState,
    model: AppModel,
    templates: TemplatesState,
    canSave: Boolean,
    onPick: (MailTemplate) -> Unit,
    onSave: () -> Unit,
    onRename: (MailTemplate) -> Unit,
) {
    val density = LocalDensity.current
    // On a tablet the page has taken some of the room already: the panel is as much shorter, right under the bar.
    var taken by remember { mutableIntStateOf(0) }
    if (panel.room > 0) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onConsumedWindowInsetsChanged { taken = it.getBottom(density) }
                .height(with(density) { (panel.room - taken).coerceAtLeast(0).toDp() }),
        ) {
            Panel(
                panel, model, templates, canSave, onPick, onSave, onRename,
                // At its full height as it slides in.
                Modifier.fillMaxWidth().height(with(density) { (panel.height - taken).coerceAtLeast(0).toDp() }),
            )
        }
    }
    AnimatedVisibility(
        panel.isTall,
        enter = slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(200)),
    ) { TallPanel(panel, model, templates, canSave, onPick, onSave, onRename) }
    BackHandler(enabled = panel.isShown) { if (panel.isTall) panel.shorten() else panel.close() }
}

@Composable
private fun Panel(
    panel: TemplatesPanelState,
    model: AppModel,
    templates: TemplatesState,
    canSave: Boolean,
    onPick: (MailTemplate) -> Unit,
    onSave: () -> Unit,
    onRename: (MailTemplate) -> Unit,
    modifier: Modifier,
) {
    val colors = NimbraTheme.colors
    Column(modifier.background(colors.surfaceRaised).navigationBarsPadding()) {
        RowDivider()
        val hasSome = !templates.saved.isNullOrEmpty()
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 6.dp).heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.template_title),
                    style = NimbraTextStyle.Headline.style,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                if (hasSome) Text(stringResource(R.string.template_tap_to_add), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
            }
            if (hasSome) {
                val label = stringResource(R.string.template_search)
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            model.forgetDeletedTemplate()
                            panel.isTall = true
                        }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) { Icon(NimbraIcon.Search, size = 19.dp, tint = colors.textSecondary) }
            }
        }
        Rows(model, templates, "", onPick, onRename, Modifier.weight(1f))
        SaveRow(canSave, onSave)
    }
}

/** The panel over the whole composer, its search field with the focus. */
@Composable
private fun TallPanel(
    panel: TemplatesPanelState,
    model: AppModel,
    templates: TemplatesState,
    canSave: Boolean,
    onPick: (MailTemplate) -> Unit,
    onSave: () -> Unit,
    onRename: (MailTemplate) -> Unit,
) {
    val colors = NimbraTheme.colors
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val isTyping = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surfaceRaised)
            // The composer under it takes no tap.
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
    ) {
        SheetNavBar(stringResource(R.string.template_title), SheetLeading.Close, { panel.shorten() }, Modifier.padding(top = 12.dp))
        SearchField(
            value = query,
            onValueChange = {
                query = it
                model.forgetDeletedTemplate()
            },
            placeholder = stringResource(R.string.template_search),
            clearLabel = stringResource(R.string.search_clear),
            focusRequester = focus,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        )
        Rows(model, templates, query, onPick, onRename, Modifier.weight(1f))
        if (!isTyping) SaveRow(canSave, onSave)
    }
}

@Composable
private fun Rows(
    model: AppModel,
    templates: TemplatesState,
    query: String,
    onPick: (MailTemplate) -> Unit,
    onRename: (MailTemplate) -> Unit,
    modifier: Modifier,
) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        when {
            // Not read yet: nothing to say.
            templates.saved == null -> Unit
            templates.isEmpty -> item(key = "empty") { NoTemplates() }
            else -> templateRows(templates.entries(query), model, lines = 1, onPick = onPick, onRename = onRename)
        }
    }
}

/** Save as template…, at the panel's foot. */
@Composable
private fun SaveRow(isOn: Boolean, onSave: () -> Unit) {
    val colors = NimbraTheme.colors
    val tint = if (isOn) colors.accent else colors.textFaint
    Box {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onSave).heightIn(min = 52.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(NimbraIcon.FilePlus, tint = tint)
            Text(stringResource(R.string.template_save_as), style = NimbraTextStyle.BodyMedium.style, color = tint)
        }
        RowDivider(Modifier.align(Alignment.TopStart))
    }
}
