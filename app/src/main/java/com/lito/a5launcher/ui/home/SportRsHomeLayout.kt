package com.lito.a5launcher.ui.home

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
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
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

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

private val RsBottomBlocks = setOf(FooterBlockItem.FUEL, FooterBlockItem.WITNESSES)

/**
 * Sport RS (Audi Virtual Cockpit Performance) layout:
 *
 * - Pure black seamless OEM header keeping the exact standard launcher icons untouched.
 * - Large panoramic central map (~58% width × ~89% height) framed by 3D brushed-titanium
 *   V-shaped angular bevels ('>' on the left, '<' on the right).
 * - Left cluster: vertically mirrored twin Audi RS boomerang gauges (RPM 0–6 with redline
 *   from 4.500 and progressive shift-lights LEDs on top; Speed 0–240 mirrored below), with
 *   large RPM and Speed readings each seated in its own gauge zone and the crimson-bordered
 *   RS gear badge centered in the waist between them.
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
            .padding(horizontal = 26.dp),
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
 * Left RS wing ('>' shape):
 * - Upper boomerang: RPM 0..6 (redline 4.5..6) + shift-lights LEDs + large RPM readout.
 * - Center waist: slanted red-bordered RS Gear plaque + tilted crimson rhombus.
 * - Lower boomerang (exact vertical mirror): Speed 0..240 + large Speed readout.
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
    val rpmValue = state.rpm.value
    val speedText = formatDialValue(state.speed.value, DialType.SPEED)
    val gearText = state.gear.value
    val startupProgress = state.startupProgress.value

    Box(modifier) {
        // Metallic V-wing shell, micro-perforated obsidian fill, twin mirrored boomerangs & shift-lights.
        Canvas(Modifier.fillMaxSize()) {
            val outerPx = outerWidth.toPx()
            val tipPx = tipWidth.toPx()
            val radiusPx = apexRadius.toPx()

            val wingFill = buildLeftWingPath(size.width, size.height, outerPx, tipPx, radiusPx)
            val bevelEdge = buildLeftBevelPath(size.height, outerPx, tipPx, radiusPx)

            // Soft drop shadow cast onto the map edge.
            drawPath(
                bevelEdge,
                Color.Black.copy(alpha = .55f),
                style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // Obsidian panel surface + subtle micro-perforation texture.
            drawPath(
                wingFill,
                Brush.radialGradient(
                    listOf(RsObsidianTop, RsObsidianMid, RsObsidianEdge),
                    center = Offset(size.width * .56f, size.height * .50f),
                    radius = size.height * .65f,
                ),
            )
            drawPath(wingFill, microMesh, alpha = .22f)

            // 3D brushed-titanium metallic V-bevel along the right edge.
            drawBrushedBevel(bevelEdge, size.height)

            // Startup reveal factor for gauges.
            val gaugeAlpha = startupProgress?.let { (it / .45f).coerceIn(0f, 1f) } ?: 1f
            if (gaugeAlpha > 0f) {
                val railThickness = size.width * .076f
                val cornerRadius = size.width * .142f
                val leftMargin = size.width * .072f
                val midY = size.height * .50f
                val waistHalfGap = size.height * .038f
                val topArmY = size.height * .126f
                val bottomArmY = size.height - topArmY
                val elbowX = size.width * .268f
                val rightArmEndX = outerPx - size.width * .085f

                // 10 progressive shift-lights LEDs centered above the upper RPM horizontal arm.
                drawRsShiftLights(
                    startX = elbowX + size.width * .03f,
                    endX = rightArmEndX - size.width * .01f,
                    centerY = size.height * .054f,
                    rpm = rpmValue,
                    alpha = gaugeAlpha,
                )

                // UPPER BOOMERANG: RPM 0..6 (with RS crimson redline from 4.5 to 6).
                val rpmGeom = BoomerangTrack(
                    start = Offset(leftMargin, midY - waistHalfGap),
                    elbow = Offset(elbowX, topArmY),
                    end = Offset(rightArmEndX, topArmY),
                    cornerRadius = cornerRadius,
                    inwardSign = 1f, // inner side is downward/rightward into the upper bay
                )
                drawRsBoomerangGauge(
                    track = rpmGeom,
                    railWidth = railThickness,
                    fraction = rpmFraction.value,
                    redZoneFrom = RPM_RED_ZONE_FRACTION,
                    majorLabels = listOf(
                        0f to "0",
                        1f / 6f to "1",
                        2f / 6f to "2",
                        3f / 6f to "3",
                        4f / 6f to "4",
                        5f / 6f to "5",
                        1f to "6",
                    ),
                    minorDivisions = 12,
                    alpha = gaugeAlpha,
                )

                // LOWER BOOMERANG (EXACT VERTICAL MIRROR): Speed 0..240 km/h.
                val speedGeom = BoomerangTrack(
                    start = Offset(leftMargin, midY + waistHalfGap),
                    elbow = Offset(elbowX, bottomArmY),
                    end = Offset(rightArmEndX, bottomArmY),
                    cornerRadius = cornerRadius,
                    inwardSign = -1f, // inner side is upward/rightward into the lower bay
                )
                drawRsBoomerangGauge(
                    track = speedGeom,
                    railWidth = railThickness,
                    fraction = speedFraction.value,
                    redZoneFrom = null,
                    majorLabels = listOf(
                        0f to "0",
                        60f / SPEED_DIAL_MAX_KMH to "60",
                        120f / SPEED_DIAL_MAX_KMH to "120",
                        180f / SPEED_DIAL_MAX_KMH to "180",
                        1f to "240",
                    ),
                    minorDivisions = 12,
                    alpha = gaugeAlpha,
                )
            }
        }

        // Large RPM reading in the upper boomerang bay, RS Gear plaque in the waist,
        // and large Speed reading in the lower mirrored boomerang bay.
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = tipWidth * .28f,
                    end = tipWidth * .15f,
                    top = h * .165f,
                    bottom = h * .165f,
                )
                .startupOutlineAlpha(state.startupProgress),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // UPPER ZONE: Large RPM reading.
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SportRsBigReading(
                    value = rpmValue.toString(),
                    unit = "rpm",
                    valueSize = (h.value * .092f).sp,
                    unitSize = (h.value * .030f).sp,
                    highlightRed = rpmValue >= RPM_RED_ZONE_START,
                )
            }

            // CENTER WAIST (widest part of the '>' wing): RS red-bordered Gear badge + crimson rhombus.
            SportRsGearPlaque(
                gear = gearText,
                h = h,
                modifier = Modifier.padding(vertical = h * .012f),
            )

            // LOWER ZONE: Large Speed reading.
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SportRsBigReading(
                    value = speedText,
                    unit = "km/h",
                    valueSize = (h.value * .110f).sp,
                    unitSize = (h.value * .032f).sp,
                    highlightRed = false,
                )
            }
        }
    }
}

private const val RPM_RED_ZONE_START = 4500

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
        Spacer(Modifier.height(5.dp))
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

/** Slanted Audi Sport RS gear box with crimson border and tilted RS rhombus accent. */
@Composable
private fun SportRsGearPlaque(gear: String, h: Dp, modifier: Modifier = Modifier) {
    val boxW = h * .175f
    val boxH = h * .096f
    val fontSize = (h.value * .068f).sp
    Box(
        modifier
            .size(width = boxW + h * .034f, height = boxH)
            .drawWithCache {
                val skew = size.height * .26f
                val badgeW = boxW.toPx()
                val pad = 2.dp.toPx()
                val trap = Path().apply {
                    moveTo(skew + pad, pad)
                    lineTo(badgeW - pad, pad)
                    lineTo(badgeW - skew - pad, size.height - pad)
                    lineTo(pad, size.height - pad)
                    close()
                }
                val fill = Brush.verticalGradient(
                    listOf(Color(0xFF281014), Color(0xFF14090B)),
                )
                val border = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round)
                // Signature tilted crimson RS rhombus hugging the right slanted edge.
                val slashW = size.height * .30f
                val slashH = size.height * .46f
                val slashTop = (size.height - slashH) / 2f
                val slashRight = size.width - 1.dp.toPx()
                val slashSkew = slashH * .28f
                val rhombus = Path().apply {
                    moveTo(slashRight - slashW + slashSkew, slashTop)
                    lineTo(slashRight, slashTop)
                    lineTo(slashRight - slashSkew, slashTop + slashH)
                    lineTo(slashRight - slashW, slashTop + slashH)
                    close()
                }
                onDrawBehind {
                    drawPath(trap, fill)
                    drawPath(trap, RsRed, style = border)
                    drawPath(rhombus, RsRedBright)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.width(boxW).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text(
                text = gear,
                color = Color.White,
                fontSize = fontSize,
                lineHeight = fontSize,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                maxLines = 1,
                style = TightTextStyle,
                modifier = Modifier.capHeightBounds(fontSize),
            )
        }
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
    drawPath(edge, Color(0xFF0A0C0F), style = Stroke(8.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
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

// --- Parametric Mirrored Boomerang Gauges & Shift-Lights ---

/**
 * Rounded 2-segment angular boomerang path: diagonal leg from [start] to [elbow],
 * smooth circular arc around [elbow] of radius [cornerRadius], and horizontal leg to [end].
 */
private class BoomerangTrack(
    val start: Offset,
    val elbow: Offset,
    val end: Offset,
    val cornerRadius: Float,
    val inwardSign: Float,
) {
    private val leg1Vec = elbow - start
    private val leg1FullLen = hypot(leg1Vec.x, leg1Vec.y).coerceAtLeast(1f)
    private val u1 = Offset(leg1Vec.x / leg1FullLen, leg1Vec.y / leg1FullLen)
    private val u2 = Offset(1f, 0f)

    // Angle between incoming -u1 and outgoing u2 at the elbow.
    private val trimDist: Float
    private val arcStart: Offset
    private val arcEnd: Offset
    private val arcCenter: Offset
    private val startAngle: Float
    private val sweepAngle: Float
    private val seg1Len: Float
    private val arcLen: Float
    private val seg2Len: Float
    val totalLength: Float

    init {
        val leg2FullLen = (end.x - elbow.x).coerceAtLeast(1f)
        val dot = (-u1.x * u2.x - u1.y * u2.y).coerceIn(-.99f, .99f)
        val interiorAngle = kotlin.math.acos(dot.toDouble()).toFloat()
        val halfAngle = interiorAngle * .5f
        val rawTrim = cornerRadius / kotlin.math.tan(halfAngle.toDouble()).toFloat()
        trimDist = rawTrim.coerceAtMost(minOf(leg1FullLen * .48f, leg2FullLen * .48f))
        val effectiveRadius = trimDist * kotlin.math.tan(halfAngle.toDouble()).toFloat()

        arcStart = Offset(elbow.x - u1.x * trimDist, elbow.y - u1.y * trimDist)
        arcEnd = Offset(elbow.x + u2.x * trimDist, elbow.y + u2.y * trimDist)
        // Normal pointing inward from u2 = (1, 0) is (0, inwardSign).
        arcCenter = Offset(arcEnd.x, arcEnd.y + inwardSign * effectiveRadius)
        startAngle = atan2(arcStart.y - arcCenter.y, arcStart.x - arcCenter.x)
        val endAngle = atan2(arcEnd.y - arcCenter.y, arcEnd.x - arcCenter.x)
        var sweep = endAngle - startAngle
        while (sweep > PI.toFloat()) sweep -= (2.0 * PI).toFloat()
        while (sweep < -PI.toFloat()) sweep += (2.0 * PI).toFloat()
        sweepAngle = sweep

        seg1Len = (leg1FullLen - trimDist).coerceAtLeast(1f)
        arcLen = (kotlin.math.abs(sweepAngle) * effectiveRadius).coerceAtLeast(1f)
        seg2Len = (leg2FullLen - trimDist).coerceAtLeast(1f)
        totalLength = seg1Len + arcLen + seg2Len
    }

    /** Point and unit inward normal at normalized fraction [f] in 0..1 along the boomerang. */
    fun sample(f: Float): Pair<Offset, Offset> {
        val dist = f.coerceIn(0f, 1f) * totalLength
        return when {
            dist <= seg1Len -> {
                val p = Offset(start.x + u1.x * dist, start.y + u1.y * dist)
                // Inward normal for leg1 points to the right (+x) and slightly inward.
                val n = if (inwardSign > 0f) Offset(-u1.y, u1.x) else Offset(u1.y, -u1.x)
                p to n
            }
            dist <= seg1Len + arcLen -> {
                val t = (dist - seg1Len) / arcLen
                val angle = startAngle + sweepAngle * t
                val r = hypot(arcStart.x - arcCenter.x, arcStart.y - arcCenter.y)
                val p = Offset(arcCenter.x + cos(angle) * r, arcCenter.y + sin(angle) * r)
                val n = Offset((arcCenter.x - p.x) / r, (arcCenter.y - p.y) / r)
                p to n
            }
            else -> {
                val d2 = dist - seg1Len - arcLen
                val p = Offset(arcEnd.x + d2, arcEnd.y)
                p to Offset(0f, inwardSign)
            }
        }
    }

    /** Builds a smooth polyline Path along [fromF]..[toF] offset laterally by [normalOffset]. */
    fun buildPath(fromF: Float = 0f, toF: Float = 1f, normalOffset: Float = 0f, steps: Int = 48): Path {
        val a = fromF.coerceIn(0f, 1f)
        val b = toF.coerceIn(a, 1f)
        return Path().apply {
            for (i in 0..steps) {
                val f = a + (b - a) * (i / steps.toFloat())
                val (pt, n) = sample(f)
                val ox = pt.x + n.x * normalOffset
                val oy = pt.y + n.y * normalOffset
                if (i == 0) moveTo(ox, oy) else lineTo(ox, oy)
            }
        }
    }
}

private fun DrawScope.drawRsBoomerangGauge(
    track: BoomerangTrack,
    railWidth: Float,
    fraction: Float,
    redZoneFrom: Float?,
    majorLabels: List<Pair<Float, String>>,
    minorDivisions: Int,
    alpha: Float,
) {
    val fullPath = track.buildPath(0f, 1f)
    val outerRim = track.buildPath(0f, 1f, normalOffset = -railWidth * .54f)
    val innerRim = track.buildPath(0f, 1f, normalOffset = railWidth * .54f)

    // 1. Metallic housing frame + dark recessed channel.
    val chromeBrush = Brush.verticalGradient(
        listOf(RsTitaniumBright.copy(alpha = .92f * alpha), RsTitaniumMid.copy(alpha = .75f * alpha), RsTitaniumBright.copy(alpha = .85f * alpha)),
    )
    drawPath(fullPath, Color(0xFF050709).copy(alpha = alpha), style = Stroke(railWidth + 6.dp.toPx(), cap = StrokeCap.Butt))
    drawPath(fullPath, chromeBrush, style = Stroke(railWidth + 3.6.dp.toPx(), cap = StrokeCap.Butt))
    drawPath(fullPath, Color(0xFF131820).copy(alpha = alpha), style = Stroke(railWidth, cap = StrokeCap.Butt))

    // 2. Crimson RS redline zone (4.5..6 on RPM boomerang).
    if (redZoneFrom != null) {
        val redPath = track.buildPath(redZoneFrom, 1f)
        val redOuter = track.buildPath(redZoneFrom, 1f, normalOffset = -railWidth * .50f)
        val redInner = track.buildPath(redZoneFrom, 1f, normalOffset = railWidth * .50f)
        val inRed = fraction >= redZoneFrom
        drawPath(
            redPath,
            RsRed.copy(alpha = (if (inRed) .46f else .28f) * alpha),
            style = Stroke(railWidth * .88f, cap = StrokeCap.Butt),
        )
        drawPath(redOuter, RsRedBright.copy(alpha = .88f * alpha), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Butt))
        drawPath(redInner, RsRedBright.copy(alpha = .88f * alpha), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Butt))
    }

    // 3. Active illuminated progress fill along the boomerang centerline.
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped > 0.005f) {
        val safeEnd = if (redZoneFrom != null) minOf(clamped, redZoneFrom) else clamped
        val activeNormal = track.buildPath(0f, safeEnd)
        drawPath(
            activeNormal,
            Color.White.copy(alpha = .18f * alpha),
            style = Stroke(railWidth * 1.10f, cap = StrokeCap.Butt),
        )
        drawPath(
            activeNormal,
            Brush.linearGradient(
                listOf(Color(0xFFAAB6C4).copy(alpha = alpha), Color.White.copy(alpha = alpha)),
                start = track.start,
                end = track.end,
            ),
            style = Stroke(railWidth * .72f, cap = StrokeCap.Butt),
        )
        if (redZoneFrom != null && clamped > redZoneFrom) {
            val activeRed = track.buildPath(redZoneFrom, clamped)
            drawPath(
                activeRed,
                RsRedBright.copy(alpha = .32f * alpha),
                style = Stroke(railWidth * 1.15f, cap = StrokeCap.Butt),
            )
            drawPath(
                activeRed,
                RsRedBright.copy(alpha = alpha),
                style = Stroke(railWidth * .76f, cap = StrokeCap.Butt),
            )
        }
        // Crisp luminous tip marker at the leading edge of the bar.
        val (tipPt, tipN) = track.sample(clamped)
        val tipColor = if (redZoneFrom != null && clamped >= redZoneFrom) Color.White else Color.White
        drawLine(
            tipColor.copy(alpha = alpha),
            Offset(tipPt.x - tipN.x * railWidth * .44f, tipPt.y - tipN.y * railWidth * .44f),
            Offset(tipPt.x + tipN.x * railWidth * .44f, tipPt.y + tipN.y * railWidth * .44f),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }

    // 4. Crisp brushed outer/inner bevel highlights.
    drawPath(outerRim, Color.White.copy(alpha = .45f * alpha), style = Stroke(1.dp.toPx()))
    drawPath(innerRim, Color.White.copy(alpha = .28f * alpha), style = Stroke(1.dp.toPx()))

    // 5. Precision scale ticks along the boomerang channel.
    for (i in 0..minorDivisions) {
        val f = i / minorDivisions.toFloat()
        val isMajor = majorLabels.any { kotlin.math.abs(it.first - f) < .02f }
        val (pt, n) = track.sample(f)
        val inRed = redZoneFrom != null && f >= redZoneFrom - .01f
        val tickColor = when {
            inRed -> RsRedBright.copy(alpha = (if (isMajor) .95f else .70f) * alpha)
            isMajor -> Color.White.copy(alpha = .85f * alpha)
            else -> Color.White.copy(alpha = .38f * alpha)
        }
        val innerEdge = railWidth * .44f
        val outerEdge = if (isMajor) -railWidth * .14f else railWidth * .08f
        drawLine(
            tickColor,
            Offset(pt.x + n.x * outerEdge, pt.y + n.y * outerEdge),
            Offset(pt.x + n.x * innerEdge, pt.y + n.y * innerEdge),
            strokeWidth = (if (isMajor) 1.7f else 1.0f).dp.toPx(),
            cap = StrokeCap.Round,
        )
    }

    // 6. Scale labels seated neatly along the inner edge of the boomerang.
    val labelTextSize = (railWidth * .92f).coerceIn(11.dp.toPx(), 15.dp.toPx())
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = labelTextSize
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
    }
    val labelDist = railWidth * 1.32f
    drawIntoCanvas { canvas ->
        majorLabels.forEach { (f, text) ->
            // Nudge the origin label slightly along the leg so the upper and lower "0" sit clearly apart.
            val sampleF = if (f == 0f) .025f else f
            val (pt, n) = track.sample(sampleF)
            val inRed = redZoneFrom != null && f >= redZoneFrom - .01f
            val reached = clamped + .01f >= f
            labelPaint.color = when {
                inRed -> (if (reached) RsRedBright else Color(0xFFD64552)).copy(alpha = alpha).toArgb()
                reached -> Color.White.copy(alpha = alpha).toArgb()
                else -> Color(0xFFB5C0CC).copy(alpha = .85f * alpha).toArgb()
            }
            val extraWidthShift = if (text.length >= 3 && f in .35f..0.60f) labelTextSize * .32f else 0f
            val lx = pt.x + n.x * labelDist + extraWidthShift
            val ly = pt.y + n.y * labelDist + labelTextSize * .35f
            canvas.nativeCanvas.drawText(text, lx, ly, labelPaint)
        }
    }
}

/** 10 progressive Audi RS shift-light LEDs (4 green -> 3 amber -> 3 crimson red). */
private fun DrawScope.drawRsShiftLights(
    startX: Float,
    endX: Float,
    centerY: Float,
    rpm: Int,
    alpha: Float,
) {
    val count = 10
    val step = (endX - startX) / (count - 1)
    val radius = (step * .27f).coerceIn(2.6.dp.toPx(), 4.2.dp.toPx())
    // Progressive activation starting at 2600 rpm up to 5600 rpm.
    val activeCount = if (rpm < 2400) 0 else (((rpm - 2400) / 320f).toInt() + 1).coerceIn(0, count)

    for (i in 0 until count) {
        val cx = startX + i * step
        val ledColor = when {
            i < 4 -> Color(0xFF22D366)
            i < 7 -> Color(0xFFF59E0B)
            else -> RsRedBright
        }
        val lit = i < activeCount
        // Dark metallic housing
        drawCircle(Color(0xFF181E26).copy(alpha = alpha), radius * 1.25f, Offset(cx, centerY))
        if (lit) {
            drawCircle(ledColor.copy(alpha = .38f * alpha), radius * 2.1f, Offset(cx, centerY))
            drawCircle(ledColor.copy(alpha = alpha), radius, Offset(cx, centerY))
            drawCircle(Color.White.copy(alpha = .55f * alpha), radius * .36f, Offset(cx - radius * .22f, centerY - radius * .22f))
        } else {
            // Subtle dim coloured lens so the shift-light strip keeps its iconic RS signature even at idle.
            drawCircle(ledColor.copy(alpha = .28f * alpha), radius * .86f, Offset(cx, centerY))
        }
    }
}
