package io.github.filbeq.fuelup.ui.tutorial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.map.SketchColors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * A stand-in for the map under the tutorial's components: an invented town
 * drawn by the app in the map style's colours ([SketchColors]), no image, no
 * tiles, no real place. Each [page] looks at a different part of it. [content]
 * is centred on it.
 */
@Composable
fun DrawnMap(colors: SketchColors, page: Int, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .drawBehind { drawTown(colors, page) }
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * The invented town, in dp: a street grid turned by [GRID_ANGLE] with uneven
 * blocks of buildings, a river and two curved main roads. Fixed, so every
 * start draws the same town. Pages look at windows centred on [viewCentre].
 */
private object Town {
    const val WIDTH = 1400f
    const val HEIGHT = 1000f
    const val GRID_ANGLE = -17f
    val centre = Offset(WIDTH / 2, HEIGHT / 2)

    const val STREET = 7f
    const val AVENUE = 11f
    const val MAIN_ROAD = 13f
    const val CASING = 1.5f
    const val RIVER = 42f
    const val SIDEWALK = 3f
    const val BUILDING_GAP = 3f

    /** Grid streets in the turned frame: position and whether it's a wider avenue. */
    val streetsX: List<Pair<Float, Boolean>>
    val streetsY: List<Pair<Float, Boolean>>

    /** Buildings in the turned frame, clear of the river and the main roads. */
    val buildings: List<Rect> by lazy { allBuildings.filterNot(::onCurve) }
    private val allBuildings: List<Rect>

    init {
        val random = Random(19)
        fun streets(from: Float, to: Float): List<Pair<Float, Boolean>> = buildList {
            var at = from
            var index = 0
            while (at < to) {
                add(at to (index % 4 == 2))
                at += 58f + random.nextInt(60)
                index++
            }
        }
        // Wider than the town: the turned grid must still cover its corners.
        streetsX = streets(-450f, WIDTH + 450f)
        streetsY = streets(-450f, HEIGHT + 450f)
        allBuildings = buildList {
            for (i in 0 until streetsX.size - 1) {
                for (j in 0 until streetsY.size - 1) {
                    val (x0, wideX0) = streetsX[i]
                    val (x1, wideX1) = streetsX[i + 1]
                    val (y0, wideY0) = streetsY[j]
                    val (y1, wideY1) = streetsY[j + 1]
                    val left = x0 + halfStreet(wideX0) + SIDEWALK
                    val right = x1 - halfStreet(wideX1) - SIDEWALK
                    val top = y0 + halfStreet(wideY0) + SIDEWALK
                    val bottom = y1 - halfStreet(wideY1) - SIDEWALK
                    // Now and then a square with nothing built on it.
                    if (random.nextInt(9) == 0) continue
                    addBlock(Rect(left, top, right, bottom), random)
                }
            }
        }
    }

    private fun halfStreet(wide: Boolean) = (if (wide) AVENUE else STREET) / 2 + CASING

    /** Fills a block with a few buildings of uneven sizes, some set back from the street. */
    private fun MutableList<Rect>.addBlock(block: Rect, random: Random) {
        val columns = (block.width / 34f).toInt().coerceIn(1, 4)
        val rows = (block.height / 40f).toInt().coerceIn(1, 3)
        // Uneven column widths and row heights.
        val xs = cuts(block.left, block.right, columns, random)
        val ys = cuts(block.top, block.bottom, rows, random)
        for (c in 0 until columns) {
            for (r in 0 until rows) {
                // Courtyards: inner cells of big blocks stay empty.
                if (columns > 2 && rows > 2 && c in 1 until columns - 1 && r in 1 until rows - 1) continue
                val inset = if (random.nextInt(4) == 0) 4f else 0f
                val cell = Rect(
                    xs[c] + (if (c > 0) BUILDING_GAP / 2 else 0f) + inset,
                    ys[r] + (if (r > 0) BUILDING_GAP / 2 else 0f) + inset,
                    xs[c + 1] - (if (c < columns - 1) BUILDING_GAP / 2 else 0f) - inset,
                    ys[r + 1] - (if (r < rows - 1) BUILDING_GAP / 2 else 0f) - inset,
                )
                if (cell.width > 6f && cell.height > 6f) add(cell)
            }
        }
    }

    private fun cuts(from: Float, to: Float, parts: Int, random: Random): FloatArray {
        val weights = FloatArray(parts) { 0.7f + random.nextFloat() * 0.6f }
        val total = weights.sum()
        val result = FloatArray(parts + 1)
        result[0] = from
        for (k in 0 until parts) result[k + 1] = result[k] + (to - from) * weights[k] / total
        return result
    }

    /** The river, west to east, in town coordinates: cubic curves, 4 points each. */
    private val riverCurves = listOf(
        listOf(Offset(-100f, 640f), Offset(300f, 470f), Offset(620f, 930f), Offset(1000f, 720f)),
        listOf(Offset(1000f, 720f), Offset(1200f, 610f), Offset(1320f, 520f), Offset(1500f, 560f)),
    )

    /** Two main roads that ignore the grid, as old roads into a town do. */
    private val roadCurves = listOf(
        listOf(Offset(-100f, 210f), Offset(380f, 330f), Offset(820f, 90f), Offset(1500f, 400f)),
        listOf(Offset(470f, -100f), Offset(400f, 380f), Offset(820f, 620f), Offset(700f, 1100f)),
    )

    fun river(): Path = path(riverCurves)
    fun mainRoads(): List<Path> = roadCurves.map { path(listOf(it)) }

    private fun path(curves: List<List<Offset>>) = Path().apply {
        moveTo(curves[0][0].x, curves[0][0].y)
        curves.forEach { (_, a, b, c) -> cubicTo(a.x, a.y, b.x, b.y, c.x, c.y) }
    }

    /** Points along a curve, to keep buildings off it. */
    private fun samples(curve: List<Offset>): List<Offset> = (0..60).map { k ->
        val t = k / 60f
        val u = 1 - t
        curve[0] * (u * u * u) + curve[1] * (3 * u * u * t) + curve[2] * (3 * u * t * t) + curve[3] * (t * t * t)
    }

    private val riverPoints by lazy { riverCurves.flatMap(::samples) }
    private val roadPoints by lazy { roadCurves.flatMap(::samples) }

    /** Whether a building (in the turned frame) would sit on the river or a main road. */
    private fun onCurve(building: Rect): Boolean {
        val middle = turned(building.center.x, building.center.y)
        val radius = building.size.maxDimension / 2
        return riverPoints.any { (it - middle).getDistance() < radius + RIVER / 2 + SIDEWALK } ||
            roadPoints.any { (it - middle).getDistance() < radius + MAIN_ROAD / 2 + SIDEWALK }
    }

    /** Where page [page] looks: a different part of the town each time. */
    fun viewCentre(page: Int): Offset = Offset(400f + page * 110f, 400f + (page % 3) * 70f)

    /** A point of the turned grid, in town coordinates (for the street ends). */
    fun turned(x: Float, y: Float): Offset {
        val angle = Math.toRadians(GRID_ANGLE.toDouble())
        val dx = x - centre.x
        val dy = y - centre.y
        return Offset(
            (centre.x + dx * cos(angle) - dy * sin(angle)).toFloat(),
            (centre.y + dx * sin(angle) + dy * cos(angle)).toFloat(),
        )
    }
}

/** A little zoomed out, so it reads as a town rather than a few blocks. */
private const val SCALE = 0.8f

private fun DrawScope.drawTown(colors: SketchColors, page: Int) {
    drawRect(Color(colors.background))
    val view = Town.viewCentre(page)
    val dp = density
    val centre = center
    withTransform({
        translate(centre.x, centre.y)
        scale(dp * SCALE, dp * SCALE, pivot = Offset.Zero)
        translate(-view.x, -view.y)
    }) {
        val block = Color(colors.block)
        rotate(Town.GRID_ANGLE, pivot = Town.centre) {
            Town.buildings.forEach {
                drawRoundRect(block, topLeft = it.topLeft, size = it.size, cornerRadius = CornerRadius(2f))
            }
        }
        // Under the streets: they cross it on bridges.
        drawPath(Town.river(), Color(colors.water), style = Stroke(width = Town.RIVER, cap = StrokeCap.Round))
        val casing = Color(colors.streetCasing)
        val street = Color(colors.street)
        drawGrid(casing, extra = Town.CASING * 2)
        drawGrid(street, extra = 0f)
        Town.mainRoads().forEach { drawPath(it, casing, style = Stroke(width = Town.MAIN_ROAD + Town.CASING * 2, cap = StrokeCap.Round)) }
        Town.mainRoads().forEach { drawPath(it, street, style = Stroke(width = Town.MAIN_ROAD, cap = StrokeCap.Round)) }
    }
}

private fun DrawScope.drawGrid(color: Color, extra: Float) {
    val first = -450f
    val lastX = Town.WIDTH + 450f
    val lastY = Town.HEIGHT + 450f
    Town.streetsX.forEach { (x, wide) ->
        drawLine(color, Town.turned(x, first), Town.turned(x, lastY), (if (wide) Town.AVENUE else Town.STREET) + extra)
    }
    Town.streetsY.forEach { (y, wide) ->
        drawLine(color, Town.turned(first, y), Town.turned(lastX, y), (if (wide) Town.AVENUE else Town.STREET) + extra)
    }
}
