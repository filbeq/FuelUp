package io.github.filbeq.fuelup.ui.map

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DragScope
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where a [MapSheet] is and where it goes. */
@Stable
class MapSheetState(initial: SheetStop) {
    private val drag = AnchoredDraggableState(initial)

    /** The stop the sheet last came to rest at. */
    val settled: SheetStop get() = drag.settledValue

    /** Where it is going, or rests. */
    var target by mutableStateOf(initial)
        private set

    var animating by mutableStateOf(false)
        private set

    /** The sheet's top edge, from the top of the map; NaN before the first layout. Changes on every frame of a move. */
    val top: Float get() = drag.offset

    /** Height of the drag handle, measured. */
    var handlePx by mutableIntStateOf(0)
        internal set

    internal val positions: Map<SheetStop, Float>
        get() = SheetStop.entries.filter(drag.anchors::hasPositionFor).associateWith(drag.anchors::positionOf)

    /** The stops for the heights now measured: the sheet stays at its own, wherever that now is. */
    internal fun place(positions: Map<SheetStop, Float>) {
        val stop = if (target in positions) target else SheetStop.Collapsed
        drag.updateAnchors(DraggableAnchors { positions.forEach { (stop, y) -> stop at y } }, stop)
    }

    /** Slides to [stop]; interrupted (by an exception) if the user or another move takes over. */
    suspend fun moveTo(stop: SheetStop, velocity: Float = 0f, spec: AnimationSpec<Float> = if (stop == SheetStop.Expanded) SLIDE else QUICK) {
        target = stop
        var speed = velocity
        fun to(anchors: DraggableAnchors<SheetStop>) = anchors.positionOf(if (anchors.hasPositionFor(stop)) stop else SheetStop.Collapsed)
        do {
            // Run again from where it is if the heights change on the way.
            drag.anchoredDrag { anchors ->
                val to = to(anchors)
                if (to.isNaN() || offset().isNaN()) return@anchoredDrag
                animating = true
                try {
                    animate(offset(), to, speed, spec) { y, v ->
                        speed = v
                        // Never past the ends: no gap under the sheet.
                        dragTo(y.coerceIn(anchors.minPosition(), anchors.maxPosition()), v)
                    }
                } finally {
                    animating = false
                }
            }
            // Heights that change just as the move ends are noticed by neither
            // the move nor [place], and would leave the sheet off its stop.
        } while (abs(to(drag.anchors) - offset()) > 0.5f)
    }

    private fun offset() = drag.offset

    /** Moves by [delta] at once, within the stops; returns how much it moved. */
    internal fun moveBy(delta: Float): Float = if (top.isNaN()) 0f else drag.dispatchRawDelta(delta)

    /** For the drag modifier: a drag stops an animation, and holds the sheet. */
    internal val draggable = object : DraggableState {
        override suspend fun drag(dragPriority: MutatePriority, block: suspend DragScope.() -> Unit) = drag.anchoredDrag(dragPriority) {
            block(object : DragScope {
                override fun dragBy(pixels: Float) {
                    moveBy(pixels)
                }
            })
        }

        override fun dispatchRawDelta(delta: Float) {
            moveBy(delta)
        }
    }

    private companion object {
        // Material's speeds for its sheet, without its slight overshoot.
        val SLIDE = spring<Float>(stiffness = 700f, dampingRatio = Spring.DampingRatioNoBouncy)
        val QUICK = spring<Float>(stiffness = 3800f, dampingRatio = Spring.DampingRatioNoBouncy)
    }

    internal suspend fun release(stop: SheetStop, velocity: Float) = moveTo(stop, velocity, SLIDE)
}

/**
 * The bottom sheet over the map, which stays usable. Material's own
 * (`BottomSheetScaffold`) has no room for more stops than closed, collapsed and
 * expanded (issue #26); this one looks and moves the same.
 *
 * Fills its parent's width; [collapsedPx] is its visible height when collapsed,
 * handle included. [onClosed]: the user closed it (dragged it away, or the
 * handle's action), once it's gone; not called when the app hides it.
 */
@Composable
fun MapSheet(state: MapSheetState, collapsedPx: Int, onClosed: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnClosed by rememberUpdatedState(onClosed)
    val release: (Float) -> Unit = { velocity ->
        val stop = with(density) {
            SheetSettle.station(
                state.positions, state.settled, state.top, velocity, SheetSettle.STEP_DP.dp.toPx(), SheetSettle.SWIPE_DP_PER_SECOND.dp.toPx(),
            )
        }
        scope.launch {
            state.release(stop, velocity)
            // Reached only if nothing opened the sheet again on the way.
            if (stop == SheetStop.Hidden) currentOnClosed()
        }
    }
    val currentRelease by rememberUpdatedState(release)
    val nestedScroll = remember(state) { SheetScroll(state) { currentRelease(it) } }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val height = constraints.maxHeight
                val sheet = measurable.measure(constraints.copy(minHeight = collapsedPx.coerceIn(0, height)))
                val positions = buildMap {
                    put(SheetStop.Hidden, height.toFloat())
                    put(SheetStop.Collapsed, (height - collapsedPx).toFloat())
                    if (sheet.height != collapsedPx) put(SheetStop.Expanded, (height - sheet.height).toFloat())
                }
                Snapshot.withoutReadObservation { state.place(positions) }
                layout(sheet.width, height) { sheet.place(0, state.top.roundToInt()) }
            }
            .nestedScroll(nestedScroll)
            .draggable(
                state.draggable,
                Orientation.Vertical,
                startDragImmediately = state.animating,
                onDragStopped = { velocity -> release(velocity) },
            ),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = floatingSurfaceColor(),
        // A shadow like the side panel's, so the sheet floats like the other controls.
        shadowElevation = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            SheetHandle(
                state,
                onMove = { scope.launch { state.moveTo(it) } },
                onClose = {
                    scope.launch {
                        state.moveTo(SheetStop.Hidden)
                        currentOnClosed()
                    }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            content()
        }
    }
}

/** The bar at the top of the sheet; for TalkBack, the button that moves it. */
@Composable
private fun SheetHandle(state: MapSheetState, onMove: (SheetStop) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.sheet_handle)
    val expandLabel = stringResource(R.string.action_sheet_expand)
    val collapseLabel = stringResource(R.string.action_sheet_collapse)
    val closeLabel = stringResource(R.string.action_close)
    val expanded = state.settled == SheetStop.Expanded
    val canExpand = !expanded && SheetStop.Expanded in state.positions
    Box(
        modifier
            .onSizeChanged { state.handlePx = it.height }
            .clickable(onClickLabel = if (expanded) closeLabel else expandLabel) { if (expanded) onClose() else onMove(SheetStop.Expanded) }
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (canExpand) expand(expandLabel) { onMove(SheetStop.Expanded); true }
                if (expanded) collapse(collapseLabel) { onMove(SheetStop.Collapsed); true }
                dismiss(closeLabel) { onClose(); true }
            }
            .padding(vertical = 22.dp),
    ) {
        Box(Modifier.size(width = 32.dp, height = 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.shapes.extraLarge))
    }
}

/**
 * Drags that start on a scrolling list inside the sheet, as in Material's sheet:
 * up, the sheet opens before the list scrolls; down, the list scrolls to its
 * top before the sheet moves. Flings of the list don't move the sheet.
 */
private class SheetScroll(private val state: MapSheetState, private val onRelease: (velocity: Float) -> Unit) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0 && source == NestedScrollSource.UserInput) Offset(0f, state.moveBy(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput) Offset(0f, state.moveBy(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        // Let go on the way up: the sheet settles, the list doesn't fling.
        if (available.y >= 0 || state.top <= state.positions.values.min()) return Velocity.Zero
        onRelease(available.y)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        onRelease(available.y)
        return available
    }
}
