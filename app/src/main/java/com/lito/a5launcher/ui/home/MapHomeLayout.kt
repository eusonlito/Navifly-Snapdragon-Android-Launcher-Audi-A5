package com.lito.a5launcher.ui.home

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lito.a5launcher.R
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

/** Reference aspect ratio of the 2400×896 cockpit display. */
private const val REFERENCE_ASPECT_RATIO = 2400f / 896f

/** Share of the screen width taken by the command rail and by the value column. */
private const val RAIL_WIDTH = .05f
private const val COLUMN_WIDTH = .165f
private const val REFERENCE_COLUMN_WIDTH_DP = 198f

internal fun mapCommandRailWidthDp(heightDp: Float, availableWidthDp: Float): Float {
    val safeHeight = heightDp.coerceAtLeast(1f)
    val safeWidth = availableWidthDp.coerceAtLeast(1f)
    val fullScreenRailWidth = safeHeight * REFERENCE_ASPECT_RATIO * RAIL_WIDTH
    return fullScreenRailWidth.coerceAtMost(safeWidth * 0.30f)
}

internal fun mapSplitValueScale(columnWidthDp: Float): Float =
    (columnWidthDp / REFERENCE_COLUMN_WIDTH_DP).coerceIn(0.76f, 1.0f)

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
) {
    val tokens = LocalHomeTokens.current
    BoxWithConstraints(modifier.fillMaxSize().background(tokens.background)) {
        val h = maxHeight
        val w = maxWidth
        val railWidth = mapCommandRailWidthDp(h.value, w.value).dp
        val referenceWidth = maxOf(w, h * REFERENCE_ASPECT_RATIO)
        Row(Modifier.fillMaxSize()) {
            HomeVerticalCommandRail(
                state,
                actions,
                referenceWidth,
                Modifier
                    .width(railWidth)
                    .fillMaxHeight()
                    .startupContentAlpha(state)
                    .zIndex(3f),
            )
            Box(Modifier.weight(1f).fillMaxHeight()) {
                slots.map(Modifier.fillMaxSize(), MapViewport)
                StartupMapCover(state)
                // Statistics replace only the map.
                slots.mapOverlay(this, PaddingValues())
            }
            Column(Modifier.width(w * COLUMN_WIDTH).fillMaxHeight().padding(vertical = SectionGap)) {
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

/**
 * Split-screen layout (e.g. 20/80 alongside Waze): drops the left command rail
 * so the telemetry column uses 100% of the 20% width at full clarity, and adds
 * a compact footer bar to swap the 80% app or exit split-screen back to full
 * screen A5 Cockpit.
 */
@Composable
internal fun MapSplitScreenLayout(
    state: HomeState,
    actions: HomeActions,
    slots: HomeSlots,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    BoxWithConstraints(modifier.fillMaxSize().background(tokens.background)) {
        val h = maxHeight
        val w = maxWidth
        val scale = mapSplitValueScale(w.value)
        val horizontalPadding = (ColumnPadding.value * scale).coerceAtLeast(10f).dp
        val rowInset = (RowInset.value * scale).coerceAtLeast(4f).dp
        val verticalGap = 8.dp
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(top = verticalGap, bottom = 8.dp)) {
                MapHeader(
                    state,
                    h,
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding)
                        .startupContentAlpha(state),
                    scale = scale,
                )
                SectionDivider(horizontalPadding, verticalPadding = verticalGap)
                MapInstruments(
                    state,
                    h,
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding)
                        .startupOutlineAlpha(state.startupProgress),
                    scale = scale,
                    sectionGap = verticalGap,
                )
                SectionDivider(horizontalPadding, verticalPadding = verticalGap)
                MapValueRows(
                    state,
                    actions,
                    h,
                    Modifier.fillMaxWidth().weight(1f).startupContentAlpha(state),
                    scale = scale,
                    columnPadding = horizontalPadding,
                    rowInset = rowInset,
                )
                SectionDivider(horizontalPadding, verticalPadding = 6.dp)
                SplitScreenFooterControls(
                    onChangeAdjacentApp = actions.onApps,
                    onExitSplitScreen = actions.onExitSplitScreen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding)
                        .startupContentAlpha(state),
                )
            }
            slots.mapOverlay(this, PaddingValues())
        }
    }
}

@Composable
private fun SplitScreenFooterControls(
    onChangeAdjacentApp: () -> Unit,
    onExitSplitScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    Row(
        modifier = modifier.height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SplitScreenIconPill(
            contentDescription = stringResource(R.string.split_screen_change_app),
            onClick = onChangeAdjacentApp,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            SplitRecentsGlyph(
                color = tokens.content,
                modifier = Modifier.size(18.dp),
            )
        }
        SplitScreenIconPill(
            contentDescription = stringResource(R.string.split_screen_exit),
            onClick = onExitSplitScreen,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            SplitFullscreenGlyph(
                color = tokens.content,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SplitScreenIconPill(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tokens.dragPlate)
            .border(1.dp, tokens.divider, shape)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

/** Matches the launcher's Recent Apps glyph (overlapping rounded cards). */
@Composable
private fun SplitRecentsGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val stroke = Stroke(width = 1.8.dp.toPx())
        val corner = 2.dp.toPx()
        val inset = stroke.width / 2f
        drawRoundRect(
            color = color.copy(alpha = color.alpha * .55f),
            topLeft = Offset(size.width * .22f, inset),
            size = Size(size.width * .78f - inset, size.height * .72f),
            cornerRadius = CornerRadius(corner),
            style = stroke,
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, size.height * .28f),
            size = Size(size.width * .78f, size.height * .72f - inset),
            cornerRadius = CornerRadius(corner),
            style = stroke,
        )
    }
}

/** Outward four-corner expand glyph indicating return to fullscreen cockpit. */
@Composable
private fun SplitFullscreenGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val strokeWidth = 1.8.dp.toPx()
        val inset = strokeWidth / 2f
        val arm = size.minDimension * .30f
        val w = size.width
        val h = size.height
        val cap = StrokeCap.Round
        // Top-left corner
        drawLine(color, Offset(inset, inset + arm), Offset(inset, inset), strokeWidth, cap)
        drawLine(color, Offset(inset, inset), Offset(inset + arm, inset), strokeWidth, cap)
        // Top-right corner
        drawLine(color, Offset(w - inset - arm, inset), Offset(w - inset, inset), strokeWidth, cap)
        drawLine(color, Offset(w - inset, inset), Offset(w - inset, inset + arm), strokeWidth, cap)
        // Bottom-left corner
        drawLine(color, Offset(inset, h - inset - arm), Offset(inset, h - inset), strokeWidth, cap)
        drawLine(color, Offset(inset, h - inset), Offset(inset + arm, h - inset), strokeWidth, cap)
        // Bottom-right corner
        drawLine(color, Offset(w - inset - arm, h - inset), Offset(w - inset, h - inset), strokeWidth, cap)
        drawLine(color, Offset(w - inset, h - inset - arm), Offset(w - inset, h - inset), strokeWidth, cap)
    }
}

@Composable
private fun SectionDivider(
    horizontalPadding: Dp = ColumnPadding,
    verticalPadding: Dp = SectionGap,
) {
    Box(
        Modifier
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
            .fillMaxWidth()
            .height(1.dp)
            .background(LocalHomeTokens.current.divider),
    )
}

/** Clock and outside temperature on one line, the date under them. */
@Composable
private fun MapHeader(
    state: HomeState,
    h: Dp,
    modifier: Modifier,
    scale: Float = 1f,
) {
    val tokens = LocalHomeTokens.current
    val timeSize = (h.value * .058f * scale).sp
    val temperatureSize = (h.value * .042f * scale).sp
    // A long date, such as a Wednesday in September, shrinks to stay on its line.
    val date = state.date.value
    val dateSize = (h.value * .027f * scale).sp * (DATE_FULL_SIZE_CHARS / date.length).coerceAtMost(1f)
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
private fun MapInstruments(
    state: HomeState,
    h: Dp,
    modifier: Modifier,
    scale: Float = 1f,
    sectionGap: Dp = SectionGap,
) {
    val tokens = LocalHomeTokens.current
    val speedSize = (h.value * .115f * scale).sp
    val rpmSize = (h.value * .062f * scale).sp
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
        Spacer(Modifier.height(sectionGap))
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
private fun MapValueRows(
    state: HomeState,
    actions: HomeActions,
    h: Dp,
    modifier: Modifier,
    scale: Float = 1f,
    columnPadding: Dp = ColumnPadding,
    rowInset: Dp = RowInset,
) {
    val tokens = LocalHomeTokens.current
    val order = state.footerBlockOrder.value
    val visible = remember(order) { order.toSet() }
    val sizes = remember { mutableStateMapOf<FooterBlockItem, Int>() }
    val gapPx = with(LocalDensity.current) { 1.dp.roundToPx() }
    val labelSize = (h.value * .026f * scale).sp
    val valueSize = (h.value * .045f * scale).sp
    val innerHorizontalPadding = (columnPadding - rowInset).coerceAtLeast(2.dp)
    Column(modifier.padding(horizontal = rowInset)) {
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
                        FooterBlockItem.FUEL -> MapFuelRow(state, valueSize, innerHorizontalPadding)
                        FooterBlockItem.WITNESSES -> MapWitnessRow(state, scale, innerHorizontalPadding)
                        else -> MapValueRow(
                            item,
                            state,
                            actions,
                            labelSize,
                            valueSize,
                            innerHorizontalPadding,
                        )
                    }
                }
            }
            if (index != order.lastIndex) {
                Box(
                    Modifier
                        .padding(horizontal = innerHorizontalPadding)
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
    horizontalPadding: Dp = ColumnPadding - RowInset,
) {
    val tokens = LocalHomeTokens.current
    val scope = blockStatisticsScope(item)
    Row(
        Modifier
            .fillMaxSize()
            .then(if (scope != null) Modifier.clickable { actions.onStatistics(scope) } else Modifier)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BlockIcon(item, tokens.accent, Modifier.size(rowIconSize(valueSize)))
        Spacer(Modifier.width(IconGap))
        BlockLabel(blockLabel(item), labelSize, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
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
private fun MapFuelRow(
    state: HomeState,
    valueSize: TextUnit,
    horizontalPadding: Dp = ColumnPadding - RowInset,
) {
    val tokens = LocalHomeTokens.current
    val fuel = state.fuel.value
    val tone = fuelSegmentTone(fuelSegments(fuel))
    val lit = (fuelFraction(fuel) * FUEL_SEGMENTS).roundToInt().coerceIn(if (fuel > 0) 1 else 0, FUEL_SEGMENTS)
    val contentColor = fuelContentColor(tone, tokens)
    // Room for two figures, so the bar keeps its length when the level drops below 10 L.
    val valueWidth = with(LocalDensity.current) { (valueSize.toPx() * 1.2f).toDp() }
    Row(
        Modifier.fillMaxSize().padding(horizontal = horizontalPadding),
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
private fun MapWitnessRow(
    state: HomeState,
    scale: Float = 1f,
    horizontalPadding: Dp = ColumnPadding - RowInset,
) {
    Box(Modifier.fillMaxSize().padding(horizontal = horizontalPadding), contentAlignment = Alignment.Center) {
        WitnessGroup(
            state,
            scale = WITNESS_SCALE * scale,
            modifier = Modifier.fillMaxWidth(),
            arrangement = Arrangement.SpaceBetween,
        )
    }
}
