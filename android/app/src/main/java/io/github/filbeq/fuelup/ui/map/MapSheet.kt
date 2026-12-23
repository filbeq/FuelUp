package io.github.filbeq.fuelup.ui.map

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

    /**
     * The stops for the heights now measured: the sheet stays at its own,
     * wherever that now is. A list that was [minimised] rests on its header,
     * also when it comes back after a station.
     */
    internal fun place(positions: Map<SheetStop, Float>, minimised: Boolean) {
        val anchors = DraggableAnchors { positions.forEach { (stop, y) -> stop at y } }
        if (anchors == drag.anchors) return
        target = when {
            target == SheetStop.Hidden -> SheetStop.Hidden
            target == SheetStop.Expanded && SheetStop.Expanded in positions -> SheetStop.Expanded
            minimised && SheetStop.Header in positions -> SheetStop.Header
            else -> SheetStop.Collapsed
        }
        drag.updateAnchors(anchors, target)
    }

    /** Slides to [stop]; interrupted (by an exception) if the user or another move takes over. */
    suspend fun moveTo(stop: SheetStop, velocity: Float = 0f, spec: AnimationSpec<Float> = if (stop == SheetStop.Expanded) SLIDE else QUICK) {
        // Nothing listed: the header is all there is.
        target = if (stop == SheetStop.Header && stop !in positions) SheetStop.Collapsed else stop
        var speed = velocity
        do {
            // Run again from where it is if the heights change on the way.
            drag.anchoredDrag { anchors ->
                val to = anchors.positionOf(target)
                if (to.isNaN() || offset().isNaN()) return@anchoredDrag
                animating = true
                try {
                    val up = to < offset()
                    if (abs(to - offset()) > ARRIVED_PX) {
                        AnimationState(offset(), speed).animateTo(to, spec) {
                            speed = velocity
                            // Never past the ends: no gap under the sheet.
                            dragTo(value.coerceIn(anchors.minPosition(), anchors.maxPosition()), velocity)
                            // There, or past it: the rest of the spring can't be seen, but while
                            // the sheet moves a touch is the sheet's, not the list's (issue #40).
                            if (abs(value - to) <= ARRIVED_PX || (value < to) == up) cancelAnimation()
                        }
                    }
                    dragTo(to)
                } finally {
                    animating = false
                }
            }
            // Heights that change just as the move ends are noticed by neither
            // the move nor [place]: after a rotation the sheet stayed off screen.
        } while (abs(drag.anchors.positionOf(target) - offset()) > ARRIVED_PX)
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

        /** This close to its stop, the sheet is there. */
        const val ARRIVED_PX = 0.5f
    }

    internal suspend fun release(stop: SheetStop, velocity: Float) = moveTo(stop, velocity, SLIDE)
}

/**
 * The bottom sheet over the map, which stays usable. Material's own
 * (`BottomSheetScaffold`) has no room for more stops than closed, collapsed and
 * expanded (issue #26); this one looks and moves the same.
 *
 * Fills its parent's width; [collapsedPx] is its visible height when collapsed,
 * handle included. A [list] settles by its own rule ([SheetSettle.list]) and can
 * also rest on its header, [headerPx] tall (null = no such stop now);
 * [minimised] tells that it does, and [onMinimised] that the user moved it
 * there or away. [onClosed]: the user closed it (dragged it away, or the
 * handle's action), once it's gone; not called when the app hides it.
 */
@Composable
fun MapSheet(
    state: MapSheetState,
    collapsedPx: Int,
    list: Boolean,
    headerPx: Int?,
    minimised: Boolean,
    onMinimised: (Boolean) -> Unit,
    onClosed: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnClosed by rememberUpdatedState(onClosed)
    // Where the finger is on the map; not state, only read when it lets go.
    val finger = remember { FloatArray(1) }
    val release: (Float) -> Unit = { velocity ->
        val step = with(density) { SheetSettle.STEP_DP.dp.toPx() }
        val swipe = with(density) { SheetSettle.SWIPE_DP_PER_SECOND.dp.toPx() }
        val stop = if (list) {
            SheetSettle.list(state.positions, state.target, state.top, velocity, finger[0], step, swipe)
        } else {
            SheetSettle.station(state.positions, state.settled, state.top, velocity, step, swipe)
        }
        if (list && stop != SheetStop.Hidden) onMinimised(stop == SheetStop.Header)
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
                    if (headerPx != null && headerPx < collapsedPx) put(SheetStop.Header, (height - headerPx).toFloat())
                    if (sheet.height != collapsedPx) put(SheetStop.Expanded, (height - sheet.height).toFloat())
                }
                Snapshot.withoutReadObservation { state.place(positions, minimised) }
                layout(sheet.width, height) { sheet.place(0, state.top.roundToInt()) }
            }
            .pointerInput(state) {
                awaitPointerEventScope {
                    // Only watched (first pass, nothing consumed).
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull()?.let { finger[0] = state.top + it.position.y }
                }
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
                list,
                onMove = { stop ->
                    if (list) onMinimised(stop == SheetStop.Header)
                    scope.launch { state.moveTo(stop) }
                },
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
private fun SheetHandle(state: MapSheetState, list: Boolean, onMove: (SheetStop) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.sheet_handle)
    val expandLabel = stringResource(R.string.action_sheet_expand)
    val collapseLabel = stringResource(R.string.action_sheet_collapse)
    val closeLabel = stringResource(R.string.action_close)
    val stop = state.settled
    val expanded = stop == SheetStop.Expanded
    // One stop up and one down, of those there are now.
    val stops = SheetStop.entries.filter { it != SheetStop.Hidden && it in state.positions }
    val up = stops.firstOrNull { it > stop }
    val down = stops.lastOrNull { it < stop }
    val where = when {
        !list -> null
        stop == SheetStop.Header -> stringResource(R.string.sheet_at_header)
        stop == SheetStop.Collapsed -> stringResource(R.string.sheet_at_first)
        else -> stringResource(R.string.sheet_at_all)
    }
    Box(
        modifier
            .onSizeChanged { state.handlePx = it.height }
            .clickable(onClickLabel = if (expanded) closeLabel else expandLabel) { if (expanded) onClose() else up?.let(onMove) }
            .semantics(mergeDescendants = true) {
                contentDescription = label
                where?.let { stateDescription = it }
                up?.let { expand(expandLabel) { onMove(it); true } }
                down?.let { collapse(collapseLabel) { onMove(it); true } }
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
 *
 * [onRelease] once per gesture: Compose calls [onPostFling] also after an
 * [onPreFling] that took the whole speed, and a second release, at speed 0,
 * sent a sheet flicked open back down (issue #33).
 */
internal class SheetScroll(private val state: MapSheetState, private val onRelease: (velocity: Float) -> Unit) : NestedScrollConnection {
    /** This gesture's release is done; set afresh by each [onPreFling], as a new touch can come before [onPostFling]. */
    private var released = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0 && source == NestedScrollSource.UserInput) Offset(0f, state.moveBy(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput) Offset(0f, state.moveBy(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        // Let go on the way up: the sheet settles, the list doesn't fling.
        released = available.y < 0 && state.top > state.positions.values.min()
        if (!released) return Velocity.Zero
        onRelease(available.y)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (!released) onRelease(available.y)
        return available
    }
}
