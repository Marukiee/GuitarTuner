package nl.markmaaktmedia.guitartuner.ui.components

import android.view.HapticFeedbackConstants
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nl.markmaaktmedia.guitartuner.R
import nl.markmaaktmedia.guitartuner.domain.model.Instrument
import nl.markmaaktmedia.guitartuner.domain.model.Tuning
import nl.markmaaktmedia.guitartuner.ui.theme.CardSquircle
import nl.markmaaktmedia.guitartuner.ui.theme.GroupedSpacing
import nl.markmaaktmedia.guitartuner.ui.theme.TunerIcons
import nl.markmaaktmedia.guitartuner.ui.theme.TunerMotion
import nl.markmaaktmedia.guitartuner.ui.theme.groupedShape

/**
 * Instrument and tuning, in one panel that unfolds from the bar you tapped.
 *
 * They belong together because picking one nearly always means checking the other: the
 * player who switches to a bass is the same player who wants to know whether it is still
 * in drop D. Splitting them across two screens turns one decision into two navigations.
 *
 * The panel starts as exactly the bar, in the bar's colour and with its corners, grows from there
 * until it is the whole screen, and folds back into it. So bar and panel are one thing, not a block
 * that appears next to a button. A list that gets longer because another instrument has more tunings
 * opens up instead of jumping. The back gesture takes the fold along under the thumb, as the player
 * of PixelPlayer does, so the panel is already on its way into the bar before you let go, and
 * letting go finishes that same movement. Full screen there is nothing beside it to tap, so it has
 * the back button of every other page.
 *
 * It is drawn over the tuner and not in a window of its own, so that it can start on the very pixels
 * of the bar.
 */
@Composable
fun InstrumentSheet(
    instrument: Instrument,
    tuning: Tuning,
    onInstrument: (Instrument) -> Unit,
    onTuning: (Tuning) -> Unit,
    onDismiss: () -> Unit,
    /**
     * Where the bar it comes out of is, on the screen this covers, with the radius of its round end
     * and of its cut end. It follows the bar, which an arriving update card pushes down.
     */
    bar: Rect?,
    barOuter: Dp,
    barInner: Dp,
    /** 0 is the bar itself, 1 the whole panel. The caller owns it, to hide the bar meanwhile. */
    open: Animatable<Float, AnimationVector1D>,
    /** The row of instruments. The caller keeps it, so it is where you left it the next time. */
    row: LazyListState,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    var closing by remember { mutableStateOf(false) }

    // Only on opening, while the panel is still the bar: if the chosen card is out of sight, bring it
    // one card in from the edge. After that only the thumb moves the row, never a tap.
    LaunchedEffect(Unit) {
        val index = Instrument.entries.indexOf(instrument)
        val layout = snapshotFlow { row.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
        val card = layout.visibleItemsInfo.firstOrNull { it.index == index }
        val inSight = card != null &&
            min(card.offset + card.size, layout.viewportEndOffset) - max(card.offset, layout.viewportStartOffset) > card.size / 2
        if (!inSight) row.scrollToItem((index - 1).coerceAtLeast(0))
    }

    LaunchedEffect(bar != null) {
        if (bar != null && !closing) {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            open.animateTo(1f, tween(OpenMillis, easing = TunerMotion.Emphasised))
        }
    }
    val fold: (Easing) -> Unit = { easing ->
        if (!closing) {
            closing = true
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            scope.launch {
                open.animateTo(0f, tween(CloseMillis, easing = easing))
                onDismiss()
            }
        }
    }
    val close: () -> Unit = { fold(FastOutSlowInEasing) }

    PredictiveBackHandler { events ->
        // Where the panel was when the thumb arrived: it may still have been unfolding.
        var from: Float? = null
        try {
            events.collect { event ->
                if (!closing) {
                    val start = from ?: open.value.also { from = it }
                    open.snapTo(start * (1f - BackReach * event.progress))
                }
            }
            // After a drag the panel is already moving, so it carries on instead of starting over.
            fold(if (from != null) CarryOn else FastOutSlowInEasing)
        } catch (cancelled: CancellationException) {
            if (!closing) scope.launch { open.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = Dim * open.value) }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
        )

        // The panel covers the very screen the bar was measured on, so the bar needs no moving.
        val anchor = bar ?: return@Box
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val shapeAt: (Float) -> Shape = { k -> unfolding(anchor, barOuter, barInner, rtl, k) }
        val label = stringResource(R.string.instrument_and_tuning)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val k = open.value
                    alpha = (k / HandOver).coerceIn(0f, 1f)
                    shape = shapeAt(k)
                    clip = true
                }
                .drawWithContent {
                    drawContent()
                    val k = open.value
                    // It starts in the bar's colour and passes into its own.
                    val tint = (1f - k / 0.55f).coerceIn(0f, 1f)
                    if (tint > 0f) drawRect(scheme.surfaceContainerHigh, alpha = tint)
                    // An edge while it floats, none once it is the screen. Twice the width: the
                    // outer half is clipped away.
                    val edge = 0.55f * k * floating(k)
                    if (edge > 0f) {
                        drawOutline(
                            outline = shapeAt(k).createOutline(size, layoutDirection, this),
                            color = scheme.outlineVariant.copy(alpha = edge),
                            style = Stroke(2.dp.toPx()),
                        )
                    }
                }
                .background(scheme.background)
                // A tap on the panel is not a tap on what is behind it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .semantics {
                    paneTitle = label
                    dismiss {
                        close()
                        true
                    }
                },
        ) {
            // Scrolls as a whole, back button and all, like every other page.
            Column(
                modifier = Modifier
                    .graphicsLayer { alpha = ((open.value - 0.1f) / 0.6f).coerceIn(0f, 1f) }
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp),
            ) {
                // The back row of PageFrame, so the button sits where it does on every page.
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    TunerIconButton(TunerIcons.Back, stringResource(R.string.action_back), close)
                }
                Spacer(Modifier.height(8.dp))
                SheetHeading(stringResource(R.string.sheet_instrument))
                LazyRow(
                    state = row,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(Instrument.entries, key = { it.name }) { entry ->
                        InstrumentCard(
                            instrument = entry,
                            selected = entry == instrument,
                            onClick = { onInstrument(entry) },
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
                SheetHeading(stringResource(R.string.sheet_tuning))
                // Another instrument has other tunings. The rows stay where they are and only
                // what they say changes, while the list opens or closes at its end: no two lists
                // over each other.
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp).animateContentSize(TunerMotion.sizeSpring()),
                    verticalArrangement = Arrangement.spacedBy(GroupedSpacing),
                ) {
                    instrument.tunings.forEachIndexed { index, entry ->
                        TuningRow(
                            tuning = entry,
                            selected = entry.id == tuning.id,
                            shape = groupedShape(index, instrument.tunings.size),
                            onClick = { onTuning(entry) },
                        )
                    }
                }

                AnimatedVisibility(tuning.isReentrant, enter = TunerMotion.unfold(), exit = TunerMotion.fold()) {
                    Text(
                        text = stringResource(R.string.reentrant_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/**
 * The panel's outline [k] of the way open: at 0 exactly the bar, which sits at [bar] and has one
 * round end and one cut end, at 1 the whole screen with square corners. Anywhere between the two it
 * has round corners all round.
 *
 * It is at its full width before the back gesture's reach ends, so under the thumb only the bottom
 * moves and nothing is cut off at the sides.
 */
private fun unfolding(bar: Rect, outer: Dp, inner: Dp, rtl: Boolean, k: Float): Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        fun corner(from: Dp) = CornerRadius(with(density) { lerp(from, PanelCorner, k).toPx() } * floating(k))
        val left = corner(if (rtl) inner else outer)
        val right = corner(if (rtl) outer else inner)
        return Outline.Rounded(
            RoundRect(
                rect = (k / (1f - BackReach)).coerceAtMost(1f).let { across ->
                    Rect(
                        left = bar.left * (1f - across),
                        top = bar.top * (1f - k),
                        right = bar.right + (size.width - bar.right) * across,
                        bottom = bar.bottom + (size.height - bar.bottom) * k,
                    )
                },
                topLeft = left,
                topRight = right,
                bottomRight = right,
                bottomLeft = left,
            ),
        )
    }
}

/** The corners of the panel while it is on its way. */
private val PanelCorner = 28.dp

/** 1 while the panel floats over the tuner, falling to 0 over the last bit, where it is the screen. */
private fun floating(k: Float): Float = ((1f - k) / 0.15f).coerceIn(0f, 1f)

/** How dark the page behind gets. */
private const val Dim = 0.32f

/** The share of the way in which the panel takes over from the bar. */
internal const val HandOver = 0.3f

private const val OpenMillis = 240
private const val CloseMillis = 320

/** How much of the way back a back gesture takes the panel when pulled all the way. */
private const val BackReach = 0.45f

/** Leaves at the pace the thumb had, and only slows down, so letting go does not show. */
private val CarryOn = CubicBezierEasing(0.3f, 0.3f, 0.4f, 1f)

@Composable
private fun SheetHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, bottom = 10.dp),
    )
}

@Composable
private fun InstrumentCard(
    instrument: Instrument,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // The chosen card fills with the strong colour, and the symbol takes the colour of the name.
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.surfaceContainerHigh,
        animationSpec = TunerMotion.colourSpec(),
        label = "instrumentCard",
    )
    // Not faded along: halfway both ends meet in the middle and the symbol would sink into the card.
    // It takes whichever of the two reads best on the fill as it is right now.
    val content = if (contrast(scheme.onPrimary, container) > contrast(scheme.onSurface, container)) {
        scheme.onPrimary
    } else {
        scheme.onSurface
    }

    Column(
        modifier = Modifier
            .width(112.dp)
            .clip(CardSquircle)
            .background(container)
            .bouncyClickable(onClickLabel = stringResource(instrument.nameRes), onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InstrumentIcon(
            instrument = instrument,
            tint = content,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = stringResource(instrument.shortNameRes),
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How far apart two colours are in brightness, 1 for not at all. */
private fun contrast(a: Color, b: Color): Float {
    val one = a.luminance() + 0.05f
    val other = b.luminance() + 0.05f
    return if (one > other) one / other else other / one
}

@Composable
private fun TuningRow(
    tuning: Tuning,
    selected: Boolean,
    shape: androidx.compose.foundation.shape.RoundedCornerShape,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        animationSpec = TunerMotion.colourSpec(),
        label = "tuningRow",
    )
    val content = if (selected) scheme.onSecondaryContainer else scheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .bouncyClickable(onClickLabel = stringResource(tuning.nameRes), onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(tuning.nameRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = content,
            )
            Text(
                text = tuning.notation,
                style = MaterialTheme.typography.bodySmall,
                color = content.copy(alpha = 0.72f),
            )
        }
        if (selected) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Icon(
                    painter = TunerIcons.Check,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
