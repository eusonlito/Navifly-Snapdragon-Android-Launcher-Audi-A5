package com.lito.a5launcher.ui.home

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lito.a5launcher.R
import com.lito.a5launcher.ui.components.DialType
import com.lito.a5launcher.ui.components.FooterBlockItem
import com.lito.a5launcher.ui.components.MapViewportSpec
import com.lito.a5launcher.ui.components.SPEED_DIAL_MAX_KMH
import com.lito.a5launcher.ui.components.formatDialValue
import com.lito.a5launcher.ui.components.fuelFraction
import com.lito.a5launcher.ui.components.fuelSegmentTone
import com.lito.a5launcher.ui.components.fuelSegments
import com.lito.a5launcher.ui.components.oemStartupPresentation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

/** Shares of the screen width taken by the command rail, the dials and the values. */
private const val RS_RAIL_WIDTH = .05f
private const val RS_POD_WIDTH = .198f
private const val RS_VALUES_WIDTH = .19f

private val RsRed = Color(0xFFE21A2C)
private val RsRedBright = Color(0xFFFF2B3E)
private val RsRedDim = Color(0xFFD64552)
private val RsIce = Color(0xFFD9EDFF)
private val RsTitaniumMid = Color(0xFF7B8794)
private val RsUnitSilver = Color(0xFF9EA9B6)
private val RsScaleSilver = Color(0xFFB5C0CC)

// Instrument column. Heights and lengths are fractions of the screen height.
private const val RS_SPEED_Y = .285f
private const val RS_GEAR_Y = .497f
private const val RS_RPM_Y = .779f
// `illustration_rs_ring`: radius of its ring and half the side of the whole image.
private const val RS_RING_RADIUS = .1397f
private const val RS_RING_ART = .1693f
// Gear row: a cell for neutral and for each gear, and `illustration_rs_gear`, the red circle
// that marks the engaged one. Side of that square image; its circle is 73 % of it.
private const val RS_GEAR_PITCH = .067f
private const val RS_GEAR_MARK = .0915f
private const val RS_GEAR_IDLE_ALPHA = .36f
private const val RS_GEAR_SLIDE_MS = 160

// Dials. Angles in degrees, clockwise from three o'clock: both scales run over the top.
private const val RS_DIAL_START = -210f
private const val RS_DIAL_SWEEP = 240f
private const val RS_DIAL_TICKS = 60
private const val RS_DIAL_MAJOR = 10
// From the ring to the contour of the scale.
private const val RS_DIAL_GAP = .034f
private const val RS_DIAL_BAR = .009f
private const val RS_DIAL_MAJOR_REACH = .017f
// Depth of the light under the contour, and where it has already lost most of it (0 to 1).
private const val RS_DIAL_GLOW = .031f
private const val RS_DIAL_GLOW_KNEE = .42f
// Clearance between the contour and its figures.
private const val RS_DIAL_LABEL_GAP = .012f
private const val RS_DIAL_LABEL_SIZE = .027f

// Margin of the value column and of its rules, and thickness of those rules.
private val RsValuesPadding = 16.dp
private val RsRuleWidth = 1.25.dp

/** Characters of the date that fit the header at full size. */
private const val RS_DATE_FULL_SIZE_CHARS = 30f

/** Cells of the gear row. The first one also shows any other position, such as reverse. */
private val RsGearCells = listOf("N", "1", "2", "3", "4", "5", "6")
private val RsRpmLabels = List(7) { it.toString() }
private val RsSpeedLabels = List(7) { (it * SPEED_DIAL_MAX_KMH / 6).toString() }

private val RsBottomBlocks = setOf(FooterBlockItem.FUEL, FooterBlockItem.WITNESSES)
private val RsMapViewport = MapViewportSpec()

/**
 * Sport RS (Audi Virtual Cockpit Performance) layout on plain black, from left to right:
 *
 * - The command rail, vertical, as in Telemetry.
 * - The instruments: the speed dial above, the gear row and the RPM dial below. Both
 *   dials are a luminous ring with the reading inside and the scale over its top; the row
 *   shows neutral and the six gears dimmed, with a red circle on the engaged one.
 * - The map, from the top edge to the bottom one, with a rule on each side.
 * - The values: the clock, the outside temperature and the date as their header, the 6
 *   reorderable values, the segmented fuel bar and the 4 witnesses.
 */
@Composable
internal fun SportRsHomeLayout(
    state: HomeState,
    actions: HomeActions,
    slots: HomeSlots,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    BoxWithConstraints(modifier.fillMaxSize().background(tokens.background)) {
        val w = maxWidth
        val h = maxHeight
        Row(Modifier.fillMaxSize()) {
            HomeVerticalCommandRail(
                state,
                actions,
                w,
                Modifier
                    .width(w * RS_RAIL_WIDTH)
                    .fillMaxHeight()
                    .startupContentAlpha(state)
                    .rsSideRule(onRight = true)
                    .zIndex(3f),
            )
            SportRsInstruments(
                state,
                h,
                Modifier.width(w * RS_POD_WIDTH).fillMaxHeight().rsSideRule(onRight = true),
            )
            Box(Modifier.weight(1f).fillMaxHeight()) {
                slots.map(Modifier.fillMaxSize(), RsMapViewport)
                StartupMapCover(state)
                // Statistics replace only the map.
                slots.mapOverlay(this, PaddingValues())
            }
            SportRsValuePanel(
                state,
                actions,
                h,
                Modifier.width(w * RS_VALUES_WIDTH).fillMaxHeight().rsSideRule(onRight = false),
            )
        }
    }
}

/**
 * Speed dial, gear row and RPM dial on one axis. The rings and the circle of the engaged gear
 * are artwork; the scales and the readings are drawn on them.
 */
@Composable
private fun SportRsInstruments(state: HomeState, h: Dp, modifier: Modifier) {
    val ring = ImageBitmap.imageResource(R.drawable.illustration_rs_ring)
    val gearMark = ImageBitmap.imageResource(R.drawable.illustration_rs_gear)
    val speedFraction = animatedGaugeFraction(state.speed, SPEED_DIAL_MAX_KMH, rpm = false)
    val rpmFraction = animatedGaugeFraction(state.rpm, RPM_SCALE_MAX, rpm = true)
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }
    val glowPaint = remember { ComposePaint().apply { isAntiAlias = false } }
    val gear = state.gear.value
    val gearCell = RsGearCells.indexOf(gear).coerceAtLeast(0)
    val markCell = animateFloatAsState(gearCell.toFloat(), tween(RS_GEAR_SLIDE_MS), label = "rsGear")

    BoxWithConstraints(modifier) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val geometry = remember(widthPx, heightPx) { RsInstrumentGeometry(widthPx, heightPx, labelPaint) }

        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val startup = state.startupProgress.value
                val artAlpha = oemStartupPresentation(startup).dialOutlineAlpha
                if (artAlpha > 0f) {
                    drawArt(ring, geometry.speedRing, artAlpha)
                    drawArt(ring, geometry.rpmRing, artAlpha)
                    drawArt(gearMark, geometry.gearMark(markCell.value), artAlpha)
                }
                val dialAlpha = startup?.let { (it / .45f).coerceIn(0f, 1f) } ?: 1f
                if (dialAlpha > 0f) {
                    drawRsDial(geometry.speedDial, speedFraction.value, RsSpeedLabels, glowPaint, labelPaint, dialAlpha)
                    drawRsDial(geometry.rpmDial, rpmFraction.value, RsRpmLabels, glowPaint, labelPaint, dialAlpha)
                }
            },
        )

        RsZone(geometry.speedZone, Modifier.startupOutlineAlpha(state.startupProgress)) {
            SportRsBigReading(
                value = formatDialValue(state.speed.value, DialType.SPEED),
                unit = "km/h",
                valueSize = (h.value * .108f).sp,
                unitSize = (h.value * .029f).sp,
                highlightRed = false,
            )
        }
        RsZone(geometry.gearRow, Modifier.startupOutlineAlpha(state.startupProgress)) {
            SportRsGearRow(gear, gearCell, h)
        }
        val rpmValue = state.rpm.value
        RsZone(geometry.rpmZone, Modifier.startupOutlineAlpha(state.startupProgress)) {
            SportRsBigReading(
                value = rpmValue.toString(),
                unit = "rpm",
                valueSize = (h.value * .088f).sp,
                unitSize = (h.value * .029f).sp,
                highlightRed = rpmValue >= RPM_RED_ZONE_START,
            )
        }
    }
}

private const val RPM_RED_ZONE_START = 4500

/** Neutral and the six gears, dimmed, with the engaged one lit on the circle drawn behind it. */
@Composable
private fun SportRsGearRow(gear: String, selected: Int, h: Dp) {
    val selectedSize = (h.value * .056f).sp
    val idleSize = (h.value * .044f).sp
    Row(Modifier.fillMaxSize()) {
        RsGearCells.forEachIndexed { index, cell ->
            val engaged = index == selected
            val size = if (engaged) selectedSize else idleSize
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (engaged) gear else cell,
                    color = if (engaged) Color.White else RsScaleSilver.copy(alpha = RS_GEAR_IDLE_ALPHA),
                    fontSize = size,
                    lineHeight = size,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    style = TightTextStyle,
                    modifier = Modifier.capHeightBounds(size),
                )
            }
        }
    }
}

/** Places its centred content on a rectangle of the panel given in pixels. */
@Composable
private fun RsZone(zone: Rect, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val size = with(LocalDensity.current) { DpSize(zone.width.toDp(), zone.height.toDp()) }
    Box(
        modifier
            .absoluteOffset { IntOffset(zone.left.roundToInt(), zone.top.roundToInt()) }
            .size(size),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * Reading of a dial. The figure alone is centred on the ring, by its capitals; the unit hangs
 * under it without taking part in that centring.
 */
@Composable
private fun SportRsBigReading(
    value: String,
    unit: String,
    valueSize: TextUnit,
    unitSize: TextUnit,
    highlightRed: Boolean,
) {
    val unitOffset = with(LocalDensity.current) {
        (valueSize.toDp() + unitSize.toDp()) * CAP_HEIGHT_RATIO / 2f + 7.dp
    }
    Box(contentAlignment = Alignment.Center) {
        Text(
            text = value,
            color = if (highlightRed) RsRedBright else Color.White,
            fontSize = valueSize,
            lineHeight = valueSize,
            fontWeight = FontWeight.Black,
            fontFamily = LocalHomeTokens.current.numberFamily,
            maxLines = 1,
            style = TightTextStyle,
            modifier = Modifier.capHeightBounds(valueSize),
        )
        Text(
            text = unit,
            color = RsUnitSilver,
            fontSize = unitSize,
            lineHeight = unitSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            style = TightTextStyle,
            modifier = Modifier.offset(y = unitOffset).capHeightBounds(unitSize),
        )
    }
}

/**
 * Value column: the header with the clock, the outside temperature and the date, the 6
 * reorderable values, the segmented fuel bar and the 4 witnesses.
 */
@Composable
private fun SportRsValuePanel(
    state: HomeState,
    actions: HomeActions,
    h: Dp,
    modifier: Modifier,
) {
    val order = state.footerBlockOrder.value
    val dataItems = remember(order) { order.filterNot(RsBottomBlocks::contains) }
    val bottomItems = remember(order) { order.filter(RsBottomBlocks::contains) }
    val dataSizes = remember { mutableStateMapOf<FooterBlockItem, Int>() }
    val bottomSizes = remember { mutableStateMapOf<FooterBlockItem, Int>() }
    val labelSize = (h.value * .026f).sp
    val valueSize = (h.value * .042f).sp
    val unitSize = (h.value * .026f).sp

    Column(modifier.padding(vertical = h * .018f).startupContentAlpha(state)) {
        SportRsHeader(
            state,
            h,
            Modifier
                .fillMaxWidth()
                .height(h * .168f)
                .rsDivider()
                .padding(horizontal = RsValuesPadding),
        )

        // 6 reorderable values.
        Column(Modifier.weight(6f).fillMaxWidth()) {
            dataItems.forEach { item ->
                key(item) {
                    LinearReorderSlot(
                        item = item,
                        order = order,
                        visibleItems = dataItems.toSet(),
                        axis = ReorderAxis.VERTICAL,
                        sizes = dataSizes,
                        gapPx = 0,
                        plateShape = RoundedCornerShape(4.dp),
                        onMove = actions.onFooterBlockOrderChanged,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        SportRsValueRow(
                            item = item,
                            state = state,
                            actions = actions,
                            labelSize = labelSize,
                            valueSize = valueSize,
                            unitSize = unitSize,
                        )
                    }
                }
            }
        }

        // Fuel and witnesses (swappable with a long press).
        Column(Modifier.weight(2.3f).fillMaxWidth()) {
            bottomItems.forEachIndexed { index, item ->
                val isLast = index == bottomItems.lastIndex
                key(item) {
                    LinearReorderSlot(
                        item = item,
                        order = order,
                        visibleItems = RsBottomBlocks,
                        axis = ReorderAxis.VERTICAL,
                        sizes = bottomSizes,
                        gapPx = 0,
                        plateShape = RoundedCornerShape(4.dp),
                        onMove = actions.onFooterBlockOrderChanged,
                        modifier = Modifier
                            .weight(if (item == FooterBlockItem.WITNESSES) 1.15f else 1f)
                            .fillMaxWidth(),
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .then(if (!isLast) Modifier.rsDivider() else Modifier)
                                .padding(horizontal = RsValuesPadding),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (item) {
                                FooterBlockItem.FUEL -> SportRsFuelRow(state, h, valueSize, unitSize)
                                else -> WitnessGroup(
                                    state,
                                    scale = .90f,
                                    arrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Clock and outside temperature on one line, a rule, and the date centred under it. */
@Composable
private fun SportRsHeader(state: HomeState, h: Dp, modifier: Modifier) {
    val tokens = LocalHomeTokens.current
    val timeSize = (h.value * .062f).sp
    val temperatureSize = (h.value * .042f).sp
    // A long date, such as a Wednesday in September, shrinks to stay on its line.
    val date = state.date.value
    val dateSize = (h.value * .028f).sp * (RS_DATE_FULL_SIZE_CHARS / date.length).coerceAtMost(1f)
    Column(modifier, verticalArrangement = Arrangement.Center) {
        // Both figures are bounded by their cap height, so their capitals share one centre line.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.time.value,
                color = tokens.content,
                fontSize = timeSize,
                lineHeight = timeSize,
                fontWeight = FontWeight.Black,
                fontFamily = tokens.numberFamily,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds(timeSize),
            )
            Spacer(Modifier.weight(1f))
            Text(
                formatOutsideTemperature(state.outside.value, LocalConfiguration.current.locales[0]),
                color = tokens.content,
                fontSize = temperatureSize,
                lineHeight = temperatureSize,
                fontWeight = FontWeight.Bold,
                fontFamily = tokens.labelFamily,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds(temperatureSize),
            )
        }
        Spacer(Modifier.height(h * .024f))
        Box(Modifier.fillMaxWidth().height(RsRuleWidth).drawBehind {
            drawRsRule(Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f))
        })
        Spacer(Modifier.height(h * .024f))
        Text(
            date,
            color = tokens.label,
            fontSize = dateSize,
            lineHeight = dateSize,
            fontWeight = FontWeight.Medium,
            fontFamily = tokens.labelFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TightTextStyle,
            modifier = Modifier.align(Alignment.CenterHorizontally).capHeightBounds(dateSize),
        )
    }
}

/** One value of the right panel: its label on the left and its figure on the right. */
@Composable
private fun SportRsValueRow(
    item: FooterBlockItem,
    state: HomeState,
    actions: HomeActions,
    labelSize: TextUnit,
    valueSize: TextUnit,
    unitSize: TextUnit,
) {
    val tokens = LocalHomeTokens.current
    val scope = blockStatisticsScope(item)
    val reading = rememberBlockReading(item, state)
    Box(
        Modifier
            .fillMaxSize()
            .then(if (scope != null) Modifier.clickable { actions.onStatistics(scope) } else Modifier)
            .rsDivider()
            .padding(horizontal = RsValuesPadding),
        contentAlignment = Alignment.Center,
    ) {
        if (reading != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = blockLabel(item).uppercase(LocalLocale.current.platformLocale),
                    color = tokens.label,
                    fontSize = labelSize,
                    lineHeight = labelSize,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = .8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TightTextStyle,
                    modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp).capHeightBounds(labelSize),
                )
                ValueWithUnit(
                    value = reading.value,
                    unit = reading.unit,
                    valueSize = valueSize,
                    unitSize = unitSize,
                    color = if (reading.warning) tokens.warning else tokens.content,
                )
            }
        }
    }
}

/** Rule under a line of the value column. */
private fun Modifier.rsDivider(): Modifier = drawBehind {
    val y = size.height - 1.dp.toPx()
    drawRsRule(Offset(RsValuesPadding.toPx(), y), Offset(size.width - RsValuesPadding.toPx(), y))
}

/**
 * Vertical rule on the left or right edge of a panel, from the top edge to the bottom one, with
 * its red stretch in the middle, level with the gear row.
 */
private fun Modifier.rsSideRule(onRight: Boolean): Modifier = drawBehind {
    val half = RsRuleWidth.toPx() / 2f
    val x = if (onRight) size.width - half else half
    drawRsRule(Offset(x, 0f), Offset(x, size.height), RsRuleRedInMiddle)
}

private val RsRuleTitanium = Color(0xFF55606C)

/** Colours along a rule: brushed titanium that turns RS red at its end, or in its middle. */
private val RsRuleRedAtEnd = arrayOf(
    0f to RsRuleTitanium.copy(alpha = .75f),
    .62f to RsRuleTitanium.copy(alpha = .58f),
    .84f to RsRed.copy(alpha = .72f),
    1f to RsRed.copy(alpha = .92f),
)
private val RsRuleRedInMiddle = arrayOf(
    0f to RsRuleTitanium.copy(alpha = .75f),
    .30f to RsRuleTitanium.copy(alpha = .58f),
    .42f to RsRed.copy(alpha = .72f),
    .50f to RsRed.copy(alpha = .92f),
    .58f to RsRed.copy(alpha = .72f),
    .70f to RsRuleTitanium.copy(alpha = .58f),
    1f to RsRuleTitanium.copy(alpha = .75f),
)

/** Rule of the theme from [start] to [end], coloured along its length by [stops]. */
private fun DrawScope.drawRsRule(
    start: Offset,
    end: Offset,
    stops: Array<Pair<Float, Color>> = RsRuleRedAtEnd,
) {
    drawLine(
        brush = Brush.linearGradient(
            colorStops = stops,
            start = start,
            end = end,
        ),
        start = start,
        end = end,
        strokeWidth = RsRuleWidth.toPx(),
    )
}

/** Classic-colour 10-segment slanted RS fuel bar + litres reading. */
@Composable
private fun SportRsFuelRow(state: HomeState, h: Dp, valueSize: TextUnit, unitSize: TextUnit) {
    val tokens = LocalHomeTokens.current
    val fuel = state.fuel.value
    val segments = 10
    val active = round(fuelFraction(fuel) * segments).toInt().coerceIn(if (fuel > 0) 1 else 0, segments)
    val tone = fuelSegmentTone(fuelSegments(fuel))
    val textColor = fuelContentColor(tone, tokens)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FuelPumpIcon(textColor, Modifier.size(h * .048f))
        Spacer(Modifier.width(10.dp))
        Canvas(Modifier.weight(1f).height(h * .026f)) {
            val gapPx = 3.dp.toPx()
            val skew = size.height * .32f
            val segW = (size.width - skew - gapPx * (segments - 1)) / segments
            repeat(segments) { index ->
                val x = index * (segW + gapPx)
                val bar = Path().apply {
                    moveTo(x + skew, 0f)
                    lineTo(x + skew + segW, 0f)
                    lineTo(x + segW, size.height)
                    lineTo(x, size.height)
                    close()
                }
                drawPath(bar, fuelSegmentColor(index < active, tone, tokens))
            }
        }
        Spacer(Modifier.width(10.dp))
        ValueWithUnit(fuel.toString(), "L", valueSize, unitSize, color = textColor)
    }
}

// --- Instruments: dials around their rings and readings ---

/**
 * One dial: a scale that wraps its ring at a constant distance, from the lower left over the
 * top to the lower right. Its contour carries the marks towards the ring and a light that
 * fades the same way, so it has no inner edge.
 */
private class RsDial(
    val center: Offset,
    ringRadius: Float,
    height: Float,
    redFrom: Float?,
    /** Colour of the lit stretch and of the needle that closes it. */
    val lit: Color,
    val needle: Color,
    labels: List<String>,
    labelPaint: Paint,
) {
    val radius = ringRadius + height * RS_DIAL_GAP
    val bar = height * RS_DIAL_BAR
    val majorReach = height * RS_DIAL_MAJOR_REACH
    private val glow = height * RS_DIAL_GLOW

    /** Share of the scale where the red zone starts; beyond its end when there is none. */
    val redStart = redFrom ?: 2f

    val topLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2f, radius * 2f)

    val tickFrom: List<Offset>
    val tickTo: List<Offset>
    val labelSize = height * RS_DIAL_LABEL_SIZE
    val labelAt: List<Offset>

    val idleGlow = glowShader(Color.White, .10f)
    val redIdleGlow = glowShader(RsRed, .20f)
    val litGlow = glowShader(lit, .70f)
    val redLitGlow = glowShader(RsRedBright, .92f)

    init {
        val from = ArrayList<Offset>(RS_DIAL_TICKS + 1)
        val to = ArrayList<Offset>(RS_DIAL_TICKS + 1)
        for (index in 0..RS_DIAL_TICKS) {
            val reach = when {
                index % RS_DIAL_MAJOR == 0 -> majorReach
                index % (RS_DIAL_MAJOR / 2) == 0 -> majorReach * .72f
                else -> majorReach * .44f
            }
            val direction = direction(index.toFloat() / RS_DIAL_TICKS)
            from += center + direction * (radius - bar / 2f)
            to += center + direction * (radius - bar / 2f - reach)
        }
        tickFrom = from
        tickTo = to

        labelPaint.textSize = labelSize
        val halfHeight = labelSize * CAP_HEIGHT_RATIO / 2f
        val gap = height * RS_DIAL_LABEL_GAP
        labelAt = labels.mapIndexed { index, label ->
            val direction = direction(index.toFloat() / (labels.size - 1))
            // The figure keeps the same clearance from the contour whatever its width.
            val extent = labelPaint.measureText(label) / 2f * abs(direction.x) + halfHeight * abs(direction.y)
            center + direction * (radius + bar / 2f + gap + extent)
        }
    }

    /** Angle of the scale at [fraction] of its length. */
    fun angle(fraction: Float) = RS_DIAL_START + RS_DIAL_SWEEP * fraction

    /** Sweep between two shares of the scale. */
    fun sweep(from: Float, to: Float) = RS_DIAL_SWEEP * (to - from)

    /** Unit vector from the centre towards the scale at [fraction]. */
    fun direction(fraction: Float): Offset {
        val radians = angle(fraction) * PI.toFloat() / 180f
        return Offset(cos(radians), sin(radians))
    }

    /**
     * Fills the light between two shares of the scale. It is drawn without antialiasing, so
     * consecutive stretches meet without seams; the needle covers its only hard edge.
     */
    fun drawGlow(canvas: Canvas, from: Float, to: Float, shader: Shader, paint: ComposePaint) {
        if (to <= from) return
        paint.shader = shader
        canvas.drawArc(
            center.x - radius,
            center.y - radius,
            center.x + radius,
            center.y + radius,
            angle(from),
            sweep(from, to),
            true,
            paint,
        )
    }

    /** Light that is strongest on the contour and gone one [glow] towards the ring. */
    private fun glowShader(color: Color, strength: Float): Shader = RadialGradientShader(
        center,
        radius,
        listOf(
            color.copy(alpha = 0f),
            color.copy(alpha = 0f),
            color.copy(alpha = strength * .36f),
            color.copy(alpha = strength),
        ),
        listOf(0f, (radius - glow) / radius, (radius - glow * RS_DIAL_GLOW_KNEE) / radius, 1f),
    )
}

/** Geometry of the instrument column in its own pixels. */
private class RsInstrumentGeometry(width: Float, height: Float, labelPaint: Paint) {
    private val axisX = width / 2f
    private val ringRadius = height * RS_RING_RADIUS
    private val speedCenter = Offset(axisX, height * RS_SPEED_Y)
    private val rpmCenter = Offset(axisX, height * RS_RPM_Y)

    val speedDial = RsDial(
        center = speedCenter,
        ringRadius = ringRadius,
        height = height,
        redFrom = null,
        lit = RsIce,
        needle = RsRedBright,
        labels = RsSpeedLabels,
        labelPaint = labelPaint,
    )
    val rpmDial = RsDial(
        center = rpmCenter,
        ringRadius = ringRadius,
        height = height,
        redFrom = RPM_RED_ZONE_FRACTION,
        lit = RsRedBright,
        needle = Color.White,
        labels = RsRpmLabels,
        labelPaint = labelPaint,
    )

    val speedRing = around(speedCenter, height * RS_RING_ART, height * RS_RING_ART)
    val rpmRing = around(rpmCenter, height * RS_RING_ART, height * RS_RING_ART)
    val speedZone = around(speedCenter, ringRadius, ringRadius)
    val rpmZone = around(rpmCenter, ringRadius, ringRadius)
    private val gearPitch = height * RS_GEAR_PITCH
    private val gearCenter = Offset(axisX, height * RS_GEAR_Y)
    private val gearMarkHalf = height * RS_GEAR_MARK / 2f
    val gearRow = around(gearCenter, gearPitch * RsGearCells.size / 2f, gearMarkHalf)

    /** Circle on a cell of the gear row; [cell] is fractional while it slides to another one. */
    fun gearMark(cell: Float) =
        around(gearCenter.copy(x = gearRow.left + gearPitch * (cell + .5f)), gearMarkHalf, gearMarkHalf)

    private fun around(center: Offset, halfWidth: Float, halfHeight: Float) =
        Rect(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight)
}

private fun Color.faded(alpha: Float) = copy(alpha = this.alpha * alpha)

/** Light, scale, contour, needle and figures of one dial. */
private fun DrawScope.drawRsDial(
    dial: RsDial,
    fraction: Float,
    labels: List<String>,
    glowPaint: ComposePaint,
    textPaint: Paint,
    alpha: Float,
) {
    val reach = fraction.coerceIn(0f, 1f)
    val redStart = dial.redStart
    val inRed = reach > redStart
    val whiteEnd = min(1f, redStart)

    // 1. Light under the contour: faint over the whole scale, strong up to the reading.
    glowPaint.alpha = alpha
    drawIntoCanvas { canvas ->
        dial.drawGlow(canvas, 0f, whiteEnd, dial.idleGlow, glowPaint)
        dial.drawGlow(canvas, redStart, 1f, dial.redIdleGlow, glowPaint)
        dial.drawGlow(canvas, 0f, min(reach, redStart), dial.litGlow, glowPaint)
        dial.drawGlow(canvas, redStart, reach, dial.redLitGlow, glowPaint)
    }

    // 2. Fine scale hanging from the contour.
    val minor = 1.dp.toPx()
    val major = 1.8.dp.toPx()
    val step = 1f / RS_DIAL_TICKS
    for (index in 0..RS_DIAL_TICKS) {
        val position = index * step
        val reached = position <= reach + step / 100f
        val color = when {
            position >= redStart - step / 100f -> if (reached) RsRedBright else RsRedDim.copy(alpha = .80f)
            reached -> Color.White
            else -> Color.White.copy(alpha = .46f)
        }
        drawLine(
            color.faded(alpha),
            dial.tickFrom[index],
            dial.tickTo[index],
            strokeWidth = if (index % (RS_DIAL_MAJOR / 2) == 0) major else minor,
        )
    }

    // 3. Contour: titanium at rest, lit with a halo up to the reading.
    val bar = Stroke(dial.bar)
    val halo = Stroke(dial.bar * 2.6f)
    drawRsArc(dial, 0f, whiteEnd, RsTitaniumMid.faded(.50f * alpha), bar)
    drawRsArc(dial, redStart, 1f, RsRed.faded(.58f * alpha), bar)
    if (reach > 0f) {
        val end = min(reach, redStart)
        drawRsArc(dial, 0f, end, dial.lit.faded(.20f * alpha), halo)
        drawRsArc(dial, 0f, end, dial.lit.faded(alpha), bar)
        if (inRed) {
            // Past the red line the contour burns white inside its red light.
            drawRsArc(dial, redStart, reach, RsRedBright.faded(.34f * alpha), halo)
            drawRsArc(dial, redStart, reach, Color.White.faded(alpha), bar)
        }
    }

    // 4. Needle on the reading, as long as the long marks.
    val direction = dial.direction(reach)
    val from = dial.center + direction * (dial.radius + dial.bar * .8f)
    val to = dial.center + direction * (dial.radius - dial.bar / 2f - dial.majorReach)
    drawLine(dial.needle.faded(.26f * alpha), from, to, strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round)
    drawLine(dial.needle.faded(alpha), from, to, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)

    // 5. Figures beyond the contour.
    textPaint.textSize = dial.labelSize
    drawIntoCanvas { canvas ->
        labels.forEachIndexed { index, label ->
            val position = index.toFloat() / (labels.size - 1)
            val reached = position <= reach + step / 100f
            val color = when {
                position >= redStart - step / 100f -> if (reached) RsRedBright else RsRedDim
                reached -> Color.White
                else -> RsScaleSilver
            }
            val at = dial.labelAt[index]
            textPaint.color = color.faded(alpha).toArgb()
            canvas.nativeCanvas.drawText(label, at.x, at.y + dial.labelSize * CAP_HEIGHT_RATIO / 2f, textPaint)
        }
    }
}

/** Stretch of the contour of [dial] between two shares of its scale. */
private fun DrawScope.drawRsArc(dial: RsDial, from: Float, to: Float, color: Color, style: Stroke) {
    if (to <= from) return
    drawArc(
        color = color,
        startAngle = dial.angle(from),
        sweepAngle = dial.sweep(from, to),
        useCenter = false,
        topLeft = dial.topLeft,
        size = dial.arcSize,
        style = style,
    )
}
