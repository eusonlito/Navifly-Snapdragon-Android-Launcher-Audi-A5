package com.lito.a5launcher.ui.home

import android.graphics.Rect as AndroidRect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lito.a5launcher.ui.components.DialType
import com.lito.a5launcher.ui.components.FooterBlockItem
import com.lito.a5launcher.ui.components.FuelSegmentTone
import com.lito.a5launcher.ui.components.MapViewportSpec
import com.lito.a5launcher.ui.components.SPEED_DIAL_MAX_KMH
import com.lito.a5launcher.ui.components.formatDialValue
import com.lito.a5launcher.ui.components.fuelFraction
import com.lito.a5launcher.ui.components.fuelSegmentTone
import com.lito.a5launcher.ui.components.fuelSegments
import com.lito.a5launcher.ui.components.oemStartupPresentation
import kotlin.math.roundToInt

/** Share of the screen width taken by the command rail and by the value column. */
private const val RAIL_WIDTH = .05f
private const val COLUMN_WIDTH = .165f

/** Margin between the column edges and its contents, and between its sections. */
private val ColumnPadding = 12.dp
private val SectionGap = 12.dp

/**
 * The rows keep this much of that margin outside their slot, so the plate of
 * a row being dragged, slightly enlarged, stays inside the column.
 */
private val RowInset = 6.dp

/** Space between a reading and the bar under it. */
private val BarGap = 8.dp
private val BarHeight = 6.dp

/** Characters of the date that fit the column at full size. */
private const val DATE_FULL_SIZE_CHARS = 29f

/** One segment per 10 km/h and per 250 rpm, so the red zone starts exactly at 4500 rpm. */
private const val SPEED_SEGMENTS = 24
private const val RPM_SEGMENTS = 24
private const val FUEL_SEGMENTS = 14

/** The witnesses are taller than a line of text. */
private const val WITNESS_ROW_WEIGHT = 1.25f
private const val WITNESS_SCALE = .85f

private val RowPlate = RoundedCornerShape(6.dp)
private val GearShape = RoundedCornerShape(6.dp)
private val MapViewport = MapViewportSpec()

private val EmbeddedStatusBarMinTopPadding = 32.dp

/**
 * Map-first layout: the command rail on the left, every value in one column on
 * the right and the map filling all the space between them, from the top edge
 * to the bottom one.
 */
@Composable
internal fun MapHomeLayout(
    state: HomeState,
    actions: HomeActions,
    slots: HomeSlots,
    modifier: Modifier = Modifier,
    embeddedNavigationVisible: Boolean = false,
    onMapSlotBoundsChanged: (AndroidRect) -> Unit = {},
) {
    val tokens = LocalHomeTokens.current
    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val rightColumnTopPadding = if (embeddedNavigationVisible) {
        maxOf(EmbeddedStatusBarMinTopPadding, statusBarTop + 4.dp)
    } else {
        SectionGap
    }
    BoxWithConstraints(modifier.fillMaxSize().background(tokens.background)) {
        val h = maxHeight
        val w = maxWidth
        Row(Modifier.fillMaxSize()) {
            HomeVerticalCommandRail(
                state,
                actions,
                w,
                Modifier
                    .width(w * RAIL_WIDTH)
                    .fillMaxHeight()
                    .startupContentAlpha(state)
                    .zIndex(3f),
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInWindow()
                        val left = pos.x.roundToInt()
                        val top = pos.y.roundToInt()
                        val right = left + coords.size.width
                        val bottom = top + coords.size.height
                        if (right > left && bottom > top) {
                            onMapSlotBoundsChanged(AndroidRect(left, top, right, bottom))
                        }
                    },
            ) {
                slots.map(Modifier.fillMaxSize(), MapViewport)
                if (embeddedNavigationVisible) {
                    Box(Modifier.fillMaxSize().background(tokens.background))
                }
                StartupMapCover(state)
                // Statistics replace only the map.
                slots.mapOverlay(this, PaddingValues())
            }
            Column(
                Modifier
                    .width(w * COLUMN_WIDTH)
                    .fillMaxHeight()
                    .padding(top = rightColumnTopPadding, bottom = SectionGap),
            ) {
                MapHeader(
                    state,
                    h,
                    Modifier.fillMaxWidth().padding(horizontal = ColumnPadding).startupContentAlpha(state),
                )
                SectionDivider()
                MapInstruments(
                    state,
                    h,
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ColumnPadding)
                        .startupOutlineAlpha(state.startupProgress),
                )
                SectionDivider()
                MapValueRows(state, actions, h, Modifier.fillMaxWidth().weight(1f).startupContentAlpha(state))
            }
        }
    }
}

@Composable
private fun SectionDivider() {
    Box(
        Modifier
            .padding(horizontal = ColumnPadding, vertical = SectionGap)
            .fillMaxWidth()
            .height(1.dp)
            .background(LocalHomeTokens.current.divider),
    )
}

/** Clock and outside temperature on one line, the date under them. */
@Composable
private fun MapHeader(state: HomeState, h: Dp, modifier: Modifier) {
    val tokens = LocalHomeTokens.current
    val timeSize = (h.value * .058f).sp
    val temperatureSize = (h.value * .042f).sp
    // A long date, such as a Wednesday in September, shrinks to stay on its line.
    val date = state.date.value
    val dateSize = (h.value * .027f).sp * (DATE_FULL_SIZE_CHARS / date.length).coerceAtMost(1f)
    Column(modifier) {
        // Both figures are bounded by their cap height, so their capitals share one centre line.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.time.value,
                color = tokens.content,
                fontSize = timeSize,
                lineHeight = timeSize,
                fontWeight = tokens.numberWeight,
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
                fontWeight = FontWeight.Medium,
                fontFamily = tokens.labelFamily,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds(temperatureSize),
            )
        }
        Spacer(Modifier.height(BarGap))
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

/** Speed with the gear beside it and RPM, each over a thin segmented bar. */
@Composable
private fun MapInstruments(state: HomeState, h: Dp, modifier: Modifier) {
    val tokens = LocalHomeTokens.current
    val speedSize = (h.value * .115f).sp
    val rpmSize = (h.value * .062f).sp
    val speedFraction = animatedGaugeFraction(state.speed, SPEED_DIAL_MAX_KMH, rpm = false)
    val rpmFraction = animatedGaugeFraction(state.rpm, RPM_SCALE_MAX, rpm = true)
    val redFrom = remember { redZoneStartIndex(RPM_RED_ZONE_FRACTION, RPM_SEGMENTS) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            MapSpeedReading(state, speedSize)
            Spacer(Modifier.weight(1f))
            MapGear(state, speedSize)
        }
        Spacer(Modifier.height(BarGap))
        SegmentBar(
            segments = SPEED_SEGMENTS,
            lit = { gaugeSegmentsLit(speedFraction.value * startupSweep(state), SPEED_SEGMENTS) },
            color = { _, active -> if (active) tokens.accent else tokens.gaugeTrack },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(SectionGap))
        MapRpmReading(state, rpmSize)
        Spacer(Modifier.height(BarGap))
        SegmentBar(
            segments = RPM_SEGMENTS,
            lit = { gaugeSegmentsLit(rpmFraction.value * startupSweep(state), RPM_SEGMENTS) },
            color = { index, active ->
                when {
                    index >= redFrom -> tokens.redZone.copy(alpha = if (active) 1f else .45f)
                    active -> tokens.accent
                    else -> tokens.gaugeTrack
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The bars fill up with the dials during the startup reveal. */
private fun startupSweep(state: HomeState): Float =
    oemStartupPresentation(state.startupProgress.value).depthProgress

@Composable
private fun MapSpeedReading(state: HomeState, size: TextUnit) {
    ValueWithUnit(formatDialValue(state.speed.value, DialType.SPEED), "km/h", size, size * .3f)
}

@Composable
private fun MapRpmReading(state: HomeState, size: TextUnit) {
    ValueWithUnit(state.rpm.value.toString(), "rpm", size, size * .46f)
}

/** Gear in an outlined plate as tall as the speed figures. */
@Composable
private fun MapGear(state: HomeState, speedSize: TextUnit) {
    val tokens = LocalHomeTokens.current
    val height = with(LocalDensity.current) { (speedSize.toPx() * CAP_HEIGHT_RATIO).toDp() }
    val gearSize = speedSize * .62f
    Box(
        Modifier
            .size(width = height * .92f, height = height)
            .border(1.5.dp, tokens.accent, GearShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            state.gear.value,
            color = tokens.content,
            fontSize = gearSize,
            lineHeight = gearSize,
            fontWeight = tokens.numberWeight,
            fontFamily = tokens.numberFamily,
            maxLines = 1,
            style = TightTextStyle,
            modifier = Modifier.capHeightBounds(gearSize),
        )
    }
}

/** Thin bar of equal segments; [lit] and [color] are read while drawing only. */
@Composable
private fun SegmentBar(
    segments: Int,
    lit: () -> Int,
    color: (index: Int, active: Boolean) -> Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.height(BarHeight)) {
        val gap = 2.dp.toPx()
        val segmentWidth = (size.width - gap * (segments - 1)) / segments
        val radius = CornerRadius(1.5.dp.toPx())
        val active = lit()
        for (index in 0 until segments) {
            drawRoundRect(
                color(index, index < active),
                topLeft = Offset(index * (segmentWidth + gap), 0f),
                size = Size(segmentWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

/**
 * The eight blocks as one list, a line each: the six values with their label
 * on the left and the figure, without its unit, on the right, the fuel level
 * and the witnesses.
 * Long-press drag reorders all of them.
 */
@Composable
private fun MapValueRows(state: HomeState, actions: HomeActions, h: Dp, modifier: Modifier) {
    val tokens = LocalHomeTokens.current
    val order = state.footerBlockOrder.value
    val visible = remember(order) { order.toSet() }
    val sizes = remember { mutableStateMapOf<FooterBlockItem, Int>() }
    val gapPx = with(LocalDensity.current) { 1.dp.roundToPx() }
    val labelSize = (h.value * .026f).sp
    val valueSize = (h.value * .045f).sp
    Column(modifier.padding(horizontal = RowInset)) {
        order.forEachIndexed { index, item ->
            key(item) {
                LinearReorderSlot(
                    item = item,
                    order = order,
                    visibleItems = visible,
                    axis = ReorderAxis.VERTICAL,
                    sizes = sizes,
                    gapPx = gapPx,
                    plateShape = RowPlate,
                    onMove = actions.onFooterBlockOrderChanged,
                    modifier = Modifier
                        .weight(if (item == FooterBlockItem.WITNESSES) WITNESS_ROW_WEIGHT else 1f)
                        .fillMaxWidth(),
                ) {
                    when (item) {
                        FooterBlockItem.FUEL -> MapFuelRow(state, valueSize)
                        FooterBlockItem.WITNESSES -> MapWitnessRow(state)
                        else -> MapValueRow(item, state, actions, labelSize, valueSize)
                    }
                }
            }
            if (index != order.lastIndex) {
                Box(
                    Modifier
                        .padding(horizontal = ColumnPadding - RowInset)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(tokens.divider.copy(alpha = tokens.divider.alpha * .6f)),
                )
            }
        }
    }
}

@Composable
private fun MapValueRow(
    item: FooterBlockItem,
    state: HomeState,
    actions: HomeActions,
    labelSize: TextUnit,
    valueSize: TextUnit,
) {
    val tokens = LocalHomeTokens.current
    val scope = blockStatisticsScope(item)
    Row(
        Modifier
            .fillMaxSize()
            .then(if (scope != null) Modifier.clickable { actions.onStatistics(scope) } else Modifier)
            .padding(horizontal = ColumnPadding - RowInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BlockIcon(item, tokens.accent, Modifier.size(rowIconSize(valueSize)))
        Spacer(Modifier.width(IconGap))
        BlockLabel(blockLabel(item), labelSize)
        Spacer(Modifier.weight(1f))
        val reading = rememberBlockReading(item, state)
        if (reading != null) {
            // The label and the pictogram already say what is measured: no unit.
            ValueWithUnit(
                reading.value,
                null,
                valueSize,
                valueSize,
                color = if (reading.warning) tokens.warning else null,
            )
        }
    }
}

private val IconGap = 8.dp

/** Pictograms are as tall as the figures of their row. */
@Composable
private fun rowIconSize(valueSize: TextUnit): Dp =
    with(LocalDensity.current) { (valueSize.toPx() * CAP_HEIGHT_RATIO).toDp() }

/** Pump, level bar and litres on one line; the bar starts where the labels do. */
@Composable
private fun MapFuelRow(state: HomeState, valueSize: TextUnit) {
    val tokens = LocalHomeTokens.current
    val fuel = state.fuel.value
    val tone = fuelSegmentTone(fuelSegments(fuel))
    val lit = (fuelFraction(fuel) * FUEL_SEGMENTS).roundToInt().coerceIn(if (fuel > 0) 1 else 0, FUEL_SEGMENTS)
    val contentColor = fuelContentColor(tone, tokens)
    // Room for two figures, so the bar keeps its length when the level drops below 10 L.
    val valueWidth = with(LocalDensity.current) { (valueSize.toPx() * 1.2f).toDp() }
    Row(
        Modifier.fillMaxSize().padding(horizontal = ColumnPadding - RowInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FuelPumpIcon(
            color = if (tone == FuelSegmentTone.NORMAL) tokens.accent else contentColor,
            modifier = Modifier.size(rowIconSize(valueSize)),
        )
        Spacer(Modifier.width(IconGap))
        SegmentBar(
            segments = FUEL_SEGMENTS,
            lit = { lit },
            color = { _, active -> fuelSegmentColor(active, tone, tokens) },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(IconGap))
        Box(Modifier.widthIn(min = valueWidth), contentAlignment = Alignment.CenterEnd) {
            ValueWithUnit(fuel.toString(), null, valueSize, valueSize, color = contentColor)
        }
    }
}

/** Same witness set as the other themes, spread across the column. */
@Composable
private fun MapWitnessRow(state: HomeState) {
    Box(Modifier.fillMaxSize().padding(horizontal = ColumnPadding - RowInset), contentAlignment = Alignment.Center) {
        WitnessGroup(
            state,
            scale = WITNESS_SCALE,
            modifier = Modifier.fillMaxWidth(),
            arrangement = Arrangement.SpaceBetween,
        )
    }
}
