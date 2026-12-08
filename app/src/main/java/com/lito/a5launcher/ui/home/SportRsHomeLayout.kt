package com.lito.a5launcher.ui.home

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

// Structural proportions calibrated for 2400x896 ultrawide displays (~58% panoramic central map).
private const val RS_HEADER_HEIGHT = .112f
private const val RS_LEFT_TIP_WIDTH = .240f
private const val RS_LEFT_OUTER_WIDTH = .182f
private const val RS_RIGHT_TIP_WIDTH = .234f
private const val RS_RIGHT_OUTER_WIDTH = .180f

private val RsRed = Color(0xFFE21A2C)
private val RsRedBright = Color(0xFFFF2B3E)
private val RsObsidianTop = Color(0xFF141920)
private val RsObsidianMid = Color(0xFF0C1015)
private val RsObsidianEdge = Color(0xFF06080B)
private val RsTitaniumBright = Color(0xFFDCE4EC)
private val RsTitaniumMid = Color(0xFF7B8794)
private val RsTitaniumDark = Color(0xFF333B44)
private val RsUnitSilver = Color(0xFF9EA9B6)

private val RsRedDim = Color(0xFFD64552)
private val RsScaleSilver = Color(0xFFB5C0CC)
private val RsBevelWidth = 8.dp
// Shared by the header and the left gauges, so the scales start under the clock.
private val RsEdgePadding = 26.dp

// Left cluster. Lengths are fractions of the wing height unless noted.
private const val RS_GAUGE_TICKS = 60
private const val RS_GAUGE_MAJOR = 10
private const val RS_GAUGE_FRAME_GAP = .034f
private const val RS_GAUGE_BAR = .0125f
// Length of the long marks of the scale.
private const val RS_GAUGE_MAJOR_REACH = .027f
// Depth of the light under the bar.
private const val RS_GAUGE_GLOW = .060f
// Radius of the elbow. Larger than the glow, so the light never folds into a corner.
private const val RS_GAUGE_ELBOW = .088f
// Where the glow has already lost most of its light, from the contour (0) to its end (1).
private const val RS_GAUGE_GLOW_KNEE = .42f
private const val RS_PLAQUE_HEIGHT = .108f
private const val RS_SHIFT_LIGHTS = 10
// Axis of the readings, as a fraction of the wing width.
private const val RS_AXIS = .385f
// Lean of the plaque, the shift lights housing and the rhombus, close to the italic figures.
private const val RS_SLANT = .26f

private val RsRpmLabels = List(7) { it.toString() }
private val RsSpeedLabels = List(7) { (it * SPEED_DIAL_MAX_KMH / 6).toString() }

private val RsBottomBlocks = setOf(FooterBlockItem.FUEL, FooterBlockItem.WITNESSES)

/**
 * Sport RS (Audi Virtual Cockpit Performance) layout:
 *
 * - Pure black seamless OEM header keeping the exact standard launcher icons untouched.
 * - Large panoramic central map (~58% width × ~89% height) framed by 3D brushed-titanium
 *   V-shaped angular bevels ('>' on the left, '<' on the right).
 * - Left cluster: vertically mirrored twin Audi RS boomerang gauges that follow the frame at a
 *   constant distance (RPM 0–6 with redline from 4.500 and Speed 0–240). Both scales start at
 *   the waist, level with the crimson-bordered RS gear plaque, climb the bevel and turn along
 *   the header and the bottom edge. The plaque carries the progressive shift lights above it,
 *   and the RPM, gear and Speed readings share one vertical axis.
 * - Right telemetry panel: 6 reorderable rows + classic-colour segmented fuel bar + 4 OEM
 *   witnesses, with every row's bottom silver-to-crimson divider extending flush to the
 *   angled left edge of the panel.
 */
@Composable
internal fun SportRsHomeLayout(
    state: HomeState,
    actions: HomeActions,
    slots: HomeSlots,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val microMesh = rememberMicroPerfBrush()

    BoxWithConstraints(modifier.fillMaxSize().background(tokens.background)) {
        val w = maxWidth
        val h = maxHeight
        val headerHeight = h * RS_HEADER_HEIGHT
        val leftTipW = w * RS_LEFT_TIP_WIDTH
        val leftOuterW = w * RS_LEFT_OUTER_WIDTH
        val rightTipW = w * RS_RIGHT_TIP_WIDTH
        val rightOuterW = w * RS_RIGHT_OUTER_WIDTH
        val apexRadius = h * .055f

        val mapViewport = remember(leftTipW, rightTipW) {
            MapViewportSpec(obscuredLeft = leftTipW, obscuredRight = rightTipW)
        }
        val overlayPadding = remember(leftTipW, rightTipW) {
            PaddingValues(start = leftTipW, end = rightTipW)
        }

        Column(Modifier.fillMaxSize()) {
            SportRsTopBar(
                state = state,
                actions = actions,
                h = h,
                barHeight = headerHeight,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeight)
                    .startupContentAlpha(state)
                    .zIndex(3f),
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Full-width panoramic map seated underneath the angled titanium cockpit wings.
                slots.map(Modifier.fillMaxSize(), mapViewport)
                StartupMapCover(state)
                slots.mapOverlay(this, overlayPadding)

                // Left angled wing: mirrored RPM & Speed boomerangs + large readings + RS gear.
                SportRsLeftCluster(
                    state = state,
                    h = h,
                    outerWidth = leftOuterW,
                    tipWidth = leftTipW,
                    apexRadius = apexRadius,
                    microMesh = microMesh,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(leftTipW)
                        .fillMaxHeight()
                        .zIndex(2f),
                )

                // Right angled wing: telemetry rows with edge-to-edge bottom dividers, fuel & witnesses.
                SportRsRightTelemetry(
                    state = state,
                    actions = actions,
                    h = h,
                    outerWidth = rightOuterW,
                    tipWidth = rightTipW,
                    apexRadius = apexRadius,
                    microMesh = microMesh,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(rightTipW)
                        .fillMaxHeight()
                        .startupContentAlpha(state)
                        .zIndex(2f),
                )
            }
        }
    }
}

/** Seamless pure-black OEM header using the untouched standard HomeCommandGroup icons. */
@Composable
private fun SportRsTopBar(
    state: HomeState,
    actions: HomeActions,
    h: Dp,
    barHeight: Dp,
    modifier: Modifier,
) {
    val tokens = LocalHomeTokens.current
    val textSize = (h.value * .038f).sp
    val commandMetrics = CommandMetrics(
        buttonSize = barHeight * .84f,
        iconSize = barHeight * .58f,
    )
    Box(
        modifier
            .background(tokens.chrome)
            .drawBehind {
                drawLine(
                    Color(0xFF283038),
                    Offset(0f, size.height - 1.dp.toPx()),
                    Offset(size.width, size.height - 1.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(horizontal = RsEdgePadding),
    ) {
        Row(
            Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.time.value,
                color = tokens.content,
                fontSize = textSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds(textSize),
            )
            Box(
                Modifier
                    .padding(horizontal = 12.dp)
                    .width(1.dp)
                    .height(barHeight * .38f)
                    .background(Color.White.copy(alpha = .24f)),
            )
            Text(
                state.date.value,
                color = tokens.content.copy(alpha = .86f),
                fontSize = (h.value * .033f).sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds((h.value * .033f).sp),
            )
        }
        Box(Modifier.align(Alignment.Center)) {
            HomeCommandGroup(state, actions, commandMetrics, ReorderAxis.HORIZONTAL, dividers = false)
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            OutsideTemperatureWithIcon(state, textSize, barHeight * .44f)
        }
    }
}

/**
 * Left RS wing ('>' shape). Every piece derives from the wing outline:
 * - Two mirrored boomerang gauges run parallel to the frame. Both start at the waist; RPM
 *   climbs the bevel and turns along the header, speed goes down it and along the bottom edge.
 * - RPM reading, gear plaque with its shift lights and speed reading share one vertical axis.
 */
@Composable
private fun SportRsLeftCluster(
    state: HomeState,
    h: Dp,
    outerWidth: Dp,
    tipWidth: Dp,
    apexRadius: Dp,
    microMesh: ShaderBrush,
    modifier: Modifier,
) {
    val rpmFraction = animatedGaugeFraction(state.rpm, RPM_SCALE_MAX, rpm = true)
    val speedFraction = animatedGaugeFraction(state.speed, SPEED_DIAL_MAX_KMH, rpm = false)
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC) }
    }
    val bandPaint = remember { ComposePaint().apply { isAntiAlias = false } }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val geometry = remember(widthPx, heightPx, outerWidth, tipWidth, apexRadius, density) {
            with(density) {
                RsClusterGeometry(
                    width = widthPx,
                    height = heightPx,
                    outerPx = outerWidth.toPx(),
                    tipPx = tipWidth.toPx(),
                    apexRadiusPx = apexRadius.toPx(),
                    bevelHalfPx = RsBevelWidth.toPx() / 2f,
                    startPx = RsEdgePadding.toPx(),
                )
            }
        }

        Spacer(
            Modifier.fillMaxSize().drawBehind {
                // Soft drop shadow cast onto the map edge.
                drawPath(
                    geometry.bevelEdge,
                    Color.Black.copy(alpha = .55f),
                    style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                // Obsidian panel surface + subtle micro-perforation texture.
                drawPath(
                    geometry.wingFill,
                    Brush.radialGradient(
                        listOf(RsObsidianTop, RsObsidianMid, RsObsidianEdge),
                        center = Offset(size.width * .56f, size.height * .50f),
                        radius = size.height * .65f,
                    ),
                )
                drawPath(geometry.wingFill, microMesh, alpha = .22f)
                drawBrushedBevel(geometry.bevelEdge, size.height)

                val startup = state.startupProgress.value
                val gaugeAlpha = startup?.let { (it / .45f).coerceIn(0f, 1f) } ?: 1f
                if (gaugeAlpha > 0f) {
                    drawRsGauge(geometry.rpmGauge, rpmFraction.value, RsRpmLabels, bandPaint, labelPaint, gaugeAlpha)
                    drawRsGauge(geometry.speedGauge, speedFraction.value, RsSpeedLabels, bandPaint, labelPaint, gaugeAlpha)
                }
                val moduleAlpha = oemStartupPresentation(startup).dialOutlineAlpha
                if (moduleAlpha > 0f) drawRsGearModule(geometry, state.rpm.value, moduleAlpha)
            },
        )

        val rpmValue = state.rpm.value
        RsZone(geometry.rpmZone, Modifier.startupOutlineAlpha(state.startupProgress)) {
            SportRsBigReading(
                value = rpmValue.toString(),
                unit = "rpm",
                valueSize = (h.value * .098f).sp,
                unitSize = (h.value * .030f).sp,
                highlightRed = rpmValue >= RPM_RED_ZONE_START,
            )
        }
        RsZone(geometry.gearZone, Modifier.startupOutlineAlpha(state.startupProgress)) {
            val gearSize = (h.value * .068f).sp
            Text(
                text = state.gear.value,
                color = Color.White,
                fontSize = gearSize,
                lineHeight = gearSize,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds(gearSize),
            )
        }
        RsZone(geometry.speedZone, Modifier.startupOutlineAlpha(state.startupProgress)) {
            SportRsBigReading(
                value = formatDialValue(state.speed.value, DialType.SPEED),
                unit = "km/h",
                valueSize = (h.value * .123f).sp,
                unitSize = (h.value * .032f).sp,
                highlightRed = false,
            )
        }
    }
}

private const val RPM_RED_ZONE_START = 4500

/** Places its centred content on a rectangle of the wing given in pixels. */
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

@Composable
private fun SportRsBigReading(
    value: String,
    unit: String,
    valueSize: TextUnit,
    unitSize: TextUnit,
    highlightRed: Boolean,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = if (highlightRed) RsRedBright else Color.White,
            fontSize = valueSize,
            lineHeight = valueSize,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            fontFamily = LocalHomeTokens.current.numberFamily,
            maxLines = 1,
            style = TightTextStyle,
            modifier = Modifier.capHeightBounds(valueSize),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = unit,
            color = RsUnitSilver,
            fontSize = unitSize,
            lineHeight = unitSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            style = TightTextStyle,
            modifier = Modifier.capHeightBounds(unitSize),
        )
    }
}

/**
 * Right RS wing ('<' shape):
 * - 6 reorderable telemetry rows + classic segmented fuel bar + 4 OEM witnesses.
 * - Clipped cleanly to the angled '<' wing so every row's bottom silver→crimson divider
 *   extends flush all the way to the left angled edge of the right panel!
 */
@Composable
private fun SportRsRightTelemetry(
    state: HomeState,
    actions: HomeActions,
    h: Dp,
    outerWidth: Dp,
    tipWidth: Dp,
    apexRadius: Dp,
    microMesh: ShaderBrush,
    modifier: Modifier,
) {
    val order = state.footerBlockOrder.value
    val dataItems = remember(order) { order.filterNot(RsBottomBlocks::contains) }
    val bottomItems = remember(order) { order.filter(RsBottomBlocks::contains) }
    val dataSizes = remember { mutableStateMapOf<FooterBlockItem, Int>() }
    val bottomSizes = remember { mutableStateMapOf<FooterBlockItem, Int>() }
    val contentStartPad = (tipWidth - outerWidth) + 14.dp
    val contentEndPad = 18.dp
    val labelSize = (h.value * .026f).sp
    val valueSize = (h.value * .042f).sp
    val unitSize = (h.value * .026f).sp
    val clipShape = remember(outerWidth, tipWidth, apexRadius) {
        SportRsRightWingShape(outerWidth, tipWidth, apexRadius)
    }

    Box(modifier) {
        // Cast shadow onto the map outside the '<' bevel.
        Canvas(Modifier.fillMaxSize()) {
            val bevelEdge = buildRightBevelPath(size.width, size.height, outerWidth.toPx(), tipWidth.toPx(), apexRadius.toPx())
            drawPath(
                bevelEdge,
                Color.Black.copy(alpha = .55f),
                style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // Clipped right panel interior: obsidian texture + all rows with edge-to-edge bottom dividers!
        Box(
            Modifier
                .fillMaxSize()
                .clip(clipShape)
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(RsObsidianTop, RsObsidianMid, RsObsidianEdge),
                            center = Offset(size.width * .44f, size.height * .50f),
                            radius = size.height * .65f,
                        ),
                    )
                    drawRect(microMesh, alpha = .22f)
                },
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = h * .032f, bottom = h * .022f),
            ) {
                // 6 reorderable telemetry rows.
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
                                SportRsTelemetryRow(
                                    item = item,
                                    state = state,
                                    actions = actions,
                                    startPad = contentStartPad,
                                    endPad = contentEndPad,
                                    labelSize = labelSize,
                                    valueSize = valueSize,
                                    unitSize = unitSize,
                                )
                            }
                        }
                    }
                }

                // Bottom fuel & witnesses (swappable with long press).
                Column(Modifier.weight(2.25f).fillMaxWidth()) {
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
                                        .then(if (!isLast) Modifier.rsFullWidthBottomDivider(contentEndPad) else Modifier)
                                        .padding(start = contentStartPad, end = contentEndPad),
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

        // 3D brushed-titanium '<' metallic bevel drawn crisply on top of the clipped edge.
        Canvas(Modifier.fillMaxSize()) {
            val bevelEdge = buildRightBevelPath(size.width, size.height, outerWidth.toPx(), tipWidth.toPx(), apexRadius.toPx())
            drawBrushedBevel(bevelEdge, size.height)
        }
    }
}

/** Single right-column telemetry row whose bottom divider runs flush to the panel's left '<' edge. */
@Composable
private fun SportRsTelemetryRow(
    item: FooterBlockItem,
    state: HomeState,
    actions: HomeActions,
    startPad: Dp,
    endPad: Dp,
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
            .rsFullWidthBottomDivider(endPad)
            .padding(start = startPad, end = endPad),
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

/**
 * Draws the row's bottom divider from x = 0 (clipped cleanly against the angled '<' left edge)
 * to right - endPad, transitioning from brushed titanium silver into subtle Audi Sport crimson.
 */
private fun Modifier.rsFullWidthBottomDivider(endPad: Dp): Modifier = drawBehind {
    val y = size.height - 1.dp.toPx()
    val rightX = size.width - endPad.toPx()
    drawLine(
        brush = Brush.horizontalGradient(
            0f to Color(0xFF55606C).copy(alpha = .75f),
            .62f to Color(0xFF55606C).copy(alpha = .58f),
            .84f to RsRed.copy(alpha = .72f),
            1f to RsRed.copy(alpha = .92f),
            startX = 0f,
            endX = rightX,
        ),
        start = Offset(0f, y),
        end = Offset(rightX, y),
        strokeWidth = 1.25.dp.toPx(),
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

// --- Wing shapes, bevels & micro-perforation texture ---

private class SportRsRightWingShape(
    private val outerWidth: Dp,
    private val tipWidth: Dp,
    private val apexRadius: Dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        with(density) {
            Outline.Generic(
                buildRightWingPath(size.width, size.height, outerWidth.toPx(), tipWidth.toPx(), apexRadius.toPx()),
            )
        }
}

private fun buildLeftBevelPath(height: Float, outerPx: Float, tipPx: Float, radiusPx: Float): Path {
    val midY = height * .50f
    val dx = tipPx - outerPx
    val dy = midY
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val t = (radiusPx / len).coerceIn(.02f, .35f)
    val beforeApex = Offset(tipPx - dx * t, midY - dy * t)
    val afterApex = Offset(tipPx - dx * t, midY + dy * t)
    return Path().apply {
        moveTo(outerPx, 0f)
        lineTo(beforeApex.x, beforeApex.y)
        quadraticTo(tipPx, midY, afterApex.x, afterApex.y)
        lineTo(outerPx, height)
    }
}

private fun buildLeftWingPath(width: Float, height: Float, outerPx: Float, tipPx: Float, radiusPx: Float): Path =
    buildLeftBevelPath(height, outerPx, tipPx, radiusPx).apply {
        lineTo(0f, height)
        lineTo(0f, 0f)
        close()
    }

private fun buildRightBevelPath(width: Float, height: Float, outerPx: Float, tipPx: Float, radiusPx: Float): Path {
    val startX = width - outerPx
    val apexX = width - tipPx
    val midY = height * .50f
    val dx = startX - apexX
    val dy = midY
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val t = (radiusPx / len).coerceIn(.02f, .35f)
    val beforeApex = Offset(apexX + dx * t, midY - dy * t)
    val afterApex = Offset(apexX + dx * t, midY + dy * t)
    return Path().apply {
        moveTo(startX, 0f)
        lineTo(beforeApex.x, beforeApex.y)
        quadraticTo(apexX, midY, afterApex.x, afterApex.y)
        lineTo(startX, height)
    }
}

private fun buildRightWingPath(width: Float, height: Float, outerPx: Float, tipPx: Float, radiusPx: Float): Path =
    buildRightBevelPath(width, height, outerPx, tipPx, radiusPx).apply {
        lineTo(width, height)
        lineTo(width, 0f)
        close()
    }

private fun DrawScope.drawBrushedBevel(edge: Path, height: Float) {
    val metallic = Brush.verticalGradient(
        0f to RsTitaniumDark,
        .18f to RsTitaniumBright,
        .42f to RsTitaniumMid,
        .50f to RsTitaniumBright,
        .58f to RsTitaniumMid,
        .82f to RsTitaniumBright,
        1f to RsTitaniumDark,
        startY = 0f,
        endY = height,
    )
    drawPath(edge, Color(0xFF0A0C0F), style = Stroke(RsBevelWidth.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
    drawPath(edge, metallic, style = Stroke(5.5.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
    drawPath(edge, Color.White.copy(alpha = .45f), style = Stroke(1.1.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
}

/** Cached tiny 6x6dp micro-perforation dot texture giving Audi Sport satin depth. */
@Composable
private fun rememberMicroPerfBrush(): ShaderBrush {
    val cell = with(LocalDensity.current) { 5.dp.toPx().toInt().coerceAtLeast(4) }
    return remember(cell) {
        val tile = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
        val dotDark = Color(0xFF020304).toArgb()
        val dotLight = Color(0xFF28303A).toArgb()
        val c1x = cell / 2
        val c1y = cell / 2
        val c2x = cell + cell / 2
        val c2y = cell + cell / 2
        for (px in 0 until tile.width) {
            for (py in 0 until tile.height) {
                val d1 = hypot((px - c1x).toFloat(), (py - c1y).toFloat())
                val d2 = hypot((px - c2x).toFloat(), (py - c2y).toFloat())
                val d = minOf(d1, d2)
                if (d < cell * .24f) {
                    tile.setPixel(px, py, dotDark)
                } else if (d < cell * .34f && py > c1y) {
                    tile.setPixel(px, py, dotLight)
                }
            }
        }
        ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

// --- Left wing geometry: framed boomerang gauges, gear plaque & shift lights ---

/** Shaders of the glow under one stretch of contour: along the header, round the elbow and along the bevel. */
private class RsBandShaders(val first: Shader, val corner: Shader, val second: Shader)

/**
 * One boomerang gauge. Its bar runs at a constant distance from the frame: an arm along the
 * header (or the bottom edge), a round elbow and an arm along the bevel. The glow under the bar
 * fades towards the wing, so the gauge has no inner edge and no inner corner.
 *
 * The scale starts at the waist, where both gauges are closest, and grows away from it. Scale
 * positions are lengths along the bar measured from that end.
 *
 * Built for the upper gauge; [mirror] flips it onto the lower half.
 */
private class RsGauge(
    startX: Float,
    private val edgeY: Float,
    cornerX: Float,
    endY: Float,
    run: Float,
    lean: Float,
    private val height: Float,
    private val mirror: Boolean,
    redFrom: Float?,
) {
    /** Thickness of the bar and depth of the glow under it. */
    val bar = height * RS_GAUGE_BAR
    val glow = height * RS_GAUGE_GLOW
    private val radius = height * RS_GAUGE_ELBOW
    private val turn = acos(run * lean)
    private val trim = radius * tan(turn / 2f)
    private val firstLength = cornerX - trim - startX
    private val arcLength = radius * turn
    private val secondLength = (endY - edgeY) / lean - trim
    val length = firstLength + arcLength + secondLength
    val redStart = redFrom?.let { it * length } ?: Float.MAX_VALUE
    val hasRedZone = redFrom != null

    private val startX = startX
    private val centerX = cornerX - trim
    private val centerY = edgeY + radius
    private val secondX = cornerX + run * lean * trim
    private val secondY = edgeY + lean * trim
    private val secondDirection = Offset(run * lean, lean)
    private val secondNormal = Offset(-lean, run * lean)
    private val sign = if (mirror) -1f else 1f

    private val scratch = Path()
    private val measure = PathMeasure()

    val contour = Path().apply {
        val from = place(startX, edgeY)
        val center = place(centerX, centerY)
        val end = point(0f)
        moveTo(from.x, from.y)
        arcTo(
            Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius),
            startAngleDegrees = sign * -90f,
            sweepAngleDegrees = sign * degrees(turn),
            forceMoveTo = false,
        )
        lineTo(end.x, end.y)
    }

    /** Stretches of the bar outside and inside the red zone, drawn dim under the lit part. */
    val idleBar = Path().also { segment(0f, min(redStart, length), it) }
    val redBar = Path().also { if (hasRedZone) segment(redStart, length, it) }

    val tickFrom: List<Offset>
    val tickTo: List<Offset>
    val labelAt: List<Offset>
    val labelRight: List<Boolean>
    val labelSize = height * .0314f

    init {
        val from = ArrayList<Offset>(RS_GAUGE_TICKS + 1)
        val to = ArrayList<Offset>(RS_GAUGE_TICKS + 1)
        val labels = ArrayList<Offset>()
        val right = ArrayList<Boolean>()
        for (index in 0..RS_GAUGE_TICKS) {
            val distance = length * index / RS_GAUGE_TICKS
            val point = point(distance)
            val normal = normal(distance)
            val reach = when {
                index % RS_GAUGE_MAJOR == 0 -> RS_GAUGE_MAJOR_REACH
                index % (RS_GAUGE_MAJOR / 2) == 0 -> .019f
                else -> .012f
            }
            from += point + normal * (bar / 2f)
            to += point + normal * (bar / 2f + height * reach)
            if (index % RS_GAUGE_MAJOR == 0) {
                // Beside the bevel the figure ends where its tick points; elsewhere it sits under it.
                val beside = normal.x < -.7f
                labels += point + normal * (height * if (beside) .044f else .058f)
                right += beside
            }
        }
        tickFrom = from
        tickTo = to
        labelAt = labels
        labelRight = right
    }

    val idle = shaders(Color.White, .12f)
    val lit = shaders(Color.White, .72f)
    val redIdle = shaders(RsRed, .38f)
    val redLit = shaders(RsRedBright, .90f)

    private fun place(x: Float, y: Float) = Offset(x, if (mirror) height - y else y)

    /** Point of the bar at [position] of the scale. */
    fun point(position: Float): Offset {
        val distance = length - position
        return when {
            distance <= firstLength -> place(startX + distance, edgeY)
            distance <= firstLength + arcLength -> {
                val angle = (distance - firstLength) / radius
                place(centerX + radius * sin(angle), centerY - radius * cos(angle))
            }
            else -> {
                val along = distance - firstLength - arcLength
                place(secondX + secondDirection.x * along, secondY + secondDirection.y * along)
            }
        }
    }

    /** Unit normal of the bar at [position] of the scale, pointing into the wing. */
    fun normal(position: Float): Offset {
        val distance = length - position
        val normal = when {
            distance <= firstLength -> Offset(0f, 1f)
            distance <= firstLength + arcLength -> {
                val angle = (distance - firstLength) / radius
                Offset(-sin(angle), cos(angle))
            }
            else -> secondNormal
        }
        return if (mirror) Offset(normal.x, -normal.y) else normal
    }

    /** Copies the bar between two positions of the scale into [into] and returns it. */
    fun segment(from: Float, to: Float, into: Path = scratch): Path {
        into.rewind()
        measure.setPath(contour, false)
        // The path is drawn from the far end towards the waist.
        measure.getSegment(length - to.coerceIn(0f, length), length - from.coerceIn(0f, length), into, true)
        return into
    }

    /**
     * Fills the glow between two positions of the scale. The pieces are drawn without
     * antialiasing so they meet without seams; the bar and the needle cover their only hard edges.
     */
    fun drawBand(canvas: Canvas, from: Float, to: Float, shaders: RsBandShaders, paint: ComposePaint) {
        val start = length - to.coerceIn(0f, length)
        val end = length - from.coerceIn(0f, length)
        if (end <= start) return
        val elbowStart = firstLength
        val elbowEnd = firstLength + arcLength
        if (start < elbowStart) {
            paint.shader = shaders.first
            canvas.drawPath(quad(start, min(end, elbowStart)), paint)
        }
        if (end > elbowStart && start < elbowEnd) {
            val arcFrom = max(start, elbowStart)
            val arcTo = min(end, elbowEnd)
            val center = place(centerX, centerY)
            paint.shader = shaders.corner
            canvas.drawArc(
                center.x - radius,
                center.y - radius,
                center.x + radius,
                center.y + radius,
                sign * (degrees((arcFrom - elbowStart) / radius) - 90f),
                sign * degrees((arcTo - arcFrom) / radius),
                true,
                paint,
            )
        }
        if (end > elbowEnd) {
            paint.shader = shaders.second
            canvas.drawPath(quad(max(start, elbowEnd), end), paint)
        }
    }

    /** Strip of glow between two distances from the far end of the bar. */
    private fun quad(from: Float, to: Float): Path {
        val a = point(length - from)
        val b = point(length - to)
        val c = b + normal(length - to) * glow
        val d = a + normal(length - from) * glow
        return scratch.apply {
            rewind()
            moveTo(a.x, a.y)
            lineTo(b.x, b.y)
            lineTo(c.x, c.y)
            lineTo(d.x, d.y)
            close()
        }
    }

    /** Light that is strongest on the bar and gone one [glow] into the wing. */
    private fun shaders(color: Color, strength: Float): RsBandShaders {
        val full = color.copy(alpha = strength)
        val soft = color.copy(alpha = strength * .36f)
        val clear = color.copy(alpha = 0f)
        val linear = listOf(full, soft, clear)
        val stops = listOf(0f, RS_GAUGE_GLOW_KNEE, 1f)
        val first = place(startX, edgeY)
        val second = place(secondX, secondY)
        val inside = (radius - glow) / radius
        return RsBandShaders(
            first = LinearGradientShader(first, first + normal(length) * glow, linear, stops),
            corner = RadialGradientShader(
                place(centerX, centerY),
                radius,
                listOf(clear, clear, soft, full),
                listOf(0f, inside, (radius - glow * RS_GAUGE_GLOW_KNEE) / radius, 1f),
            ),
            second = LinearGradientShader(second, second + normal(0f) * glow, linear, stops),
        )
    }
}

private fun degrees(radians: Float) = radians * 180f / PI.toFloat()

/**
 * Geometry of the left wing in its own pixels. Every piece derives from the wing outline: the
 * gauges follow the frame at a constant distance, start under the clock of the header and end
 * level with the edges of the gear plaque, and the readings share one vertical axis.
 */
private class RsClusterGeometry(
    width: Float,
    height: Float,
    outerPx: Float,
    tipPx: Float,
    apexRadiusPx: Float,
    bevelHalfPx: Float,
    startPx: Float,
) {
    val wingFill = buildLeftWingPath(width, height, outerPx, tipPx, apexRadiusPx)
    val bevelEdge = buildLeftBevelPath(height, outerPx, tipPx, apexRadiusPx)

    private val midY = height / 2f
    // Horizontal run of the bevel per vertical pixel, and the cosine of its lean.
    private val run = (tipPx - outerPx) / midY
    private val lean = 1f / hypot(1f, run)
    private val edge = bevelHalfPx + height * RS_GAUGE_FRAME_GAP
    private val plaqueHeight = height * RS_PLAQUE_HEIGHT

    private val axisX = width * RS_AXIS
    private val plaqueWidth = height * .231f
    private val ledHeight = height * .033f
    private val ledTop = midY - plaqueHeight / 2f - height * .014f - ledHeight
    private val ledShift = RS_SLANT * (midY - ledTop - ledHeight / 2f)
    private val readingTop = edge + height * .106f

    val rpmGauge = gauge(startPx, outerPx, height, mirror = false, redFrom = RPM_RED_ZONE_FRACTION)
    val speedGauge = gauge(startPx, outerPx, height, mirror = true, redFrom = null)

    val plaque = slanted(axisX, midY - plaqueHeight / 2f, plaqueWidth, plaqueHeight)
    val rhombus = slanted(
        axisX + plaqueWidth / 2f + plaqueHeight * .30f,
        midY - plaqueHeight * .23f,
        plaqueHeight * .175f,
        plaqueHeight * .46f,
    )
    val ledHousing = slanted(axisX + ledShift, ledTop, plaqueWidth, ledHeight)
    val ledRadius = ledHeight * .23f
    val ledCenters = List(RS_SHIFT_LIGHTS) { index ->
        Offset(
            axisX + ledShift + (index - (RS_SHIFT_LIGHTS - 1) / 2f) * plaqueWidth * .0935f,
            ledTop + ledHeight / 2f,
        )
    }

    val rpmZone = Rect(0f, readingTop, axisX * 2f, ledTop)
    val gearZone = Rect(axisX - plaqueWidth / 2f, midY - plaqueHeight / 2f, axisX + plaqueWidth / 2f, midY + plaqueHeight / 2f)
    val speedZone = Rect(0f, midY + plaqueHeight / 2f, axisX * 2f, height - readingTop)

    private fun gauge(startPx: Float, outerPx: Float, height: Float, mirror: Boolean, redFrom: Float?) = RsGauge(
        startX = startPx,
        edgeY = edge,
        // The contour is the upper bevel moved [edge] into the wing.
        cornerX = outerPx + run * edge - edge / lean,
        // Both gauges end level with the top and bottom edges of the gear plaque.
        endY = midY - plaqueHeight / 2f,
        run = run,
        lean = lean,
        height = height,
        mirror = mirror,
        redFrom = redFrom,
    )

    /** Parallelogram leaning like the italic figures, centred on [centerX]. */
    private fun slanted(centerX: Float, top: Float, width: Float, height: Float): Path {
        val shift = RS_SLANT * height / 2f
        return Path().apply {
            moveTo(centerX - width / 2f + shift, top)
            lineTo(centerX + width / 2f + shift, top)
            lineTo(centerX + width / 2f - shift, top + height)
            lineTo(centerX - width / 2f - shift, top + height)
            close()
        }
    }
}

private fun Color.faded(alpha: Float) = copy(alpha = this.alpha * alpha)

/** Glow, scale, bar, needle and figures of one gauge. */
private fun DrawScope.drawRsGauge(
    gauge: RsGauge,
    fraction: Float,
    labels: List<String>,
    bandPaint: ComposePaint,
    textPaint: Paint,
    alpha: Float,
) {
    val reach = fraction.coerceIn(0f, 1f) * gauge.length
    val redStart = gauge.redStart
    val inRed = reach > redStart

    // 1. Light under the bar: faint over the whole scale, strong up to the reading.
    bandPaint.alpha = alpha
    drawIntoCanvas { canvas ->
        gauge.drawBand(canvas, 0f, redStart, gauge.idle, bandPaint)
        gauge.drawBand(canvas, redStart, gauge.length, gauge.redIdle, bandPaint)
        gauge.drawBand(canvas, 0f, min(reach, redStart), gauge.lit, bandPaint)
        gauge.drawBand(canvas, redStart, reach, gauge.redLit, bandPaint)
    }

    // 2. Fine scale hanging from the bar.
    val minor = 1.dp.toPx()
    val major = 1.8.dp.toPx()
    for (index in 0..RS_GAUGE_TICKS) {
        val position = gauge.length * index / RS_GAUGE_TICKS
        val reached = position <= reach + .5f
        val color = when {
            position >= redStart - .5f -> if (reached) RsRedBright else RsRedDim.copy(alpha = .80f)
            reached -> Color.White
            else -> Color.White.copy(alpha = .46f)
        }
        drawLine(
            color.faded(alpha),
            gauge.tickFrom[index],
            gauge.tickTo[index],
            strokeWidth = if (index % (RS_GAUGE_MAJOR / 2) == 0) major else minor,
        )
    }

    // 3. Bar: titanium at rest, lit with a halo up to the reading.
    val bar = Stroke(gauge.bar)
    val halo = Stroke(gauge.bar * 2.6f)
    drawPath(gauge.idleBar, RsTitaniumMid.faded(.42f * alpha), style = bar)
    drawPath(gauge.redBar, RsRed.faded(.62f * alpha), style = bar)
    if (reach > 0f) {
        val white = gauge.segment(0f, min(reach, redStart))
        drawPath(white, Color.White.faded(.17f * alpha), style = halo)
        drawPath(white, Color.White.faded(alpha), style = bar)
        if (inRed) {
            val red = gauge.segment(redStart, reach)
            drawPath(red, RsRedBright.faded(.24f * alpha), style = halo)
            drawPath(red, RsRedBright.faded(alpha), style = bar)
        }
    }

    // 4. Needle on the reading: Audi red, white once the bar itself turns red.
    val point = gauge.point(reach)
    val normal = gauge.normal(reach)
    // It stops where the long marks do, short of the figures beside them.
    val from = point - normal * (gauge.bar * 1.3f)
    val to = point + normal * (gauge.bar / 2f + size.height * RS_GAUGE_MAJOR_REACH)
    val needle = if (inRed) Color.White else RsRedBright
    drawLine(needle.faded(.26f * alpha), from, to, strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round)
    drawLine(needle.faded(alpha), from, to, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)

    // 5. Figures beyond the scale.
    textPaint.textSize = gauge.labelSize
    drawIntoCanvas { canvas ->
        labels.forEachIndexed { index, label ->
            val position = gauge.length * index * RS_GAUGE_MAJOR / RS_GAUGE_TICKS
            val reached = position <= reach + .5f
            val color = when {
                position >= redStart - .5f -> if (reached) RsRedBright else RsRedDim
                reached -> Color.White
                else -> RsScaleSilver
            }
            val at = gauge.labelAt[index]
            textPaint.color = color.faded(alpha).toArgb()
            textPaint.textAlign = if (gauge.labelRight[index]) Paint.Align.RIGHT else Paint.Align.CENTER
            canvas.nativeCanvas.drawText(label, at.x, at.y + gauge.labelSize * CAP_HEIGHT_RATIO / 2f, textPaint)
        }
    }
}

/** Shift lights in their housing, the gear plaque under them and the RS rhombus beside it. */
private fun DrawScope.drawRsGearModule(geometry: RsClusterGeometry, rpm: Int, alpha: Float) {
    drawPath(geometry.ledHousing, Color(0xFF050709).faded(alpha))
    drawPath(geometry.ledHousing, RsTitaniumMid.faded(.38f * alpha), style = Stroke(.8.dp.toPx()))
    // Progressive activation from 2400 rpm up to the limiter.
    val activeCount = if (rpm < 2400) 0 else (((rpm - 2400) / 320f).toInt() + 1).coerceIn(0, RS_SHIFT_LIGHTS)
    val radius = geometry.ledRadius
    geometry.ledCenters.forEachIndexed { index, center ->
        val ledColor = when {
            index < 4 -> Color(0xFF22D366)
            index < 7 -> Color(0xFFF59E0B)
            else -> RsRedBright
        }
        if (index < activeCount) {
            drawCircle(ledColor.faded(.34f * alpha), radius * 1.7f, center)
            drawCircle(ledColor.faded(alpha), radius, center)
            drawCircle(
                Color.White.faded(.55f * alpha),
                radius * .34f,
                Offset(center.x - radius * .24f, center.y - radius * .24f),
            )
        } else {
            // A dim coloured lens keeps the strip readable as shift lights at idle.
            drawCircle(ledColor.faded(.30f * alpha), radius, center)
        }
    }

    drawPath(
        geometry.plaque,
        Brush.verticalGradient(listOf(Color(0xFF281014), Color(0xFF14090B))),
        alpha = alpha,
    )
    drawPath(geometry.plaque, RsRed.faded(alpha), style = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round))
    drawPath(geometry.rhombus, RsRedBright.faded(alpha))
}
